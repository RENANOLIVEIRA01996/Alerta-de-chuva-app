package br.app.alertadechuva;
import android.content.*;
import java.util.*;

/** Preferencias escolhidas pela pessoa. Modos: 0 desligado, 1 so notificacao, 2 toque curto e voz, 3 sirene e voz. */
class Ajustes {
  static final String[] MODOS = {"Desligado", "Só notificação", "Toque curto e voz", "Sirene e voz"};
  final SharedPreferences p;
  Ajustes(Context c) { p = VigiaService.prefs(c); }
  int km() { return p.getInt("km", 5); }
  int kmRaio() { return p.getInt("kmRaio", 5); }
  int volume() { return p.getInt("volume", 40); }
  int vezes() { return p.getInt("vezes", 1); }
  boolean vibrar() { return p.getBoolean("vibrar", true); }
  int modo(String t) { return p.getInt("m_" + t, t.equals("inmet") ? 1 : t.equals("fraca") ? 2 : 3); }
  boolean noiteTudo() { return p.getBoolean("noiteTudo", false); }
  int ini() { return p.getInt("noiteIni", 1320); }
  int fim() { return p.getInt("noiteFim", 360); }
  boolean silencio() {
    if (!p.getBoolean("noite", true)) return false;
    Calendar k = Calendar.getInstance(); int t = k.get(Calendar.HOUR_OF_DAY) * 60 + k.get(Calendar.MINUTE), i = ini(), f = fim();
    return i <= f ? t >= i && t < f : t >= i || t < f;
  }
  /** O horario de silencio cala este tipo agora? */
  boolean calar(String t) { return silencio() && (noiteTudo() || t.equals("fraca")); }
}
