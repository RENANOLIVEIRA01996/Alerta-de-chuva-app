package br.app.alertadechuva;
import java.io.*;
import java.net.*;
import java.nio.*;
import java.text.SimpleDateFormat;
import java.util.*;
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
  static Resultado buscar(double lat, double lon, int minutos) throws Exception {
    long agora = System.currentTimeMillis(); TimeZone utc = TimeZone.getTimeZone("UTC");
    SimpleDateFormat pasta = new SimpleDateFormat("yyyy/DDD/HH/", Locale.US), marca = new SimpleDateFormat("yyyyDDDHHmm", Locale.US); pasta.setTimeZone(utc); marca.setTimeZone(utc);
    Date de = new Date(agora - minutos * 60000L); String corte = "OR_GLM-L2-LCFA_G19_s" + marca.format(de);
    List<String> ks = new ArrayList<>();
    for (String h : new LinkedHashSet<>(Arrays.asList(pasta.format(de), pasta.format(new Date(agora))))) {
      String pre = "GLM-L2-LCFA/" + h;
      Matcher m = Pattern.compile("<Key>([^<]+\\.nc)</Key>").matcher(new String(Clima.baixar(BASE + "?list-type=2&prefix=" + pre + "&start-after=" + pre + corte), "UTF-8"));
      while (m.find()) ks.add(m.group(1));
    }
    Resultado r = new Resultado(); double c = Math.cos(Math.toRadians(lat));
    for (String k : ks) try {
      float[] a = vetor(BASE + k, ARV_LAT), o = vetor(BASE + k, ARV_LON); r.arquivos++;
      int bons = 0, ruins = 0;
      for (int i = 0; i < Math.min(a.length, o.length); i++) {
        if (a[i] > 1e30f && o[i] > 1e30f) continue;   // espaco vazio do bloco
        if (!(Math.abs(a[i]) <= 66 && o[i] >= -160 && o[i] <= 10)) { ruins++; continue; }
        bons++; r.total++; double d = Math.hypot((a[i] - lat) * 111.2, (o[i] - lon) * 111.2 * c);
        if (d < r.perto) r.perto = d; if (d <= 15) r.ate15++;
      }
      if (ruins > bons / 20) throw new IOException("posicoes invalidas");
    } catch (Exception e) { if (++r.falhas >= 4 && r.arquivos == 0) throw e; }
    if (r.arquivos == 0) throw new IOException("sem dados de raios");
    return r;
  }
}
