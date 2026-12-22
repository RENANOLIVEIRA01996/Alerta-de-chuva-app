package br.app.alertadechuva;
import android.content.*;
public class InicioReceiver extends BroadcastReceiver {
  @Override public void onReceive(Context c, Intent i) {
    if (VigiaService.prefs(c).getBoolean("ligado", false)) VigiaService.enviar(c, VigiaService.CHECAR);
  }
}
