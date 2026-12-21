#!/usr/bin/env python3
# Vigia de chuva de Morungaba: checa a previsao e avisa pelo ntfy se vier chuva.
import json, os, datetime, urllib.request

LAT = -22.87914
LON = -46.79575
CITY = "Morungaba"
TOPIC = "chuva-morungaba-3ae2d10e28"
FORCE = os.environ.get("FORCE", "") == "sim"

def ntfy(title, msg, tags="cloud_with_rain", priority="high"):
    req = urllib.request.Request(
        f"https://ntfy.sh/{TOPIC}",
        data=msg.encode("utf-8"),
        headers={"Title": title, "Priority": priority, "Tags": tags},
    )
    urllib.request.urlopen(req, timeout=30)

if FORCE:
    ntfy("🔔 Teste do vigia", f"Funcionando! Voce sera avisado quando vier chuva em {CITY}.", tags="white_check_mark")
    print("Notificacao de teste enviada.")
    raise SystemExit(0)

url = (
    f"https://api.open-meteo.com/v1/forecast?latitude={LAT}&longitude={LON}"
    "&current=precipitation,weather_code"
    "&minutely_15=precipitation,precipitation_probability"
    "&forecast_minutely_15=8&timezone=America%2FSao_Paulo"
)
req = urllib.request.Request(url, headers={"User-Agent": "vigia-chuva"})
data = json.load(urllib.request.urlopen(req, timeout=30))

m = data.get("minutely_15", {})
times = m.get("time", [])
prec = m.get("precipitation", [])
now = datetime.datetime.now()

soon = None
maxmm = 0.0
for t, mm in zip(times, prec):
    try:
        dt = datetime.datetime.fromisoformat(t)
    except Exception:
        continue
    diff = (dt - now).total_seconds() / 60.0
    if diff < -5 or diff > 60:
        continue
    mm = mm or 0.0
    if mm > maxmm:
        maxmm = mm
    if soon is None and mm >= 0.1:
        soon = int(max(0, diff))

raining_now = (data.get("current", {}).get("precipitation", 0) or 0) >= 0.1

if raining_now:
    ntfy("🌧️ Esta chovendo", f"Chuva agora em {CITY}.")
    print("Notificado: chovendo agora.")
elif soon is not None:
    when = "em instantes" if soon <= 5 else f"em cerca de {soon} min"
    ntfy("☔ Alerta de chuva", f"Chuva chegando {when} em {CITY} (ate {maxmm:.1f} mm).")
    print(f"Notificado: chuva {when}.")
else:
    print("Sem chuva na proxima hora.")
