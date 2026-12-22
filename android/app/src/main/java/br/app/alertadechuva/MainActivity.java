package br.app.alertadechuva;
import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.webkit.*;
import android.widget.*;
import java.util.*;

public class MainActivity extends Activity {
  static final String SITE = "https://renanoliveira01996.github.io/Alerta-de-chuva-app/?app=1";
  TextView estado; LinearLayout pendencias; WebView web; final Handler h = new Handler(Looper.getMainLooper());
  final Runnable tick = new Runnable() { public void run() { atualizar(); h.postDelayed(this, 2000); } };

  int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }
  Button botao(String t, int fundo, int cor, View.OnClickListener c) {
    Button b = new Button(this); b.setText(t); b.setAllCaps(false); b.setTextColor(cor); b.setTextSize(15); b.setStateListAnimator(null);
    GradientDrawable g = new GradientDrawable(); g.setColor(fundo); g.setCornerRadius(dp(12)); b.setBackground(g); b.setOnClickListener(c);
    LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-1, dp(48)); l.topMargin = dp(8); b.setLayoutParams(l); return b;
  }

  @Override protected void onCreate(Bundle s) {
    super.onCreate(s);
    getWindow().setStatusBarColor(0xFF0B1626); getWindow().setNavigationBarColor(0xFF0B1626);
    LinearLayout raiz = new LinearLayout(this); raiz.setOrientation(LinearLayout.VERTICAL); raiz.setBackgroundColor(0xFF0B1626); raiz.setFitsSystemWindows(true);
    LinearLayout topo = new LinearLayout(this); topo.setOrientation(LinearLayout.VERTICAL); topo.setPadding(dp(14), dp(10), dp(14), dp(12));
    estado = new TextView(this); estado.setTextColor(Color.WHITE); estado.setTextSize(15); topo.addView(estado);
    pendencias = new LinearLayout(this); pendencias.setOrientation(LinearLayout.VERTICAL); topo.addView(pendencias);
    topo.addView(botao("Testar alerta em 15 segundos", 0xFF1B2D47, 0xFF6CCBF5, v -> {
      VigiaService.agendar(this, VigiaService.TESTE, 15000);
      Toast.makeText(this, "Feche o app agora. A sirene toca em 15 segundos.", Toast.LENGTH_LONG).show();
    }));
    raiz.addView(topo);
    web = new WebView(this); web.setBackgroundColor(0xFF0B1626);
    WebSettings w = web.getSettings(); w.setJavaScriptEnabled(true); w.setDomStorageEnabled(true); w.setGeolocationEnabled(true);
    web.setWebChromeClient(new WebChromeClient() {
      @Override public void onGeolocationPermissionsShowPrompt(String o, GeolocationPermissions.Callback c) { c.invoke(o, o.startsWith("https://renanoliveira01996.github.io") && temLocal(), false); }
    });
    web.setWebViewClient(new WebViewClient() {
      @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
        if ("renanoliveira01996.github.io".equals(r.getUrl().getHost())) return false;
        try { startActivity(new Intent(Intent.ACTION_VIEW, r.getUrl())); } catch (ActivityNotFoundException e) {} return true;
      }
    });
    raiz.addView(web, new LinearLayout.LayoutParams(-1, 0, 1)); setContentView(raiz);
    List<String> p = new ArrayList<>();
    if (!temLocal()) { p.add(Manifest.permission.ACCESS_COARSE_LOCATION); p.add(Manifest.permission.ACCESS_FINE_LOCATION); }
    if (!temAviso()) p.add(Manifest.permission.POST_NOTIFICATIONS);
    if (p.isEmpty()) iniciar(); else requestPermissions(p.toArray(new String[0]), 1);
  }
  boolean temLocal() { return checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED; }
  boolean temAviso() { return Build.VERSION.SDK_INT < 33 || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED; }
  boolean semBateria() { return getSystemService(PowerManager.class).isIgnoringBatteryOptimizations(getPackageName()); }
  void iniciar() {
    VigiaService.prefs(this).edit().putBoolean("ligado", true).apply(); VigiaService.enviar(this, VigiaService.CHECAR);
    if (web.getUrl() == null) web.loadUrl(SITE);
  }
  @Override public void onRequestPermissionsResult(int r, String[] p, int[] g) { iniciar(); if (!semBateria()) bateria(); }
  void bateria() { try { startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + getPackageName()))); } catch (ActivityNotFoundException e) { info(); } }
  void info() { startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()))); }
  void autoInicio() {
    VigiaService.prefs(this).edit().putBoolean("autoVisto", true).apply();
    try { startActivity(new Intent().setClassName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity")); } catch (Exception e) { info(); }
  }
  void atualizar() {
    SharedPreferences p = VigiaService.prefs(this); long ok = p.getLong("ultimaOk", 0);
    estado.setText((ok > 0 && System.currentTimeMillis() - ok < 30 * 60000L ? "✅ Vigia ligado, mesmo com o app fechado\n" : "⏳ Vigia ligado, aguardando dados\n") + p.getString("resumo", "Conferindo a chuva…"));
    List<Button> l = new ArrayList<>(); int am = 0xFFFFC94D, pr = 0xFF1A1300;
    if (!temAviso()) l.add(botao("Permitir notificações", am, pr, v -> info()));
    if (!temLocal()) l.add(botao("Permitir localização (usando Morungaba)", am, pr, v -> info()));
    if (!semBateria()) l.add(botao("Permitir funcionar com a tela apagada", am, pr, v -> bateria()));
    if ("xiaomi redmi poco".contains(Build.MANUFACTURER.toLowerCase(Locale.ROOT)) && !p.getBoolean("autoVisto", false)) l.add(botao("Ligar início automático", am, pr, v -> autoInicio()));
    if (pendencias.getChildCount() != l.size()) { pendencias.removeAllViews(); for (Button b : l) pendencias.addView(b); }
  }
  @Override protected void onResume() { super.onResume(); h.post(tick); }
  @Override protected void onPause() { super.onPause(); h.removeCallbacks(tick); }
  @Override public void onBackPressed() { moveTaskToBack(true); }
}
