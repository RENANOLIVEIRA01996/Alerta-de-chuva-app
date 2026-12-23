package br.app.alertadechuva;
import android.app.*;
import android.content.*;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import java.util.function.*;

/** Tela de ajustes. Cada mudanca e salva na hora. */
public class AjustesActivity extends Activity {
  static final int FUNDO = 0xFF0B1626, CARTAO = 0xFF14243A, AZUL = 0xFF6CCBF5, CINZA = 0xFFA9B8CC, BRANCO = 0xFFFFFFFF;
  SharedPreferences p; Ajustes a; LinearLayout corpo, cartao; boolean mudou;
  int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }

  TextView texto(String t, int tam, int cor) { TextView v = new TextView(this); v.setText(t); v.setTextSize(tam); v.setTextColor(cor); return v; }
  void secao(String t) {
    TextView s = texto(t, 17, BRANCO); s.setPadding(dp(4), dp(20), 0, dp(8)); s.setAccessibilityHeading(true); corpo.addView(s);
    cartao = new LinearLayout(this); cartao.setOrientation(LinearLayout.VERTICAL); cartao.setPadding(dp(16), dp(8), dp(16), dp(12));
    GradientDrawable g = new GradientDrawable(); g.setColor(CARTAO); g.setCornerRadius(dp(14)); cartao.setBackground(g); corpo.addView(cartao);
  }
  void nota(String t) { TextView v = texto(t, 14, CINZA); v.setPadding(0, dp(4), 0, dp(4)); cartao.addView(v); }
  void barra(String nome, String chave, int valor, int min, int max, int passo, IntFunction<String> f) {
    TextView v = texto(nome + ": " + f.apply(valor), 16, BRANCO); v.setPadding(0, dp(8), 0, 0); cartao.addView(v);
    SeekBar b = new SeekBar(this); b.setMax((max - min) / passo); b.setProgress((valor - min) / passo); b.setContentDescription(nome); b.setMinimumHeight(dp(48));
    b.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
      public void onProgressChanged(SeekBar s, int i, boolean u) { int n = min + i * passo; v.setText(nome + ": " + f.apply(n)); if (u) { p.edit().putInt(chave, n).commit(); mudou = true; } }
      public void onStartTrackingTouch(SeekBar s) {} public void onStopTrackingTouch(SeekBar s) {}
    });
    cartao.addView(b, new LinearLayout.LayoutParams(-1, dp(48)));
  }
  Button linha(String nome, Supplier<String> valor, Consumer<Button> toque) {
    Button b = new Button(this); b.setAllCaps(false); b.setTextSize(16); b.setTextColor(AZUL); b.setGravity(Gravity.CENTER_VERTICAL | Gravity.START); b.setStateListAnimator(null); b.setBackgroundColor(0); b.setPadding(0, 0, 0, 0);
    b.setText(nome + ": " + valor.get()); b.setOnClickListener(v -> toque.accept(b)); cartao.addView(b, new LinearLayout.LayoutParams(-1, dp(52))); return b;
  }
  void opcao(String nome, Supplier<Integer> atual, String[] nomes, IntConsumer salva) {
    linha(nome, () -> nomes[atual.get()], b -> new AlertDialog.Builder(this).setTitle(nome).setSingleChoiceItems(nomes, atual.get(), (d, i) -> { salva.accept(i); mudou = true; b.setText(nome + ": " + nomes[i]); d.dismiss(); }).setNegativeButton("Cancelar", null).show());
  }
  void chave(String nome, String k, boolean v) {
    Switch s = new Switch(this); s.setText(nome); s.setTextSize(16); s.setTextColor(BRANCO); s.setChecked(v); s.setMinHeight(dp(52)); s.setOnCheckedChangeListener((x, c) -> p.edit().putBoolean(k, c).commit()); cartao.addView(s);
  }
  void horario(String nome, String k, Supplier<Integer> v) {
    linha(nome, () -> MainActivity.hm(v.get()), b -> new TimePickerDialog(this, (x, h, m) -> { p.edit().putInt(k, h * 60 + m).commit(); b.setText(nome + ": " + MainActivity.hm(h * 60 + m)); }, v.get() / 60, v.get() % 60, true).show());
  }
  void ouvir(String nome, String acao) { Button b = linha(nome, () -> "", x -> VigiaService.enviar(this, acao)); b.setText("▶  " + nome); }

  @Override protected void onCreate(Bundle s) {
    super.onCreate(s); p = VigiaService.prefs(this); a = new Ajustes(this); setVolumeControlStream(AudioManager.STREAM_ALARM);
    getWindow().setStatusBarColor(FUNDO); getWindow().setNavigationBarColor(FUNDO);
    ScrollView r = new ScrollView(this); r.setBackgroundColor(FUNDO); r.setFitsSystemWindows(true);
    corpo = new LinearLayout(this); corpo.setOrientation(LinearLayout.VERTICAL); corpo.setPadding(dp(14), dp(6), dp(14), dp(28)); r.addView(corpo);
    Button v = new Button(this); v.setText("‹  Ajustes"); v.setAllCaps(false); v.setTextSize(22); v.setTextColor(BRANCO); v.setBackgroundColor(0); v.setGravity(Gravity.CENTER_VERTICAL | Gravity.START); v.setPadding(0, 0, 0, 0); v.setContentDescription("Voltar"); v.setOnClickListener(x -> finish()); corpo.addView(v, new LinearLayout.LayoutParams(-1, dp(52)));

    secao("Volume do alerta");
    barra("Volume", "volume", a.volume(), 0, 100, 5, n -> n == 0 ? "sem som" : n + "%");
    opcao("Repetir a sirene", () -> a.vezes() - 1, new String[]{"1 vez", "2 vezes", "3 vezes"}, i -> p.edit().putInt("vezes", i + 1).commit());
    chave("Vibrar", "vibrar", a.vibrar());
    ouvir("Ouvir como fica", VigiaService.TESTE); ouvir("Parar o som", VigiaService.PARAR);

    secao("Distância do aviso");
    barra("Chuva a até", "km", a.km(), 1, 35, 1, n -> n + " km"); nota("Acima de 10 km, só avisa se a chuva estiver vindo na sua direção.");
    barra("Raios a até", "kmRaio", a.kmRaio(), 1, 20, 1, n -> n + " km");

    secao("O que tocar em cada caso");
    String[][] t = {{"Chuva fraca", "fraca"}, {"Chuva forte", "forte"}, {"Raios", "raio"}, {"Aviso de perigo do INMET", "inmet"}};
    for (String[] x : t) opcao(x[0], () -> a.modo(x[1]), Ajustes.MODOS, i -> p.edit().putInt("m_" + x[1], i).commit());

    secao("Horário de silêncio");
    chave("Usar horário de silêncio", "noite", p.getBoolean("noite", true));
    horario("Para de tocar às", "noiteIni", a::ini); horario("Volta a tocar às", "noiteFim", a::fim);
    opcao("Nesse horário", () -> a.noiteTudo() ? 1 : 0, new String[]{"Só chuva forte e raios tocam", "Nada toca"}, i -> p.edit().putBoolean("noiteTudo", i == 1).commit());
    nota("O que não toca ainda aparece como notificação, sem som.");
    LinearLayout tela = new LinearLayout(this); tela.setOrientation(LinearLayout.VERTICAL); tela.setBackgroundColor(FUNDO); tela.setFitsSystemWindows(true); r.setFitsSystemWindows(false);
    tela.addView(r, new LinearLayout.LayoutParams(-1, 0, 1));
    Button ok = new Button(this); ok.setText("Salvar"); ok.setAllCaps(false); ok.setTextSize(17); ok.setTextColor(0xFF06121F); ok.setStateListAnimator(null);
    GradientDrawable g = new GradientDrawable(); g.setColor(AZUL); g.setCornerRadius(dp(12)); ok.setBackground(g);
    ok.setOnClickListener(x -> { Toast.makeText(this, p.edit().putBoolean("ajustado", true).commit() ? "Ajustes salvos" : "Não consegui salvar. Tente de novo.", Toast.LENGTH_SHORT).show(); finish(); });
    LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-1, dp(52)); l.setMargins(dp(14), dp(8), dp(14), dp(12)); tela.addView(ok, l);
    setContentView(tela);
  }
  @Override protected void onStop() { super.onStop(); if (mudou) { mudou = false; VigiaService.enviar(this, VigiaService.CHECAR); } }
}
