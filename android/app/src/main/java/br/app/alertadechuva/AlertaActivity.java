package br.app.alertadechuva;
import android.app.*;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.util.TypedValue;
import android.view.*;
import android.widget.*;
import java.lang.ref.WeakReference;
import java.util.regex.*;

/** Tela cheia do alerta: distancia grande e botao de parar. Aparece por cima do bloqueio. */
public class AlertaActivity extends Activity {
  static WeakReference<AlertaActivity> aberta = new WeakReference<>(null);
  static void fechar() { AlertaActivity a = aberta.get(); if (a != null) a.runOnUiThread(a::finishAndRemoveTask); }
  TextView titulo, numero, texto;
  int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }
  TextView tx(int sp, int fonte) {
    TextView t = new TextView(this); t.setTextColor(0xFFFFFFFF); t.setTextSize(TypedValue.COMPLEX_UNIT_DIP, sp); t.setTypeface(getResources().getFont(fonte)); t.setIncludeFontPadding(false); return t;
  }

  @Override protected void onCreate(Bundle s) {
    super.onCreate(s); aberta = new WeakReference<>(this);
    getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true); }
    getWindow().setStatusBarColor(0); getWindow().setNavigationBarColor(0xFF16233F);
    FrameLayout r = new FrameLayout(this); r.setBackgroundColor(0xFF16233F);
    r.setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN);
    ImageView i = new ImageView(this); i.setImageResource(R.drawable.cena_alerta); i.setScaleType(ImageView.ScaleType.CENTER_CROP); i.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
    LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL);
    FrameLayout cima = new FrameLayout(this); cima.addView(i, new FrameLayout.LayoutParams(-1, -1));
    View escuro = new View(this); escuro.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0x8012285A, 0x0012285A})); cima.addView(escuro, new FrameLayout.LayoutParams(-1, dp(260)));
    LinearLayout t = new LinearLayout(this); t.setOrientation(LinearLayout.VERTICAL); t.setPadding(dp(22), dp(52), dp(22), 0);
    t.addView(titulo = tx(26, R.font.archivo_texto)); t.addView(numero = tx(140, R.font.archivo_forte)); cima.addView(t);
    l.addView(cima, new LinearLayout.LayoutParams(-1, 0, 1));
    LinearLayout baixo = new LinearLayout(this); baixo.setOrientation(LinearLayout.VERTICAL); baixo.setPadding(dp(22), dp(20), dp(22), dp(24));
    GradientDrawable g = new GradientDrawable(); g.setColor(0xFF16233F); g.setCornerRadii(new float[]{dp(24), dp(24), dp(24), dp(24), 0, 0, 0, 0}); baixo.setBackground(g);
    texto = tx(21, R.font.archivo_texto); texto.setLineSpacing(dp(5), 1); baixo.addView(texto);
    Button b = new Button(this); b.setText("Parar o som"); b.setAllCaps(false); b.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 30); b.setTypeface(getResources().getFont(R.font.archivo_forte)); b.setTextColor(0xFF16233F); b.setStateListAnimator(null);
    GradientDrawable f = new GradientDrawable(); f.setColor(0xFFFFC400); f.setCornerRadius(dp(18)); b.setBackground(f);
    b.setOnClickListener(v -> { VigiaService.enviar(this, VigiaService.PARAR); finishAndRemoveTask(); });
    LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, dp(88)); p.topMargin = dp(18); baixo.addView(b, p);
    LinearLayout.LayoutParams q = new LinearLayout.LayoutParams(-1, -2); q.topMargin = -dp(24); l.addView(baixo, q);
    r.addView(l); setContentView(r); mostrar(getIntent());
  }
  @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); setIntent(i); mostrar(i); }
  void mostrar(Intent i) {
    String t = i.getStringExtra("titulo"), x = i.getStringExtra("texto"); if (x == null) x = ""; if (t == null) t = "";
    titulo.setText(t);
    Matcher m = Pattern.compile("^(?:Chuva|Chuva forte|Raios) a (\\d+) km").matcher(x);   // distancia do que vem primeiro: a chuva
    boolean km = m.find(); String n = km ? m.group(1) + " km" : x.startsWith("Chuva") || x.startsWith("Está") ? "Chovendo" : t.startsWith("INMET") ? "Perigo" : "Alerta";
    if (km) { android.text.SpannableString z = new android.text.SpannableString(n); z.setSpan(new android.text.style.RelativeSizeSpan(.37f), n.length() - 3, n.length(), 0); numero.setText(z); } else numero.setText(n);
    numero.setTextSize(TypedValue.COMPLEX_UNIT_DIP, km ? 140 : 66);
    texto.setText(x.replace(". ", ".\n")); texto.setMaxLines(6); texto.setEllipsize(android.text.TextUtils.TruncateAt.END);
  }
  @Override protected void onDestroy() { super.onDestroy(); if (aberta.get() == this) aberta = new WeakReference<>(null); }
}
