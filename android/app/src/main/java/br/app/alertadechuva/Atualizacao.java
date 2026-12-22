package br.app.alertadechuva;
import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.os.Build;
import android.util.Log;
import org.json.JSONObject;
import java.io.*;

/** Baixa e instala a versao nova. O Android so aceita se a assinatura for a mesma deste app. */
public class Atualizacao extends BroadcastReceiver {
  static final String SITE = "https://renanoliveira01996.github.io/Alerta-de-chuva-app/";
  static int atual(Context c) { try { return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionCode; } catch (Exception e) { return 0; } }
  static boolean disponivel(Context c) { return VigiaService.prefs(c).getInt("novaCode", 0) > atual(c); }

  static void conferir(Context c, boolean forcar) {
    SharedPreferences p = VigiaService.prefs(c); long t = System.currentTimeMillis();
    if (!forcar && t - p.getLong("viuVersao", 0) < (MainActivity.visivel ? 10 * 60000L : 6 * 3600000L)) return;
    try {
      JSONObject j = Clima.json(SITE + "app/versao.json?t=" + t / 60000);
      p.edit().putLong("viuVersao", t).putInt("novaCode", j.getInt("code")).putString("novaNome", j.getString("nome")).commit();
      Log.i(VigiaService.TAG, "versao atual=" + atual(c) + " site=" + j.getInt("code"));
      if (disponivel(c) && c.getPackageManager().canRequestPackageInstalls()) instalar(c);
      else if (disponivel(c)) avisar(c, PendingIntent.getActivity(c, 7, new Intent(c, MainActivity.class), PendingIntent.FLAG_IMMUTABLE));
    } catch (Exception e) { Log.w(VigiaService.TAG, "versao: " + e); }
  }
  static void instalar(Context c) throws Exception {
    byte[] b = Clima.baixar(SITE + "app/AlertaDeChuva.apk?v=" + VigiaService.prefs(c).getInt("novaCode", 0));
    PackageInstaller pi = c.getPackageManager().getPackageInstaller();
    for (PackageInstaller.SessionInfo s : pi.getMySessions()) try { pi.abandonSession(s.getSessionId()); } catch (Exception e) {}
    PackageInstaller.SessionParams sp = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
    sp.setAppPackageName(c.getPackageName()); sp.setSize(b.length);
    if (Build.VERSION.SDK_INT >= 31) sp.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED);
    int id = pi.createSession(sp);
    try (PackageInstaller.Session s = pi.openSession(id)) {
      try (OutputStream o = s.openWrite("app", 0, b.length)) { o.write(b); s.fsync(o); }
      s.commit(PendingIntent.getBroadcast(c, id, new Intent(c, Atualizacao.class), PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0)).getIntentSender());
    }
    Log.i(VigiaService.TAG, "atualizacao enviada ao Android");
  }
  static void avisar(Context c, PendingIntent p) {
    c.getSystemService(NotificationManager.class).notify(3, new Notification.Builder(c, "avisos").setSmallIcon(R.drawable.ic_gota).setContentTitle("Versão nova do Alerta de Chuva")
        .setContentText("Toque para atualizar.").setContentIntent(p).setAutoCancel(true).build());
  }
  @Override public void onReceive(Context c, Intent i) {
    int s = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
    Log.i(VigiaService.TAG, "atualizacao status=" + s + " " + i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE));
    if (s != PackageInstaller.STATUS_PENDING_USER_ACTION) return;
    Intent ok = i.getParcelableExtra(Intent.EXTRA_INTENT); if (ok == null) return;
    ok.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    if (MainActivity.visivel) c.startActivity(ok);
    else avisar(c, PendingIntent.getActivity(c, 8, ok, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
  }
}
