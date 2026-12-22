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
  static volatile boolean visivel;
  TextView estado; Button noite; boolean instalando; LinearLayout pendencias; WebView web; final Handler h = new Handler(Looper.getMainLooper());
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
    LinearLayout linha = new LinearLayout(this);
    Button t = botao("Testar alerta", 0xFF1B2D47, 0xFF6CCBF5, v -> testar()); noite = botao("", 0xFF1B2D47, 0xFF6CCBF5, v -> modoNoite());
    for (Button b : new Button[]{t, noite}) { LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, dp(48), 1); l.topMargin = dp(8); if (b == noite) l.leftMargin = dp(8); b.setPadding(dp(4), 0, dp(4), 0); b.setTextSize(14); linha.addView(b, l); }
    topo.addView(linha);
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
  void testar() {
    new AlertDialog.Builder(this).setTitle("Qual alerta testar?").setItems(new String[]{"Tempestade (sirene e voz)", "Chuva fraca (toque curto e voz)", "Raios (sirene e voz)"}, (d, i) -> {
      VigiaService.agendar(this, new String[]{VigiaService.TESTE, VigiaService.TESTE_FRACA, VigiaService.TESTE_RAIO}[i], 15000);
      Toast.makeText(this, "Feche o app agora. Toca em 15 segundos.", Toast.LENGTH_LONG).show();
    }).show();
  }
  String versao() { try { return getPackageManager().getPackageInfo(getPackageName(), 0).versionName; } catch (PackageManager.NameNotFoundException e) { return "?"; } }
  static String hm(int m) { return String.format(Locale.US, "%d:%02d", m / 60, m % 60); }
  void modoNoite() {
    SharedPreferences p = VigiaService.prefs(this); int[] h = {p.getInt("noiteIni", 1320), p.getInt("noiteFim", 360)};
    LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL); l.setPadding(dp(22), dp(8), dp(22), 0);
    Switch s = new Switch(this); s.setText("Modo noite ligado"); s.setTextSize(16); s.setChecked(p.getBoolean("noite", true)); s.setMinHeight(dp(48)); l.addView(s);
    TextView e = new TextView(this); e.setText("Nesse horário, chuva fraca só mostra a notificação. Tempestade e raios a até 5 km tocam sempre."); l.addView(e);
    for (int k = 0; k < 2; k++) { final int i = k; String r = i == 0 ? "Começa às " : "Termina às "; Button b = botao(r + hm(h[i]), 0xFF1B2D47, 0xFF6CCBF5, null);
      b.setOnClickListener(v -> new TimePickerDialog(this, (x, a, m) -> { h[i] = a * 60 + m; b.setText(r + hm(h[i])); }, h[i] / 60, h[i] % 60, true).show()); l.addView(b); }
    new AlertDialog.Builder(this).setTitle("Modo noite").setView(l).setNegativeButton("Cancelar", null)
        .setPositiveButton("Salvar", (d, w) -> { p.edit().putBoolean("noite", s.isChecked()).putInt("noiteIni", h[0]).putInt("noiteFim", h[1]).apply(); atualizar(); }).show();
  }
  void permitirInstalar() { try { startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + getPackageName()))); } catch (ActivityNotFoundException e) { info(); } }
  void instalarNova() {
    if (!getPackageManager().canRequestPackageInstalls()) { permitirInstalar(); return; }
    if (instalando) return; instalando = true; Toast.makeText(this, "Baixando a versão nova…", Toast.LENGTH_SHORT).show();
    new Thread(() -> { try { Atualizacao.instalar(getApplicationContext()); } catch (Exception e) { runOnUiThread(() -> Toast.makeText(this, "Não consegui baixar. Tente de novo.", Toast.LENGTH_LONG).show()); } instalando = false; }).start();
  }
  void atualizar() {
    SharedPreferences p = VigiaService.prefs(this); long ok = p.getLong("ultimaOk", 0);
    estado.setText((ok > 0 && System.currentTimeMillis() - ok < 30 * 60000L ? "✅ Vigia ligado, mesmo com o app fechado\n" : "⏳ Vigia ligado, aguardando dados\n") + "Avisa com chuva a até 5 km · versão " + versao() + "\n" + p.getString("resumo", "Conferindo a chuva…"));
    List<Button> l = new ArrayList<>(); int am = 0xFFFFC94D, pr = 0xFF1A1300;
    if (!temAviso()) l.add(botao("Permitir notificações", am, pr, v -> info()));
    if (!temLocal()) l.add(botao("Permitir localização (usando Morungaba)", am, pr, v -> info()));
    if (!semBateria()) l.add(botao("Permitir funcionar com a tela apagada", am, pr, v -> bateria()));
    if ("xiaomi redmi poco".contains(Build.MANUFACTURER.toLowerCase(Locale.ROOT)) && !p.getBoolean("autoVisto", false)) l.add(botao("Ligar início automático", am, pr, v -> autoInicio()));
    if (Atualizacao.disponivel(this)) l.add(botao("Atualizar para a versão " + p.getString("novaNome", "nova"), 0xFF4CC9F0, pr, v -> instalarNova()));
    else if (!getPackageManager().canRequestPackageInstalls()) l.add(botao("Permitir atualização automática", am, pr, v -> permitirInstalar()));
    noite.setText(p.getBoolean("noite", true) ? "🌙 " + hm(p.getInt("noiteIni", 1320)) + " às " + hm(p.getInt("noiteFim", 360)) : "🌙 Modo noite: não");
    StringBuilder k = new StringBuilder(); for (Button b : l) k.append(b.getText());
    if (!k.toString().equals(pendencias.getTag())) { pendencias.setTag(k.toString()); pendencias.removeAllViews(); for (Button b : l) pendencias.addView(b); }
  }
  @Override protected void onResume() { super.onResume(); visivel = true; h.post(tick); new Thread(() -> Atualizacao.conferir(getApplicationContext(), false)).start(); }
  @Override protected void onPause() { super.onPause(); visivel = false; h.removeCallbacks(tick); }
  @Override public void onBackPressed() { moveTaskToBack(true); }
}
