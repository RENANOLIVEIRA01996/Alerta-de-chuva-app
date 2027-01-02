package br.app.alertadechuva;
import android.graphics.*;
import org.json.*;
import java.io.*;
import java.net.*;
import java.util.*;

/** Busca radar (RainViewer), previsao (Open-Meteo) e avisos (INMET). */
class Clima {
  static byte[] baixar(String u) throws IOException {
    HttpURLConnection c = (HttpURLConnection) new URL(u).openConnection();
    c.setConnectTimeout(15000); c.setReadTimeout(25000);
    c.setRequestProperty("User-Agent", "AlertaDeChuva/1.0");
    try {
      if (c.getResponseCode() != 200) throw new IOException("HTTP " + c.getResponseCode());
      InputStream in = c.getInputStream(); ByteArrayOutputStream o = new ByteArrayOutputStream();
      byte[] b = new byte[8192]; int n; while ((n = in.read(b)) > 0) o.write(b, 0, n);
      return o.toByteArray();
    } finally { c.disconnect(); }
  }
  static JSONObject json(String u) throws Exception { return new JSONObject(new String(baixar(u), "UTF-8")); }

  static final int Z = 7, RAIO = 80;   // zoom maximo do radar; raio de busca em km
  static class Radar { double agora = 999, antes = 999, forteAgora = 999; int direcao; int minutos = 20; long hora; }

  /** Cor da escala "Universal Blue": ignora o bege (eco muito fraco) e aceita azul, amarelo, vermelho, rosa. */
  static boolean chuva(int p) {
    if (Color.alpha(p) < 120) return false;
    int r = Color.red(p), g = Color.green(p), b = Color.blue(p);
    if (b > r + 40 && r < 120) return true;       // azuis
    return r > 180 && (b < 60 || g < 140);        // amarelo, laranja, vermelho, rosa
  }

  /** Amarelo para cima na escala: chuva forte (cerca de 35 dBZ ou mais). */
  static boolean forte(int p) { return chuva(p) && Color.red(p) > 180; }

  /** Distancia em km da chuva mais proxima: [qualquer chuva, chuva forte]. */
  static double[] distancia(String base, double lat, double lon) throws Exception {
    double n = 256.0 * (1 << Z);
    double px = (lon + 180) / 360 * n;
    double s = Math.toRadians(lat);
    double py = (1 - Math.log(Math.tan(s) + 1 / Math.cos(s)) / Math.PI) / 2 * n;
    double kmPx = 40075.0 * Math.cos(s) / n;
    int r = (int) Math.ceil(RAIO / kmPx);
    Map<String, Bitmap> tiles = new HashMap<>();
    List<Double> ds = new ArrayList<>(), df = new ArrayList<>(); double menor = 999, graus = 0;
    for (int y = (int) py - r; y <= (int) py + r; y++) for (int x = (int) px - r; x <= (int) px + r; x++) {
      double d = Math.hypot(x + .5 - px, y + .5 - py) * kmPx;
      if (d > RAIO) continue;
      int tx = Math.floorDiv(x, 256), ty = Math.floorDiv(y, 256); String k = tx + "/" + ty;
      Bitmap bm = tiles.get(k);
      if (bm == null) {
        byte[] b = baixar(base + "/256/" + Z + "/" + k + "/2/1_1.png");
        bm = BitmapFactory.decodeByteArray(b, 0, b.length);
        if (bm == null) throw new IOException("imagem do radar invalida");
        tiles.put(k, bm);
      }
      int cor = bm.getPixel(Math.floorMod(x, 256), Math.floorMod(y, 256));
      if (chuva(cor)) { ds.add(d); if (d < menor) { menor = d; graus = (Math.toDegrees(Math.atan2(x + .5 - px, py - y - .5)) + 360) % 360; } }
      if (forte(cor)) df.add(d);
    }
    return new double[]{quarto(ds), quarto(df), graus};
  }
  static double quarto(List<Double> l) { if (l.size() < 4) return 999; Collections.sort(l); return l.get(3); }   // menos de 4 pontos = ruido

  static Radar radar(double lat, double lon) throws Exception {
    JSONObject j = json("https://api.rainviewer.com/public/weather-maps.json");
    JSONArray q = j.getJSONObject("radar").getJSONArray("past");
    String host = j.getString("host");
    JSONObject u = q.getJSONObject(q.length() - 1), a = q.getJSONObject(Math.max(0, q.length() - 3));
    Radar r = new Radar(); r.hora = u.getLong("time") * 1000;
    if (System.currentTimeMillis() - r.hora > 45 * 60000L) throw new IOException("radar atrasado");
    r.minutos = Math.max(10, (int) ((u.getLong("time") - a.getLong("time")) / 60));
    double[] d = distancia(host + u.getString("path"), lat, lon); r.agora = d[0]; r.forteAgora = d[1]; r.direcao = (int) Math.round(d[2]);
    r.antes = distancia(host + a.getString("path"), lat, lon)[0];
    return r;
  }

  static class Alerta {
    boolean forte, chovendo; int km, min;   // min = 0: sem estimativa
    String texto() {
      String q = forte ? "Chuva forte" : "Chuva";
      return chovendo ? q + " na sua localização." : q + " a " + km + " km de você." + (min > 0 ? " Chega em cerca de " + min + " min." : "");
    }
    List<String> fala() {
      List<String> l = new ArrayList<>();
      if (chovendo) l.add(forte ? "v_chovendo_forte" : "v_chovendo");
      else { l.add(forte ? "v_forte" : "v_fraca"); l.add("v_km_" + Math.max(1, Math.min(35, km))); if (min > 0) l.add("v_min_" + min); }
      return l;
    }
  }
  /** Velocidade de aproximacao em km por minuto; 0 se nao esta vindo. */
  static double velocidade(Radar r) { double a = r.antes >= 999 ? 0 : r.antes - r.agora; return a < 4 ? 0 : a / r.minutos; }

  /** Distancia agora: a foto do radar chega alguns minutos atrasada, entao desconta o que a chuva ja andou. */
  static double corrigir(Radar r, double km, long agoraMs, double ate) {
    return km >= 999 ? 999 : Math.max(0, km - (r.agora <= ate ? velocidade(r) * Math.max(0, Math.min(12, (agoraMs - r.hora) / 60000.0)) : 0));
  }

  /** Alerta de chuva dentro do limite escolhido (km), ou null. Acima de 10 km, so se ela estiver vindo. */
  static Alerta decidir(Radar r, long agoraMs, double limite) {
    double vel = velocidade(r);
    // a foto do radar chega alguns minutos atrasada: desconta o que a chuva ja andou
    double desc = r.agora <= limite + 7 ? vel * Math.max(0, Math.min(12, (agoraMs - r.hora) / 60000.0)) : 0;
    double perto = Math.max(0, r.agora - desc), forte = Math.max(0, r.forteAgora - desc);
    if (perto > limite || (perto > 10 && vel == 0)) return null;
    Alerta a = new Alerta(); a.forte = forte <= limite; double d = a.forte ? forte : perto;
    a.chovendo = d <= 2; a.km = (int) Math.max(1, Math.round(d));
    if (!a.chovendo && vel > 0) { a.min = Math.max(5, (int) Math.round(d / vel / 5) * 5); if (a.min > 90) a.min = 0; }
    return a;
  }

  /** Maior chuva prevista (mm em 15 min) para os proximos 45 minutos. */
  static double previsao(double lat, double lon) throws Exception {
    JSONArray p = json(String.format(Locale.US, "https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f&minutely_15=precipitation&forecast_minutely_15=4", lat, lon))
        .getJSONObject("minutely_15").getJSONArray("precipitation");
    double m = 0; for (int i = 0; i < p.length(); i++) m = Math.max(m, p.optDouble(i, 0)); return m;
  }

  static class Aviso { String id, evento, sev, inicio, fim, risco; }
  static List<Aviso> inmet(double lat, double lon) throws Exception {
    JSONObject d = json("https://apiprevmet3.inmet.gov.br/avisos/ativos"); List<Aviso> l = new ArrayList<>();
    for (String g : new String[]{"hoje", "futuro"}) {
      JSONArray a = d.optJSONArray(g); if (a == null) continue;
      for (int i = 0; i < a.length(); i++) try {
        JSONObject o = a.getJSONObject(i);
        if (!dentro(new JSONObject(o.getString("poligono")), lat, lon)) continue;
        Aviso v = new Aviso(); v.id = o.optString("id"); v.evento = o.optString("descricao"); v.sev = o.optString("severidade");
        v.inicio = data(o.optString("inicio")); v.fim = data(o.optString("fim"));
        JSONArray r = o.optJSONArray("riscos"); v.risco = r != null && r.length() > 0 ? r.optString(0) : "";
        l.add(v);
      } catch (Exception e) { /* aviso sem poligono valido */ }
    }
    return l;
  }
  /** Todos os avisos ativos, no formato que o mapa do site usa. */
  static String avisosParaMapa() throws Exception {
    JSONObject d = json("https://apiprevmet3.inmet.gov.br/avisos/ativos"); JSONArray l = new JSONArray();
    for (String g : new String[]{"hoje", "futuro"}) {
      JSONArray a = d.optJSONArray(g); if (a == null) continue;
      for (int i = 0; i < a.length(); i++) try {
        JSONObject o = a.getJSONObject(i);
        l.put(new JSONObject().put("id", o.opt("id")).put("evento", o.optString("descricao")).put("severidade", o.optString("severidade")).put("cor", o.optString("aviso_cor", "#ffd166"))
            .put("inicio", data(o.optString("inicio"))).put("fim", data(o.optString("fim"))).put("riscos", o.opt("riscos")).put("instrucoes", o.opt("instrucoes")).put("poligono", new JSONObject(o.getString("poligono"))));
      } catch (Exception e) { /* aviso sem poligono valido */ }
    }
    return new JSONObject().put("gerado_em", java.time.Instant.now().toString()).put("avisos", l).toString();
  }
  static String data(String s) { s = s.replace('T', ' '); return s.length() > 16 ? s.substring(0, 16) : s; }
  static boolean dentro(JSONObject g, double lat, double lon) throws JSONException {
    JSONArray c = g.getJSONArray("coordinates");
    if (g.getString("type").equals("Polygon")) return anel(c.getJSONArray(0), lat, lon);
    for (int i = 0; i < c.length(); i++) if (anel(c.getJSONArray(i).getJSONArray(0), lat, lon)) return true;
    return false;
  }
  static boolean anel(JSONArray p, double lat, double lon) throws JSONException {
    boolean in = false;
    for (int i = 0, j = p.length() - 1; i < p.length(); j = i++) {
      double xi = p.getJSONArray(i).getDouble(0), yi = p.getJSONArray(i).getDouble(1), xj = p.getJSONArray(j).getDouble(0), yj = p.getJSONArray(j).getDouble(1);
      if ((yi > lat) != (yj > lat) && lon < (xj - xi) * (lat - yi) / (yj - yi) + xi) in = !in;
    }
    return in;
  }
}
