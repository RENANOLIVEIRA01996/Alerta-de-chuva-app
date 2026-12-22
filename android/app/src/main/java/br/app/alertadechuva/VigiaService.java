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
    n.createNotificationChannel(new NotificationChannel("noite", "Chuva fraca no modo noite", NotificationManager.IMPORTANCE_LOW));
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
    if (a.equals(PARAR)) pararSom();
    else if (a.equals(TESTE)) alerta("🔔 Teste: tempestade", "Chuva forte a 12 km de você. Chega em cerca de 20 min.", 2, Arrays.asList("v_tempestade", "v_forte", "v_km_12", "v_min_20", "v_fique"));
    else if (a.equals(TESTE_FRACA)) alerta("🔔 Teste: chuva fraca", "Chuva a 8 km de você. Chega em cerca de 15 min.", 1, Arrays.asList("v_fraca", "v_km_8", "v_min_15"));
    else if (a.equals(TESTE_RAIO)) alerta("🔔 Teste: raios", "Raios a 6 km de você.", 2, Arrays.asList("v_raios", "v_km_6"));
    else {
      agendar(this, CHECAR, INTERVALO);
      boolean debug = (getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0;
      double[] forcado = debug && i != null && i.hasExtra("lat") ? new double[]{Double.parseDouble(i.getStringExtra("lat")), Double.parseDouble(i.getStringExtra("lon"))} : null;
      PowerManager.WakeLock w = getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "alertachuva:checar");
      w.acquire(3 * 60000L);
      fila.execute(() -> { try { checar(forcado); } catch (Throwable e) { Log.e(TAG, "falha", e); } finally { if (w.isHeld()) w.release(); } });
    }
    return START_STICKY;
  }

  double[] local() {
    SharedPreferences p = prefs(this);
    if (podeLocal()) try {
      LocationManager m = getSystemService(LocationManager.class); Location melhor = null;
      for (String s : m.getProviders(true)) { Location l = m.getLastKnownLocation(s); if (l != null && (melhor == null || l.getTime() > melhor.getTime())) melhor = l; }
      if ((melhor == null || System.currentTimeMillis() - melhor.getTime() > 15 * 60000L) && m.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
        CountDownLatch t = new CountDownLatch(1); Location[] r = {null};
        LocationListener o = new LocationListener() {
          public void onLocationChanged(Location l) { r[0] = l; t.countDown(); }
          public void onProviderEnabled(String s) {} public void onProviderDisabled(String s) {} public void onStatusChanged(String s, int x, Bundle b) {}
        };
        m.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 0, 0, o, Looper.getMainLooper());
        t.await(10, TimeUnit.SECONDS); m.removeUpdates(o); if (r[0] != null) melhor = r[0];
      }
      if (melhor != null) p.edit().putString("lat", "" + melhor.getLatitude()).putString("lon", "" + melhor.getLongitude()).apply();
    } catch (Exception e) { Log.w(TAG, "localizacao: " + e); }
    return new double[]{Double.parseDouble(p.getString("lat", "-22.87914")), Double.parseDouble(p.getString("lon", "-46.79575"))};
  }

  /** Modo noite: chuva fraca nao faz barulho; tempestade, raio e perigo do INMET tocam sempre. */
  static boolean noite(Context c) {
    SharedPreferences p = prefs(c); if (!p.getBoolean("noite", true)) return false;
    Calendar k = Calendar.getInstance(); int t = k.get(Calendar.HOUR_OF_DAY) * 60 + k.get(Calendar.MINUTE), i = p.getInt("noiteIni", 22 * 60), f = p.getInt("noiteFim", 6 * 60);
    return i <= f ? t >= i && t < f : t >= i || t < f;
  }

  void checar(double[] forcado) {
    SharedPreferences p = prefs(this); double[] l = forcado != null ? forcado : local(); long agora = System.currentTimeMillis();
    String resumo; Clima.Alerta c = null; Clima.Radar r = null; boolean temDado = false, prev = false;
    try {
      r = Clima.radar(l[0], l[1]); c = Clima.decidir(r); temDado = true;
      Log.i(TAG, "radar agora=" + r.agora + " antes=" + r.antes + " forte=" + r.forteAgora + " decisao=" + (c == null ? "nada" : c.texto()));
      resumo = c != null ? c.texto() : r.agora < 999 ? "Chuva a " + Math.round(r.agora) + " km, sem vir na sua direção." : "Sem chuva em até " + Clima.RAIO + " km.";
    } catch (Exception e) {
      Log.w(TAG, "radar: " + e);
      try { prev = Clima.previsao(l[0], l[1]) >= 0.5; temDado = true; resumo = prev ? "Previsão de chuva para os próximos 45 minutos." : "Sem chuva prevista (radar fora do ar)."; }
      catch (Exception e2) { Log.w(TAG, "previsao: " + e2); resumo = "Sem internet: não consegui conferir a chuva."; }
    }
    // raios: so consulta o satelite se ha chuva forte na regiao, para economizar internet
    Raios.Resultado z = null;
    if (temDado && (r == null || r.forteAgora < 999)) try {
      z = Raios.buscar(l[0], l[1], 12);
      Log.i(TAG, "raios perto=" + z.perto + " ate15=" + z.ate15 + " total=" + z.total + " arquivos=" + z.arquivos + " falhas=" + z.falhas);
      if (z.perto <= 80) resumo += " ⚡ Raio a " + Math.max(1, Math.round(z.perto)) + " km.";
    } catch (Exception e) { Log.w(TAG, "raios: " + e); }

    boolean teste = forcado != null;
    int nivel = c == null ? (prev ? 1 : 0) : c.forte ? 2 : 1, tocou = agora - p.getLong("ultimaChuva", 0) > 3600000L || teste ? 0 : p.getInt("nivelTocado", 0);
    boolean raio = z != null && (z.ate15 >= 2 || z.perto <= 8) && (teste || agora - p.getLong("ultimoRaio", 0) > 3600000L);
    List<String> fala = new ArrayList<>(); String texto = "";
    if (nivel > tocou) { texto = c != null ? c.texto() : resumo; fala.addAll(c != null ? c.fala() : Collections.singletonList("v_previsao")); }
    if (raio) { int km = (int) Math.max(1, Math.round(z.perto)); texto = (texto + " Raios a " + km + " km de você.").trim(); fala.add("v_raios"); fala.add("v_km_" + Math.min(35, km)); }
    if (!fala.isEmpty()) {
      boolean grave = raio || nivel == 2 && nivel > tocou;
      if (grave) { if (nivel == 2) { fala.add(0, "v_tempestade"); fala.add("v_fique"); } alerta(raio && nivel <= tocou ? "⚡ Raios perto de você" : "⛈️ Alerta de tempestade", texto, 2, fala); }
      else if (noite(this) && !teste) { alerta("🌧️ Chuva fraca vindo", texto, 0, fala); nivel = 0; }
      else alerta("🌧️ Chuva vindo", texto, 1, fala);
    }
    SharedPreferences.Editor e = p.edit().putString("resumo", hora() + " · " + resumo);
    if (!teste) {
      if (nivel > 0) e.putLong("ultimaChuva", agora);
      e.putInt("nivelTocado", Math.max(tocou, nivel)); if (raio) e.putLong("ultimoRaio", agora);
    }
    if (temDado) e.putLong("ultimaOk", agora);
    e.commit();
    if (r != null && r.agora <= 60) agendar(this, CHECAR, INTERVALO / 2);   // chuva na regiao: confere a cada 5 min
    try { avisosInmet(l); } catch (Exception x) { Log.w(TAG, "inmet: " + x); }
    getSystemService(NotificationManager.class).notify(1, fixa());
    Log.i(TAG, "fim da checagem: " + resumo);
    if (fala.isEmpty()) Atualizacao.conferir(this, false);   // nunca atualiza durante um alerta
  }

  void avisosInmet(double[] l) throws Exception {
    SharedPreferences p = prefs(this); Set<String> ja = p.getStringSet("inmet", new HashSet<>()), novo = new HashSet<>();
    SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US); f.setTimeZone(TimeZone.getTimeZone("America/Sao_Paulo")); String t = f.format(new Date());
    for (Clima.Aviso a : Clima.inmet(l[0], l[1])) {
      boolean vale = a.inicio.compareTo(t) <= 0 && a.fim.compareTo(t) >= 0;
      boolean grave = vale && a.sev.contains("Perigo") && !a.sev.contains("Potencial");
      String k = a.id + (grave ? "!" : ""); novo.add(k); if (grave) novo.add(a.id);
      if (ja.contains(k)) continue;
      String tit = "⚠️ INMET: " + a.evento + " (" + a.sev + ")";
      if (grave) alerta(tit, a.risco, 2, Arrays.asList("v_inmet", "v_fique"));
      else getSystemService(NotificationManager.class).notify(a.id.hashCode(), new Notification.Builder(this, "avisos").setSmallIcon(R.drawable.ic_gota)
          .setContentTitle(tit).setContentText(a.inicio + " até " + a.fim).setStyle(new Notification.BigTextStyle().bigText(a.inicio + " até " + a.fim + "\n" + a.risco)).setContentIntent(abrir()).setAutoCancel(true).build());
    }
    Log.i(TAG, "inmet avisos no local: " + novo.size());
    p.edit().putStringSet("inmet", novo).apply();
  }

  /** nivel 0 = so notificacao, 1 = toque curto e voz, 2 = sirene e voz repetidas. */
  void alerta(String titulo, String texto, int nivel, List<String> fala) {
    Notification.Builder b = new Notification.Builder(this, nivel == 0 ? "noite" : "sirene").setSmallIcon(R.drawable.ic_gota)
        .setContentTitle(titulo).setContentText(texto).setStyle(new Notification.BigTextStyle().bigText(texto)).setVisibility(Notification.VISIBILITY_PUBLIC).setContentIntent(abrir()).setAutoCancel(true);
    if (nivel > 0) b.setCategory(Notification.CATEGORY_ALARM).setDeleteIntent(pend(this, PARAR)).addAction(new Notification.Action.Builder(null, "Parar o som", pend(this, PARAR)).build());
    getSystemService(NotificationManager.class).notify(nivel == 0 ? 4 : 2, b.build());
    Log.i(TAG, "ALERTA nivel=" + nivel + " " + texto + " fala=" + fala);
    if (nivel == 0) return;
    List<String> l = new ArrayList<>();
    if (nivel == 1) { l.add("toque"); l.addAll(fala); }
    else { for (int i = 0; i < 2; i++) { l.add("sirene"); l.add("sirene"); l.addAll(fala); } l.add("sirene"); }
    ui.post(() -> tocar(l, nivel));
  }

  void tocar(List<String> l, int nivel) {
    if (som != null && nivel == 2 && lista.contains("sirene")) { lista.addAll(l); return; }   // outro alerta grave ja tocando: entra na fila
    pararSom(); lista = new ArrayList<>(l); pos = 0;
    AudioManager am = getSystemService(AudioManager.class);
    try {
      int max = am.getStreamMaxVolume(AudioManager.STREAM_ALARM), v = am.getStreamVolume(AudioManager.STREAM_ALARM), alvo = (int) Math.ceil(max * (nivel == 2 ? .85 : .5));
      if (v < alvo) { volumeAntes = v; am.setStreamVolume(AudioManager.STREAM_ALARM, alvo, 0); }
    } catch (SecurityException e) { Log.w(TAG, "volume: " + e); }
    AudioAttributes at = new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build();
    getSystemService(Vibrator.class).vibrate(nivel == 2 ? VibrationEffect.createWaveform(new long[]{0, 700, 300}, 0) : VibrationEffect.createWaveform(new long[]{0, 300, 200, 300}, -1), at);
    Log.i(TAG, "SOM TOCANDO nivel=" + nivel); proximo();
  }
  void proximo() {
    if (som != null) { som.release(); som = null; }
    if (pos >= lista.size()) { Log.i(TAG, "SOM COMPLETO"); pararSom(); return; }
    String n = lista.get(pos++);
    try {
      MediaPlayer m = som = new MediaPlayer();
      m.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build());
      m.setWakeMode(this, PowerManager.PARTIAL_WAKE_LOCK);
      m.setDataSource(this, Uri.parse("android.resource://" + getPackageName() + "/raw/" + n)); m.prepare();
      m.setOnCompletionListener(x -> { if (x == som) proximo(); }); m.start();
    } catch (Exception e) { Log.e(TAG, "som " + n, e); ui.post(this::proximo); }
  }
  void pararSom() {
    lista = new ArrayList<>(); pos = 0;
    if (som != null) { try { som.stop(); } catch (Exception e) {} som.release(); som = null; }
    getSystemService(Vibrator.class).cancel();
    if (volumeAntes >= 0) { try { getSystemService(AudioManager.class).setStreamVolume(AudioManager.STREAM_ALARM, volumeAntes, 0); } catch (SecurityException e) {} volumeAntes = -1; }
  }
  @Override public void onDestroy() { pararSom(); fila.shutdown(); }
}
