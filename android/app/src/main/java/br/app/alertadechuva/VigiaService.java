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
  static final String CHECAR = "checar", TESTE = "teste", PARAR = "parar", TAG = "AlertaChuva";
  static final long INTERVALO = 10 * 60000L;
  final ExecutorService fila = Executors.newSingleThreadExecutor();
  final Handler ui = new Handler(Looper.getMainLooper());
  MediaPlayer som; int volumeAntes = -1; int repeticoes;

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
    else if (a.equals(TESTE)) alerta("🔔 Teste do alerta", "É assim que o alerta toca com o app fechado.");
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

  void checar(double[] forcado) {
    SharedPreferences p = prefs(this); double[] l = forcado != null ? forcado : local(); long agora = System.currentTimeMillis();
    String resumo, alerta = null; boolean temDado = false;
    try {
      Clima.Radar r = Clima.radar(l[0], l[1]); alerta = Clima.decidir(r); temDado = true;
      Log.i(TAG, "radar agora=" + r.agora + " antes=" + r.antes + " decisao=" + alerta);
      resumo = alerta != null ? alerta : r.agora < 999 ? "Chuva a " + Math.round(r.agora) + " km, sem vir na sua direção." : "Sem chuva em até " + Clima.RAIO + " km.";
    } catch (Exception e) {
      Log.w(TAG, "radar: " + e);
      try {
        double mm = Clima.previsao(l[0], l[1]); temDado = true;
        if (mm >= 0.5) alerta = "Previsão de chuva para os próximos 45 minutos.";
        resumo = alerta != null ? alerta : "Sem chuva prevista (radar fora do ar).";
      } catch (Exception e2) { Log.w(TAG, "previsao: " + e2); resumo = "Sem internet: não consegui conferir a chuva."; }
    }
    if (alerta != null) {
      // um toque por chuva: so rearma depois de 1 hora sem chuva por perto
      if (agora - p.getLong("ultimaChuva", 0) > 3600000L || forcado != null) alerta("🌧️ Alerta de chuva", alerta);
      p.edit().putLong("ultimaChuva", agora).apply();
    }
    try { avisosInmet(l); } catch (Exception e) { Log.w(TAG, "inmet: " + e); }
    SharedPreferences.Editor e = p.edit().putString("resumo", hora() + " · " + resumo);
    if (temDado) e.putLong("ultimaOk", agora);
    e.commit();
    getSystemService(NotificationManager.class).notify(1, fixa());
    Log.i(TAG, "fim da checagem: " + resumo);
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
      if (grave) alerta(tit, a.risco);
      else getSystemService(NotificationManager.class).notify(a.id.hashCode(), new Notification.Builder(this, "avisos").setSmallIcon(R.drawable.ic_gota)
          .setContentTitle(tit).setContentText(a.inicio + " até " + a.fim).setStyle(new Notification.BigTextStyle().bigText(a.inicio + " até " + a.fim + "\n" + a.risco)).setContentIntent(abrir()).setAutoCancel(true).build());
    }
    Log.i(TAG, "inmet avisos no local: " + novo.size());
    p.edit().putStringSet("inmet", novo).apply();
  }

  void alerta(String titulo, String texto) {
    getSystemService(NotificationManager.class).notify(2, new Notification.Builder(this, "sirene").setSmallIcon(R.drawable.ic_gota)
        .setContentTitle(titulo).setContentText(texto).setStyle(new Notification.BigTextStyle().bigText(texto)).setCategory(Notification.CATEGORY_ALARM)
        .setVisibility(Notification.VISIBILITY_PUBLIC).setContentIntent(abrir()).setDeleteIntent(pend(this, PARAR)).setAutoCancel(true)
        .addAction(new Notification.Action.Builder(null, "Parar o som", pend(this, PARAR)).build()).build());
    ui.post(this::tocar);
  }

  void tocar() {
    pararSom();
    AudioManager am = getSystemService(AudioManager.class);
    try {
      int max = am.getStreamMaxVolume(AudioManager.STREAM_ALARM), v = am.getStreamVolume(AudioManager.STREAM_ALARM), alvo = (int) Math.ceil(max * .85);
      if (v < alvo) { volumeAntes = v; am.setStreamVolume(AudioManager.STREAM_ALARM, alvo, 0); }
    } catch (SecurityException e) { Log.w(TAG, "volume: " + e); }
    try {
      AudioAttributes at = new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build();
      som = new MediaPlayer(); som.setAudioAttributes(at); som.setWakeMode(this, PowerManager.PARTIAL_WAKE_LOCK);
      som.setDataSource(this, Uri.parse("android.resource://" + getPackageName() + "/" + R.raw.alarme)); som.prepare();
      repeticoes = 3;
      som.setOnCompletionListener(m -> { if (--repeticoes > 0) m.start(); else { Log.i(TAG, "SIRENE COMPLETA"); pararSom(); } });
      som.start(); Log.i(TAG, "SIRENE TOCANDO");
      getSystemService(Vibrator.class).vibrate(VibrationEffect.createWaveform(new long[]{0, 700, 300}, 0), at);
    } catch (Exception e) { Log.e(TAG, "som", e); pararSom(); }
  }
  void pararSom() {
    if (som != null) { try { som.stop(); } catch (Exception e) {} som.release(); som = null; }
    getSystemService(Vibrator.class).cancel();
    if (volumeAntes >= 0) { try { getSystemService(AudioManager.class).setStreamVolume(AudioManager.STREAM_ALARM, volumeAntes, 0); } catch (SecurityException e) {} volumeAntes = -1; }
  }
  @Override public void onDestroy() { pararSom(); fila.shutdown(); }
}
