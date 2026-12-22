package br.app.alertadechuva;
import java.io.*;
import java.net.*;
import java.nio.*;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.*;
import java.util.regex.*;
import java.util.zip.Inflater;

/** Raios do satelite GOES-19 (NOAA GLM). Le so os trechos do arquivo HDF5 com latitude e longitude (~10 KB de 240 KB). */
class Raios {
  static final String BASE = "https://noaa-goes19.s3.amazonaws.com/";
  static final long ARV_LAT = 139625, ARV_LON = 120761; static final int TAM = 2096;
  static class Resultado { double perto = 999; int ate15, total, arquivos, falhas; }

  static byte[] trecho(String u, long ini, int n) throws IOException {
    HttpURLConnection c = (HttpURLConnection) new URL(u).openConnection();
    c.setConnectTimeout(12000); c.setReadTimeout(12000); c.setRequestProperty("Range", "bytes=" + ini + "-" + (ini + n - 1));
    if (c.getResponseCode() != 206) { c.disconnect(); throw new IOException("HTTP " + c.getResponseCode()); }
    byte[] b = new byte[n]; try (DataInputStream d = new DataInputStream(c.getInputStream())) { d.readFully(b); } return b;
  }
  /** Le um vetor float32 com gzip, a partir do indice de blocos (B-tree v1) do HDF5. */
  static float[] vetor(String u, long arvore) throws Exception {
    ByteBuffer t = ByteBuffer.wrap(trecho(u, arvore, TAM)).order(ByteOrder.LITTLE_ENDIAN);
    if (t.getInt(0) != 0x45455254 || t.get(4) != 1 || t.get(5) != 0) throw new IOException("formato do satelite mudou");
    int n = t.getShort(6); if (n < 1 || n > 40) throw new IOException("indice invalido");
    float[] r = new float[n * 2048];
    for (int i = 0; i < n; i++) {
      int p = 24 + i * 32, tam = t.getInt(p); long fim = t.getLong(p + 24);
      if (tam < 1 || tam > 20000) throw new IOException("bloco invalido");
      Inflater z = new Inflater(); z.setInput(trecho(u, fim, tam)); byte[] o = new byte[8192]; int k = 0, q;
      while (k < o.length && (q = z.inflate(o, k, o.length - k)) > 0) k += q; z.end();
      if (k != o.length) throw new IOException("bloco incompleto");
      for (int e = 0; e < 2048; e++)   // filtro "shuffle": os bytes de cada numero ficam separados em 4 grupos
        r[i * 2048 + e] = Float.intBitsToFloat((o[e] & 255) | (o[2048 + e] & 255) << 8 | (o[4096 + e] & 255) << 16 | (o[6144 + e] & 255) << 24);
    }
    return r;
  }
  static class Arquivo { long hora; float[] lat, lon; }
  /** Arquivos ja lidos: cada um so e baixado uma vez. */
  static final Map<String, Arquivo> CACHE = Collections.synchronizedMap(new LinkedHashMap<String, Arquivo>() {
    @Override protected boolean removeEldestEntry(Map.Entry<String, Arquivo> e) { return size() > 140; }
  });

  static Arquivo ler(String k) throws Exception {
    Arquivo q = CACHE.get(k); if (q != null) return q;
    float[] a = vetor(BASE + k, ARV_LAT), o = vetor(BASE + k, ARV_LON); int n = 0, ruins = 0;
    for (int i = 0; i < Math.min(a.length, o.length); i++) {
      if (a[i] > 1e30f && o[i] > 1e30f) continue;   // espaco vazio do bloco
      if (!(Math.abs(a[i]) <= 66 && o[i] >= -160 && o[i] <= 10)) { ruins++; continue; }
      a[n] = a[i]; o[n++] = o[i];
    }
    if (ruins > n / 20) throw new IOException("posicoes invalidas");
    q = new Arquivo(); q.lat = Arrays.copyOf(a, n); q.lon = Arrays.copyOf(o, n);
    Matcher m = Pattern.compile("_s(\\d{13})").matcher(k); m.find();
    SimpleDateFormat f = new SimpleDateFormat("yyyyDDDHHmmss", Locale.US); f.setTimeZone(TimeZone.getTimeZone("UTC")); q.hora = f.parse(m.group(1)).getTime();
    CACHE.put(k, q); return q;
  }

  static List<Arquivo> ultimos(int minutos, int[] falhas) throws Exception {
    long agora = System.currentTimeMillis(); TimeZone utc = TimeZone.getTimeZone("UTC");
    SimpleDateFormat pasta = new SimpleDateFormat("yyyy/DDD/HH/", Locale.US), marca = new SimpleDateFormat("yyyyDDDHHmm", Locale.US); pasta.setTimeZone(utc); marca.setTimeZone(utc);
    Date de = new Date(agora - minutos * 60000L); String corte = "OR_GLM-L2-LCFA_G19_s" + marca.format(de);
    List<String> ks = new ArrayList<>();
    for (String h : new LinkedHashSet<>(Arrays.asList(pasta.format(de), pasta.format(new Date(agora))))) {
      String pre = "GLM-L2-LCFA/" + h;
      Matcher m = Pattern.compile("<Key>([^<]+\\.nc)</Key>").matcher(new String(Clima.baixar(BASE + "?list-type=2&prefix=" + pre + "&start-after=" + pre + corte), "UTF-8"));
      while (m.find()) ks.add(m.group(1));
    }
    ExecutorService ex = Executors.newFixedThreadPool(6); List<Arquivo> l = new ArrayList<>(); Exception erro = null;
    try {
      List<Future<Arquivo>> fs = new ArrayList<>(); for (String k : ks) fs.add(ex.submit(() -> ler(k)));
      for (Future<Arquivo> f : fs) try { l.add(f.get(60, TimeUnit.SECONDS)); } catch (Exception e) { falhas[0]++; erro = e; }
    } finally { ex.shutdownNow(); }
    if (l.isEmpty()) throw erro != null ? erro : new IOException("sem dados de raios");
    return l;
  }
  static double km(double lat, double lon, double a, double o) { return Math.hypot((a - lat) * 111.2, (o - lon) * 111.2 * Math.cos(Math.toRadians(lat))); }

  static Resultado buscar(double lat, double lon, int minutos) throws Exception {
    int[] f = {0}; Resultado r = new Resultado();
    for (Arquivo q : ultimos(minutos, f)) {
      r.arquivos++; r.total += q.lat.length;
      for (int i = 0; i < q.lat.length; i++) { double d = km(lat, lon, q.lat[i], q.lon[i]); if (d < r.perto) r.perto = d; if (d <= 15) r.ate15++; }
    }
    r.falhas = f[0]; return r;
  }
  /** Mesmo formato que o mapa do site usa: [lat, lon, idade em minutos], ate 300 km. */
  static String paraMapa(double lat, double lon) throws Exception {
    long agora = System.currentTimeMillis(); org.json.JSONArray l = new org.json.JSONArray();
    for (Arquivo q : ultimos(30, new int[1])) for (int i = 0; i < q.lat.length; i++) if (km(lat, lon, q.lat[i], q.lon[i]) <= 300)
      l.put(new org.json.JSONArray().put(Math.round(q.lat[i] * 1000) / 1000.0).put(Math.round(q.lon[i] * 1000) / 1000.0).put(Math.round((agora - q.hora) / 6000.0) / 10.0));
    return new org.json.JSONObject().put("gerado_em", java.time.Instant.now().toString()).put("pontos", l).toString();
  }
}
