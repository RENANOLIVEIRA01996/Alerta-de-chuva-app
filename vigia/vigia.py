#!/usr/bin/env python3
"""Vigia do Alerta de Chuva (roda no GitHub Actions a cada 15 min).

Faz, de forma independente (uma falha nao derruba as outras):
  1. Previsao completa de Morungaba (copia de reserva para o app)
  2. Avisos oficiais do INMET (todos os ativos, com poligono, para o mapa)
  3. Raios recentes do satelite GOES (sensor GLM) perto de Morungaba
  4. Recebe inscricoes de notificacao push do app (via ntfy)
  5. Avisa (ntfy + push no app) quando: chuva chegando, aviso INMET novo, raios perto

Tudo que o app le vai para a pasta out/, publicada no branch "dados".
"""
import base64, datetime as dt, json, math, os, re, sys, time, traceback, urllib.request
from concurrent.futures import ThreadPoolExecutor
from zoneinfo import ZoneInfo

LAT, LON = -22.87914, -46.79575
CITY = "Morungaba"
IBGE = "3532009"
TOPIC = "chuva-morungaba-3ae2d10e28"          # ntfy: avisos
SUBS_TOPIC = TOPIC + "-inscricao"              # ntfy: inscricoes de push vindas do app
APP_URL = "https://renanoliveira01996.github.io/Alerta-de-chuva-app/"
OUT = "out"
KEYDIR = "chave"
TZ = ZoneInfo("America/Sao_Paulo")
FORCE = os.environ.get("FORCE", "").strip().lower() == "sim"

NOW = dt.datetime.now(dt.timezone.utc)
status = {"ultima_execucao": NOW.isoformat(), "erros": {}}


def log(*a):
    print(*a, flush=True)


def get(url, timeout=30, raw=False):
    req = urllib.request.Request(url, headers={"User-Agent": "alerta-chuva-vigia (github.com/RENANOLIVEIRA01996)"})
    with urllib.request.urlopen(req, timeout=timeout) as r:
        data = r.read()
    return data if raw else json.loads(data)


def load(name, default):
    try:
        with open(os.path.join(OUT, name), encoding="utf-8") as f:
            return json.load(f)
    except Exception:
        return default


def save(name, obj):
    with open(os.path.join(OUT, name), "w", encoding="utf-8") as f:
        json.dump(obj, f, ensure_ascii=False, separators=(",", ":"))


def km(lat1, lon1, lat2, lon2):
    r = 6371.0
    p1, p2 = math.radians(lat1), math.radians(lat2)
    dp, dl = p2 - p1, math.radians(lon2 - lon1)
    a = math.sin(dp / 2) ** 2 + math.cos(p1) * math.cos(p2) * math.sin(dl / 2) ** 2
    return 2 * r * math.asin(math.sqrt(a))


def hora_local(d):
    return d.astimezone(TZ).strftime("%H:%M")


def safe(nome):
    def deco(fn):
        def wrap(*a, **k):
            try:
                return fn(*a, **k)
            except Exception as e:
                status["erros"][nome] = f"{type(e).__name__}: {e}"
                log(f"[ERRO] {nome}:", e)
                traceback.print_exc()
                return None
        return wrap
    return deco


# ---------------------------------------------------------------- 1. previsao
@safe("previsao")
def previsao():
    url = (
        f"https://api.open-meteo.com/v1/forecast?latitude={LAT}&longitude={LON}"
        "&current=temperature_2m,apparent_temperature,relative_humidity_2m,precipitation,weather_code,"
        "wind_speed_10m,wind_direction_10m,wind_gusts_10m,pressure_msl,cloud_cover,uv_index,is_day"
        "&minutely_15=precipitation,precipitation_probability"
        "&hourly=temperature_2m,precipitation_probability,precipitation,weather_code,wind_speed_10m,uv_index"
        "&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max,precipitation_sum,"
        "uv_index_max,sunrise,sunset,wind_speed_10m_max,wind_gusts_10m_max"
        "&forecast_days=7&forecast_minutely_15=16&timezone=America%2FSao_Paulo"
    )
    d = get(url)
    d["_gerado_em"] = NOW.isoformat()
    save("previsao.json", d)
    log("previsao ok")
    return d


def chuva_chegando(d):
    """Retorna (chovendo_agora, minutos_ate_chuva|None, mm_max) usando horario local."""
    cur = d.get("current", {})
    agora_local = NOW.astimezone(TZ).replace(tzinfo=None)
    soon, mmax = None, 0.0
    m = d.get("minutely_15", {})
    for t, mm in zip(m.get("time", []), m.get("precipitation", [])):
        try:
            tt = dt.datetime.fromisoformat(t)
        except Exception:
            continue
        diff = (tt - agora_local).total_seconds() / 60
        if diff < -10 or diff > 60:
            continue
        mm = mm or 0.0
        mmax = max(mmax, mm)
        if soon is None and mm >= 0.1:
            soon = max(0, int(diff))
    return (cur.get("precipitation") or 0) >= 0.1, soon, mmax


# ---------------------------------------------------------------- 2. INMET
@safe("inmet")
def inmet():
    d = get("https://apiprevmet3.inmet.gov.br/avisos/ativos", timeout=40)
    avisos = []
    for grupo in ("hoje", "futuro"):
        for a in d.get(grupo, []) or []:
            try:
                poly = json.loads(a.get("poligono") or "null")
            except Exception:
                poly = None
            geos = (a.get("geocodes") or "").split(",")
            avisos.append({
                "id": a.get("id"),
                "grupo": grupo,
                "evento": a.get("descricao"),
                "severidade": a.get("severidade"),
                "cor": a.get("aviso_cor"),
                "inicio": a.get("inicio"),
                "fim": a.get("fim"),
                "riscos": a.get("riscos") or [],
                "instrucoes": a.get("instrucoes") or [],
                "estados": a.get("estados"),
                "morungaba": IBGE in geos,
                "poligono": poly,
            })
    save("alertas.json", {"gerado_em": NOW.isoformat(), "fonte": "INMET", "avisos": avisos})
    log(f"inmet ok: {len(avisos)} avisos, {sum(a['morungaba'] for a in avisos)} para {CITY}")
    return avisos


# ---------------------------------------------------------------- 3. raios (GOES GLM)
GLM_MIN = 30          # janela em minutos
GLM_RAIO_KM = 300     # raio em volta de Morungaba


def _lista_glm(bucket, horas):
    keys = []
    for h in horas:
        prefix = f"GLM-L2-LCFA/{h:%Y}/{h.timetuple().tm_yday:03d}/{h:%H}/"
        xml = get(f"https://{bucket}.s3.amazonaws.com/?list-type=2&prefix={prefix}", raw=True).decode()
        keys += re.findall(r"<Key>([^<]+\.nc)</Key>", xml)
    return keys


def _inicio_arquivo(key):
    m = re.search(r"_s(\d{4})(\d{3})(\d{2})(\d{2})(\d{2})", key)
    y, doy, hh, mi, ss = map(int, m.groups())
    return dt.datetime(y, 1, 1, hh, mi, ss, tzinfo=dt.timezone.utc) + dt.timedelta(days=doy - 1)


@safe("raios")
def raios():
    import netCDF4
    horas = [NOW - dt.timedelta(hours=1), NOW]
    bucket, keys = None, []
    for b in ("noaa-goes19", "noaa-goes16"):
        keys = _lista_glm(b, horas)
        if keys:
            bucket = b
            break
    limite = NOW - dt.timedelta(minutes=GLM_MIN)
    keys = [k for k in keys if _inicio_arquivo(k) >= limite]
    log(f"raios: {len(keys)} arquivos GLM ({bucket})")

    def baixar(k):
        try:
            return k, get(f"https://{bucket}.s3.amazonaws.com/{k}", timeout=40, raw=True)
        except Exception as e:
            log("falha ao baixar", k, e)
            return k, None

    def ler(k, dados):
        # a biblioteca HDF5 nao aceita leituras simultaneas: le um arquivo por vez
        ds = netCDF4.Dataset("glm.nc", memory=dados)
        try:
            la = ds.variables["flash_lat"][:]
            lo = ds.variables["flash_lon"][:]
        finally:
            ds.close()
        t0 = _inicio_arquivo(k)
        return [(float(a), float(b), t0) for a, b in zip(la, lo)]

    with ThreadPoolExecutor(16) as ex:      # so o download e paralelo
        baixados = list(ex.map(baixar, keys))

    pontos = []
    for k, dados in baixados:
        if not dados:
            continue
        try:
            lst = ler(k, dados)
        except Exception as e:
            log("falha ao ler", k, e)
            continue
        if True:
            for la, lo, t0 in lst:
                if abs(la - LAT) > 3.5 or abs(lo - LON) > 3.5:
                    continue
                dist = km(LAT, LON, la, lo)
                if dist <= GLM_RAIO_KM:
                    idade = (NOW - t0).total_seconds() / 60
                    pontos.append([round(la, 3), round(lo, 3), round(idade, 1), round(dist, 1)])
    pontos.sort(key=lambda p: p[2])
    perto15 = [p for p in pontos if p[3] <= 15 and p[2] <= 15]
    mais_perto = min((p[3] for p in pontos), default=None)
    save("raios.json", {
        "gerado_em": NOW.isoformat(), "fonte": f"NOAA GOES GLM ({bucket})",
        "janela_min": GLM_MIN, "raio_km": GLM_RAIO_KM,
        "total": len(pontos), "mais_perto_km": mais_perto, "pontos": pontos[:4000],
    })
    log(f"raios ok: {len(pontos)} na regiao, {len(perto15)} a menos de 15 km nos ultimos 15 min")
    return {"perto15": len(perto15), "mais_perto": mais_perto}


# ---------------------------------------------------------------- 4/5. push e avisos
def chave_vapid():
    """Gera (uma vez) e guarda o par de chaves VAPID; publica a chave publica para o app."""
    from py_vapid import Vapid01
    from cryptography.hazmat.primitives import serialization
    os.makedirs(KEYDIR, exist_ok=True)
    pem = os.path.join(KEYDIR, "privada.pem")
    v = Vapid01()
    if os.path.exists(pem):
        v = Vapid01.from_file(pem)
    else:
        v.generate_keys()
        v.save_key(pem)
        log("nova chave VAPID gerada")
    pub = v.public_key.public_bytes(serialization.Encoding.X962, serialization.PublicFormat.UncompressedPoint)
    pub64 = base64.urlsafe_b64encode(pub).decode().rstrip("=")
    with open(os.path.join(OUT, "vapid_public.txt"), "w") as f:
        f.write(pub64)
    return pem, pub64


@safe("inscricoes")
def receber_inscricoes(pub64):
    inscritos = load("inscritos.json", [])
    por_end = {s["endpoint"]: s for s in inscritos if s.get("endpoint")}
    linhas = get(f"https://ntfy.sh/{SUBS_TOPIC}/json?poll=1&since=24h", raw=True).decode().splitlines()
    novos = 0
    for ln in linhas:
        try:
            ev = json.loads(ln)
            if ev.get("event") != "message":
                continue
            msg = json.loads(ev.get("message") or "{}")
            sub = msg.get("sub") or msg
            if msg.get("chave") and msg.get("chave") != pub64:
                continue  # inscricao feita com chave antiga
            if sub.get("endpoint") and sub.get("keys", {}).get("p256dh"):
                if sub["endpoint"] not in por_end:
                    novos += 1
                por_end[sub["endpoint"]] = {"endpoint": sub["endpoint"], "keys": sub["keys"], "chave": pub64}
        except Exception:
            continue
    inscritos = [s for s in por_end.values() if s.get("chave") == pub64]
    save("inscritos.json", inscritos)
    log(f"inscricoes: {len(inscritos)} aparelho(s), {novos} novo(s)")
    return inscritos


def enviar(titulo, texto, tags="cloud_with_rain", prioridade="high", pem=None, inscritos=None):
    # 1) ntfy (publicado em JSON para aceitar emoji e acentos)
    try:
        corpo = json.dumps({"topic": TOPIC, "title": titulo, "message": texto, "tags": tags.split(","),
                            "priority": {"urgent": 5, "high": 4}.get(prioridade, 3), "click": APP_URL}).encode()
        req = urllib.request.Request("https://ntfy.sh/", data=corpo, headers={"Content-Type": "application/json"})
        urllib.request.urlopen(req, timeout=30)
    except Exception as e:
        status["erros"]["ntfy"] = str(e)
    # 2) push no proprio app
    if not (pem and inscritos):
        return
    from pywebpush import webpush, WebPushException
    vivos = []
    for s in inscritos:
        try:
            webpush(subscription_info={"endpoint": s["endpoint"], "keys": s["keys"]},
                    data=json.dumps({"title": titulo, "body": texto, "url": APP_URL + "?alerta=1"}),
                    vapid_private_key=pem, vapid_claims={"sub": "mailto:alerta-chuva@users.noreply.github.com"},
                    ttl=3600)
            vivos.append(s)
        except WebPushException as e:
            code = getattr(e.response, "status_code", None)
            log("push falhou", code, str(e)[:200])
            if code not in (404, 410):
                vivos.append(s)  # erro temporario: mantem
    if len(vivos) != len(inscritos):
        save("inscritos.json", vivos)


def main():
    os.makedirs(OUT, exist_ok=True)
    estado = load("estado.json", {})

    try:
        pem, pub64 = chave_vapid()
    except Exception as e:
        status["erros"]["vapid"] = str(e)
        traceback.print_exc()
        pem, pub64 = None, None
    inscritos = receber_inscricoes(pub64) if pub64 else []
    inscritos = inscritos or []

    if FORCE:
        enviar("🔔 Teste do Alerta de Chuva",
               f"Funcionando! Voce sera avisado de chuva, raios e alertas do INMET em {CITY}.",
               tags="white_check_mark", pem=pem, inscritos=inscritos)
        log(f"teste enviado (ntfy + {len(inscritos)} push)")

    d = previsao()
    avisos = inmet()
    rai = raios()

    # --- chuva chegando (com intervalo minimo para nao repetir)
    if d:
        chovendo, soon, mmax = chuva_chegando(d)
        ultimo = estado.get("chuva_ts", 0)
        if (chovendo or soon is not None):
            if NOW.timestamp() - ultimo > 2 * 3600 and not estado.get("chuva_ativa"):
                if chovendo:
                    enviar("🌧️ Chovendo agora", f"Esta chovendo em {CITY}. Alerta de tempestade, mantenha atencao.",
                           pem=pem, inscritos=inscritos)
                else:
                    quando = "em instantes" if soon <= 5 else f"em cerca de {soon} min"
                    enviar("☔ Alerta de chuva", f"Chuva chegando {quando} em {CITY} (ate {mmax:.1f} mm).",
                           pem=pem, inscritos=inscritos)
                estado["chuva_ts"] = NOW.timestamp()
            estado["chuva_ativa"] = True
        else:
            estado["chuva_ativa"] = False

    # --- avisos novos do INMET para Morungaba
    if avisos:
        ja = set(estado.get("inmet_ids", []))
        for a in avisos:
            if a["morungaba"] and a["id"] not in ja:
                tag = {"Perigo Potencial": "yellow_circle", "Perigo": "orange_circle",
                       "Grande Perigo": "red_circle"}.get(a["severidade"], "warning")
                enviar(f"⚠️ INMET: {a['evento']} ({a['severidade']})",
                       f"Aviso oficial para {CITY} de {a['inicio']} ate {a['fim']}. " + " ".join(a["riscos"])[:300],
                       tags=tag, prioridade="urgent" if a["severidade"] != "Perigo Potencial" else "high",
                       pem=pem, inscritos=inscritos)
                ja.add(a["id"])
        ativos = {a["id"] for a in avisos}
        estado["inmet_ids"] = [i for i in ja if i in ativos]

    # --- raios perto
    if rai and rai["perto15"] > 0 and NOW.timestamp() - estado.get("raio_ts", 0) > 3600:
        enviar("⚡ Raios perto de voce",
               f"{rai['perto15']} raio(s) a menos de 15 km de {CITY} nos ultimos 15 min. Evite areas abertas.",
               tags="zap", prioridade="urgent", pem=pem, inscritos=inscritos)
        estado["raio_ts"] = NOW.timestamp()

    save("estado.json", estado)
    status["inscritos"] = len(inscritos)
    save("status.json", status)
    log("fim. erros:", status["erros"] or "nenhum")


if __name__ == "__main__":
    main()
