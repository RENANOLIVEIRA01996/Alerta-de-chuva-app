package br.app.alertadechuva;
import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.location.*;
import android.media.*;
import android.net.Uri;
import android.os.*;
import android.util.Log;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.*;

/** Fica ligado com o app fechado: confere a chuva a cada 10 min e toca a sirene com voz. */
public class VigiaService extends Service {
  static final String CHECAR = "checar", TESTE = "teste", TESTE_FRACA = "teste_fraca", TESTE_RAIO = "teste_raio", PARAR = "parar", TAG = "AlertaChuva";
  static final double CASA_LAT = -22.8156, CASA_LON = -46.6936;   // Tuiuti: usada so sem localizacao
  static final long INTERVALO = 10 * 60000L;
  final ExecutorService fila = Executors.newSingleThreadExecutor();
  final Handler ui = new Handler(Looper.getMainLooper());
  MediaPlayer som; int volumeAntes = -1; List<String> lista = new ArrayList<>(); int pos;

  static SharedPreferences prefs(Context c) { return c.getSharedPreferences("vigia", MODE_PRIVATE); }
  static Intent intent(Context c, String a) { return new Intent(c, VigiaService.class).setAction(a); }
  static void enviar(Context c, String a) { c.startForegroundService(intent(c, a)); }
  static PendingIntent pend(Context c, String a) {
    return PendingIntent.getForegroundService(c, a.hashCode(), intent(c, a), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
  }
  static void agendar(Context c, String a, long ms) {
    AlarmManager m = c.getSystemService(AlarmManager.class); long t = System.currentTimeMillis() + ms;
    if (Build.VERSION.SDK_INT < 31 || m.canScheduleExactAlarms()) m.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t, pend(c, a));
    else m.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t, pend(c, a));
  }
  static String hora() { return new SimpleDateFormat("HH:mm", Locale.US).format(new Date()); }

  @Override public IBinder onBind(Intent i) { return null; }
  @Override public void onCreate() {
    NotificationManager n = getSystemService(NotificationManager.class);
    n.createNotificationChannel(new NotificationChannel("vigia", "Vigia ligado", NotificationManager.IMPORTANCE_LOW));
    n.createNotificationChannel(new NotificationChannel("avisos", "Avisos sem sirene", NotificationManager.IMPORTANCE_DEFAULT));
    n.createNotificationChannel(new NotificationChannel("noite", "Horário de silêncio (sem som)", NotificationManager.IMPORTANCE_LOW));
    NotificationChannel s = new NotificationChannel("sirene", "Alerta com sirene e voz", NotificationManager.IMPORTANCE_HIGH);
    s.setSound(null, null); s.enableVibration(false); n.createNotificationChannel(s);   // o som e a vibracao saem do servico
  }

  boolean podeLocal() {
    return checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED;
  }
  Notification fixa() {
    return new Notification.Builder(this, "vigia").setSmallIcon(R.drawable.ic_gota).setContentTitle("Vigiando a chuva")
        .setContentText(prefs(this).getString("resumo", "Primeira conferência em andamento")).setOngoing(true).setContentIntent(abrir()).build();
  }
  PendingIntent abrir() { return PendingIntent.getActivity(this, 1, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE); }
  void primeiroPlano() {
    if (Build.VERSION.SDK_INT < 29) { startForeground(1, fixa()); return; }
    int esp = Build.VERSION.SDK_INT >= 34 ? ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE : 0;
    if (podeLocal()) try { startForeground(1, fixa(), esp | ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION); return; }
    catch (RuntimeException e) { Log.w(TAG, "sem localizacao em segundo plano: " + e.getMessage()); }
    if (Build.VERSION.SDK_INT >= 34) startForeground(1, fixa(), esp); else startForeground(1, fixa(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MANIFEST);
  }

  @Override public int onStartCommand(Intent i, int f, int id) {
    primeiroPlano();
    String a = i == null || i.getAction() == null ? CHECAR : i.getAction();
    Log.i(TAG, "acao=" + a);
    if (a.equals(PARAR)) { pararSom(); getSystemService(NotificationManager.class).cancel(2); AlertaActivity.fechar(); }
    else if (a.equals(TESTE)) testar("forte", "Teste: chuva forte", "Chuva forte a 5 km de você. Chega em cerca de 5 min.", "v_tempestade", "v_forte", "v_km_5", "v_min_5", "v_fique");
    else if (a.equals(TESTE_FRACA)) testar("fraca", "Teste: chuva fraca", "Chuva a 4 km de você. Chega em cerca de 5 min.", "v_fraca", "v_km_4", "v_min_5");
    else if (a.equals(TESTE_RAIO)) testar("raio", "Teste: raios", "Raios a 3 km de você.", "v_raios", "v_km_3");
    else {
      agendar(this, CHECAR, INTERVALO);
      if ((getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0 && i != null && i.hasExtra("ajuste")) {
        SharedPreferences.Editor e = prefs(this).edit();
        for (String x : i.getStringExtra("ajuste").split(",")) { String[] kv = x.split("="); if (kv[1].matches("true|false")) e.putBoolean(kv[0], kv[1].equals("true")); else e.putInt(kv[0], Integer.parseInt(kv[1])); }
        e.commit();
      }
      boolean debug = (getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0;
      double[] forcado = debug && i != null && i.hasExtra("lat") ? new double[]{Double.parseDouble(i.getStringExtra("lat")), Double.parseDouble(i.getStringExtra("lon"))} : null;
      PowerManager.WakeLock w = getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "alertachuva:checar");
      w.acquire(3 * 60000L);
      fila.execute(() -> { try { checar(forcado); } catch (Throwable e) { Log.e(TAG, "falha", e); } finally { if (w.isHeld()) w.release(); } });
    }
    return START_STICKY;
  }

  /** Pede uma posicao nova a uma fonte e espera ate o prazo. */
  Location pedir(LocationManager m, String fonte, int segundos) throws InterruptedException {
    CountDownLatch t = new CountDownLatch(1); Location[] r = {null};
    LocationListener o = new LocationListener() {
      public void onLocationChanged(Location l) { r[0] = l; t.countDown(); }
      public void onProviderEnabled(String s) {} public void onProviderDisabled(String s) {} public void onStatusChanged(String s, int x, Bundle b) {}
    };
    m.requestLocationUpdates(fonte, 0, 0, o, Looper.getMainLooper());
    try { t.await(segundos, TimeUnit.SECONDS); } finally { m.removeUpdates(o); }
    Log.i(TAG, "localizacao nova por " + fonte + ": " + (r[0] != null)); return r[0];
  }

  double[] local() {
    SharedPreferences p = prefs(this);
    if (podeLocal()) try {
      LocationManager m = getSystemService(LocationManager.class); Location melhor = null; List<String> tem = m.getProviders(true);
      for (String s : tem) { Location l = m.getLastKnownLocation(s); if (l != null && (melhor == null || l.getTime() > melhor.getTime())) melhor = l; }
      if (melhor == null || System.currentTimeMillis() - melhor.getTime() > 3 * 60000L) {
        Location n = null;   // rede primeiro (gasta pouca bateria); GPS so se ela nao responder
        for (String s : new String[]{"network", "fused", "gps"}) if (n == null && tem.contains(s)) try { n = pedir(m, s, s.equals("gps") ? 25 : 8); } catch (SecurityException e) { Log.w(TAG, s + ": " + e.getMessage()); }
        if (n != null) melhor = n;
      }
      if (melhor != null) p.edit().putString("lat", "" + melhor.getLatitude()).putString("lon", "" + melhor.getLongitude()).apply();
    } catch (Exception e) { Log.w(TAG, "localizacao: " + e); }
    Log.i(TAG, "local=" + p.getString("lat", "padrao") + "," + p.getString("lon", ""));
    return new double[]{Double.parseDouble(p.getString("lat", "" + CASA_LAT)), Double.parseDouble(p.getString("lon", "" + CASA_LON))};
  }

  void testar(String tipo, String titulo, String texto, String... fala) {
    int m = new Ajustes(this).modo(tipo);
    if (m == 0) alerta(titulo, "Este tipo está desligado nos Ajustes.", 1, false, new ArrayList<>());
    else alerta(titulo, texto, m, false, new ArrayList<>(Arrays.asList(fala)));
  }

  void checar(double[] forcado) {
    SharedPreferences p = prefs(this); double[] l = forcado != null ? forcado : local(); long agora = System.currentTimeMillis(); Ajustes aj = new Ajustes(this);
    String resumo; Clima.Alerta c = null; Clima.Radar r = null; boolean temDado = false, prev = false;
    try {
      r = Clima.radar(l[0], l[1]); c = Clima.decidir(r, agora, aj.km()); temDado = true;
      Log.i(TAG, "radar agora=" + r.agora + " antes=" + r.antes + " forte=" + r.forteAgora + " decisao=" + (c == null ? "nada" : c.texto()));
      resumo = c != null ? c.texto() : r.agora < 999 ? "Chuva a " + Math.round(r.agora) + " km." + (r.agora > aj.km() ? " Aviso quando chegar a " + aj.km() + " km." : " Não está vindo para você.") : "Sem chuva em até " + Clima.RAIO + " km.";
    } catch (Exception e) {
      Log.w(TAG, "radar: " + e);
      try { prev = Clima.previsao(l[0], l[1]) >= 0.5; temDado = true; resumo = prev ? "Previsão de chuva para os próximos 45 minutos." : "Sem chuva prevista (radar fora do ar)."; }
      catch (Exception e2) { Log.w(TAG, "previsao: " + e2); resumo = "Sem internet: não consegui conferir a chuva."; }
    }
    // raios: so consulta o satelite se ha chuva forte a ate 30 km, para economizar internet
    Raios.Resultado z = null;
    if (temDado && aj.modo("raio") > 0 && (r == null || r.forteAgora <= 30)) try {
      z = Raios.buscar(l[0], l[1], 12);
      Log.i(TAG, "raios perto=" + z.perto + " ate15=" + z.ate15 + " total=" + z.total + " arquivos=" + z.arquivos + " falhas=" + z.falhas);
      if (z.perto <= 80) resumo += " Raio a " + Math.max(1, Math.round(z.perto)) + " km.";
    } catch (Exception e) { Log.w(TAG, "raios: " + e); }

    boolean teste = forcado != null;
    int nivel = c == null ? 0 : c.forte ? 2 : 1, tocou = agora - p.getLong("ultimaChuva", 0) > 3600000L || teste ? 0 : p.getInt("nivelTocado", 0);
    String tipo = nivel == 2 ? "forte" : "fraca";
    int mChuva = nivel > tocou ? aj.modo(tipo) : 0;
    int mRaio = z != null && z.perto <= aj.kmRaio() && (teste || agora - p.getLong("ultimoRaio", 0) > 3600000L) ? aj.modo("raio") : 0;
    boolean calaChuva = mChuva > 0 && aj.calar(tipo), calaRaio = mRaio > 0 && aj.calar("raio");
    int kmRaio = z == null ? 0 : (int) Math.max(1, Math.round(z.perto));
    List<String> fala = new ArrayList<>(); String texto = "";
    // quem esta no horario de silencio vira notificacao sem som
    int modo = Math.max(calaChuva ? Math.min(mChuva, 1) : mChuva, calaRaio ? Math.min(mRaio, 1) : mRaio);
    if (mChuva > 0) { texto = c.texto(); if (mChuva > 1 && !calaChuva) { if (nivel == 2) fala.add("v_tempestade"); fala.addAll(c.fala()); } }
    if (mRaio > 0) { texto = (texto + " Raios a " + kmRaio + " km de você.").trim(); if (mRaio > 1 && !calaRaio) { fala.add("v_raios"); fala.add("v_km_" + Math.min(35, kmRaio)); } }
    if (fala.contains("v_tempestade")) fala.add("v_fique");
    if (modo > 0) alerta(mChuva == 0 ? "Raios perto de você" : nivel == 2 ? "Alerta de tempestade" : "Chuva vindo", texto, modo, (mChuva == 0 || calaChuva) && (mRaio == 0 || calaRaio), fala);
    SharedPreferences.Editor e = p.edit().putString("resumo", hora() + " · " + resumo);
    if (r != null) {   // o que a tela mostra
      double vel = Clima.velocidade(r), km = Clima.corrigir(r, r.agora, agora, 25);
      e.putFloat("tKm", (float) km).putFloat("tForte", (float) Clima.corrigir(r, r.forteAgora, agora, 25)).putInt("tDir", r.direcao).putBoolean("tVindo", vel > 0)
          .putInt("tMin", vel > 0 ? (int) Math.round(km / vel) : 0).putFloat("tRaio", z == null ? 999f : (float) z.perto).putLong("tHora", agora);
    }
    if (!teste) {
      if (nivel > 0) e.putLong("ultimaChuva", agora);
      e.putInt("nivelTocado", calaChuva ? tocou : Math.max(tocou, nivel)); if (mRaio > 0 && !calaRaio) e.putLong("ultimoRaio", agora);
    }
    if (temDado) e.putLong("ultimaOk", agora);
    e.commit();
    if (r != null && r.agora <= 60) agendar(this, CHECAR, r.agora <= 25 ? 3 * 60000L : INTERVALO / 2);   // chuva perto: a cada 3 min; na regiao: 5 min
    try { avisosInmet(l); } catch (Exception x) { Log.w(TAG, "inmet: " + x); }
    getSystemService(NotificationManager.class).notify(1, fixa());
    Log.i(TAG, "fim da checagem: " + resumo);
    if (modo == 0) Atualizacao.conferir(this, false);   // nunca atualiza durante um alerta
  }

  void avisosInmet(double[] l) throws Exception {
    Ajustes aj = new Ajustes(this);
    SharedPreferences p = prefs(this); Set<String> ja = p.getStringSet("inmet", new HashSet<>()), novo = new HashSet<>();
    SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US); f.setTimeZone(TimeZone.getTimeZone("America/Sao_Paulo")); String t = f.format(new Date());
    for (Clima.Aviso a : Clima.inmet(l[0], l[1])) {
      boolean vale = a.inicio.compareTo(t) <= 0 && a.fim.compareTo(t) >= 0;
      boolean grave = vale && a.sev.contains("Perigo") && !a.sev.contains("Potencial");
      String k = a.id + (grave ? "!" : ""); novo.add(k); if (grave) novo.add(a.id);
      if (ja.contains(k)) continue;
      int m = aj.modo("inmet"); if (m == 0) continue;
      String tit = "INMET: " + a.evento + " (" + a.sev + ")";
      if (grave && m > 1 && !aj.calar("inmet")) alerta(tit, a.risco, m, false, new ArrayList<>(Arrays.asList("v_inmet", "v_fique")));
      else getSystemService(NotificationManager.class).notify(a.id.hashCode(), new Notification.Builder(this, aj.calar("inmet") ? "noite" : "avisos").setSmallIcon(R.drawable.ic_gota)
          .setContentTitle(tit).setContentText(a.inicio + " até " + a.fim).setStyle(new Notification.BigTextStyle().bigText(a.inicio + " até " + a.fim + "\n" + a.risco)).setContentIntent(abrir()).setAutoCancel(true).build());
    }
    Log.i(TAG, "inmet avisos no local: " + novo.size());
    p.edit().putStringSet("inmet", novo).apply();
  }

  /** Modos em Ajustes.MODOS. calado = notificacao sem nenhum som (horario de silencio). */
  void alerta(String titulo, String texto, int modo, boolean calado, List<String> fala) {
    boolean toca = modo > 1 && !calado; Ajustes aj = new Ajustes(this);
    Notification.Builder b = new Notification.Builder(this, calado || modo == 3 && MainActivity.visivel ? "noite" : toca ? "sirene" : "avisos")   // com o app aberto a tela cheia ja aparece
        .setSmallIcon(R.drawable.ic_gota)
        .setContentTitle(titulo).setContentText(texto).setStyle(new Notification.BigTextStyle().bigText(texto)).setVisibility(Notification.VISIBILITY_PUBLIC).setContentIntent(abrir()).setAutoCancel(true);
    if (toca) b.setCategory(Notification.CATEGORY_ALARM).setDeleteIntent(pend(this, PARAR)).addAction(new Notification.Action.Builder(null, "Parar o som", pend(this, PARAR)).build());
    if (modo == 3 && toca) {   // tela cheia: acende o celular e mostra o botao de parar
      Intent t = new Intent(this, AlertaActivity.class).putExtra("titulo", titulo).putExtra("texto", texto).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
      PendingIntent pt = PendingIntent.getActivity(this, 5, t, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
      b.setFullScreenIntent(pt, true).setContentIntent(pt); if (MainActivity.visivel) startActivity(t);
    }
    getSystemService(NotificationManager.class).notify(toca ? 2 : 4, b.build());
    Log.i(TAG, "ALERTA modo=" + modo + " calado=" + calado + " " + texto + " fala=" + fala);
    if (!toca) return;
    List<String> l = new ArrayList<>();
    if (modo == 2) { l.add("toque"); l.addAll(fala); }
    else for (int i = 0; i < aj.vezes(); i++) { l.add("sirene"); l.add("sirene"); l.addAll(fala); }
    ui.post(() -> tocar(l));
  }

  int volumePosto = -1; float ganho = 1;
  void tocar(List<String> l) {
    pararSom(); Ajustes aj = new Ajustes(this); lista = new ArrayList<>(l); pos = 0;
    AudioManager am = getSystemService(AudioManager.class);
    AudioAttributes at = new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build();
    if (aj.vibrar()) getSystemService(Vibrator.class).vibrate(l.contains("sirene") ? VibrationEffect.createWaveform(new long[]{0, 700, 300}, 0) : VibrationEffect.createWaveform(new long[]{0, 300, 200, 300}, -1), at);
    // usa exatamente o volume escolhido nos Ajustes e devolve o do celular no fim
    double quer = aj.volume() / 100.0; int max = am.getStreamMaxVolume(AudioManager.STREAM_ALARM);
    volumePosto = Math.max(1, (int) Math.ceil(max * quer)); ganho = (float) Math.min(1, quer * max / volumePosto);
    try { volumeAntes = am.getStreamVolume(AudioManager.STREAM_ALARM); am.setStreamVolume(AudioManager.STREAM_ALARM, volumePosto, 0); }
    catch (SecurityException e) { Log.w(TAG, "volume: " + e); volumeAntes = -1; }
    Log.i(TAG, "SOM TOCANDO volume=" + aj.volume() + "% nivel=" + am.getStreamVolume(AudioManager.STREAM_ALARM) + "/" + max + " ganho=" + ganho); proximo();
  }
  void proximo() {
    if (som != null) { som.release(); som = null; }
    if (pos >= lista.size()) { Log.i(TAG, "SOM COMPLETO"); pararSom(); return; }
    String n = lista.get(pos++);
    try {
      MediaPlayer m = som = new MediaPlayer();
      m.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build());
      m.setWakeMode(this, PowerManager.PARTIAL_WAKE_LOCK);
      m.setDataSource(this, Uri.parse("android.resource://" + getPackageName() + "/raw/" + n)); m.setVolume(ganho, ganho); m.prepare();
      m.setOnCompletionListener(x -> { if (x == som) proximo(); }); m.start();
    } catch (Exception e) { Log.e(TAG, "som " + n, e); ui.post(this::proximo); }
  }
  void pararSom() {
    lista = new ArrayList<>(); pos = 0;
    if (som != null) { try { som.stop(); } catch (Exception e) {} som.release(); som = null; }
    getSystemService(Vibrator.class).cancel();
    if (volumeAntes >= 0) {
      try { getSystemService(AudioManager.class).setStreamVolume(AudioManager.STREAM_ALARM, volumeAntes, 0); } catch (SecurityException e) {} volumeAntes = -1;
    }
  }
  @Override public void onDestroy() { pararSom(); fila.shutdown(); }
}
