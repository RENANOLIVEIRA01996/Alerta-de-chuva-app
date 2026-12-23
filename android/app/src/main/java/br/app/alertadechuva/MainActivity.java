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
  TextView estado; boolean instalando; LinearLayout pendencias; WebView web; final Handler h = new Handler(Looper.getMainLooper());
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
    Button t = botao("Testar alerta", 0xFF1B2D47, 0xFF6CCBF5, v -> testar()); Button aj = botao("⚙️ Ajustes", 0xFF1B2D47, 0xFF6CCBF5, v -> startActivity(new Intent(this, AjustesActivity.class)));
    for (Button b : new Button[]{t, aj}) { LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, dp(48), 1); l.topMargin = dp(8); if (b == aj) l.leftMargin = dp(8); b.setPadding(dp(4), 0, dp(4), 0); b.setTextSize(14); linha.addView(b, l); }
    topo.addView(linha);
    raiz.addView(topo);
    web = new WebView(this); web.setBackgroundColor(0xFF0B1626);
    WebSettings w = web.getSettings(); w.setJavaScriptEnabled(true); w.setDomStorageEnabled(true); w.setGeolocationEnabled(true);
    web.setWebChromeClient(new WebChromeClient() {
      @Override public void onGeolocationPermissionsShowPrompt(String o, GeolocationPermissions.Callback c) { c.invoke(o, o.startsWith("https://renanoliveira01996.github.io") && temLocal(), false); }
    });
    web.setWebViewClient(new WebViewClient() {
      // raios, avisos e nome da cidade do mapa: o celular busca direto da fonte
      @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
        Uri u = r.getUrl(); String c = u.getPath() == null ? "" : u.getPath();
        if (!"raw.githubusercontent.com".equals(u.getHost())) return null;
        try {
          double la = u.getQueryParameter("lat") == null ? 0 : Double.parseDouble(u.getQueryParameter("lat")), lo = u.getQueryParameter("lon") == null ? 0 : Double.parseDouble(u.getQueryParameter("lon")); String j;
          if (c.endsWith("/dados/raios.json")) j = Raios.paraMapa(la, lo);
          else if (c.endsWith("/dados/alertas.json")) j = Clima.avisosParaMapa();
          else if (c.endsWith("/dados/nome.json")) {
            List<android.location.Address> l = new android.location.Geocoder(MainActivity.this, new Locale("pt", "BR")).getFromLocation(la, lo, 1);
            android.location.Address a = l == null || l.isEmpty() ? null : l.get(0); String n = a == null ? "" : a.getLocality() != null ? a.getLocality() : a.getSubAdminArea() != null ? a.getSubAdminArea() : "";
            j = new org.json.JSONObject().put("nome", n.isEmpty() || a.getAdminArea() == null ? n : n + ", " + a.getAdminArea()).toString();
          } else return null;
          android.util.Log.i(VigiaService.TAG, "mapa: " + c.substring(c.lastIndexOf('/') + 1) + " direto da fonte, " + j.length() + " bytes");
          return new WebResourceResponse("application/json", "UTF-8", 200, "OK", Collections.singletonMap("Access-Control-Allow-Origin", "*"), new java.io.ByteArrayInputStream(j.getBytes("UTF-8")));
        } catch (Exception e) { android.util.Log.w(VigiaService.TAG, "mapa: " + e); return null; }
      }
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
  boolean temSempre() { return Build.VERSION.SDK_INT < 29 || checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED; }
  boolean temAviso() { return Build.VERSION.SDK_INT < 33 || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED; }
  boolean semBateria() { return getSystemService(PowerManager.class).isIgnoringBatteryOptimizations(getPackageName()); }
  void iniciar() {
    VigiaService.prefs(this).edit().putBoolean("ligado", true).apply(); VigiaService.enviar(this, VigiaService.CHECAR);
    if (web.getUrl() == null) web.loadUrl(SITE + "&km=" + new Ajustes(this).km());
  }
  @Override public void onRequestPermissionsResult(int r, String[] p, int[] g) {
    if (r == 2) { VigiaService.enviar(this, VigiaService.CHECAR); if (!temSempre()) info(); return; }
    iniciar(); if (!semBateria()) bateria(); }
  void bateria() { try { startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + getPackageName()))); } catch (ActivityNotFoundException e) { info(); } }
  void info() { startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()))); }
  void autoInicio() {
    VigiaService.prefs(this).edit().putBoolean("autoVisto", true).apply();
    try { startActivity(new Intent().setClassName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity")); } catch (Exception e) { info(); }
  }
  void testar() {
    new AlertDialog.Builder(this).setTitle("Qual alerta testar?").setItems(new String[]{"Chuva forte", "Chuva fraca", "Raios"}, (d, i) -> {
      VigiaService.agendar(this, new String[]{VigiaService.TESTE, VigiaService.TESTE_FRACA, VigiaService.TESTE_RAIO}[i], 15000);
      Toast.makeText(this, "Feche o app agora. Toca em 15 segundos.", Toast.LENGTH_LONG).show();
    }).show();
  }
  String versao() { try { return getPackageManager().getPackageInfo(getPackageName(), 0).versionName; } catch (PackageManager.NameNotFoundException e) { return "?"; } }
  static String hm(int m) { return String.format(Locale.US, "%d:%02d", m / 60, m % 60); }
  void permitirInstalar() { try { startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + getPackageName()))); } catch (ActivityNotFoundException e) { info(); } }
  void instalarNova() {
    if (!getPackageManager().canRequestPackageInstalls()) { permitirInstalar(); return; }
    if (instalando) return; instalando = true; Toast.makeText(this, "Baixando a versão nova…", Toast.LENGTH_SHORT).show();
    new Thread(() -> { try { Atualizacao.instalar(getApplicationContext()); } catch (Exception e) { runOnUiThread(() -> Toast.makeText(this, "Não consegui baixar. Tente de novo.", Toast.LENGTH_LONG).show()); } instalando = false; }).start();
  }
  void atualizar() {
    SharedPreferences p = VigiaService.prefs(this); long ok = p.getLong("ultimaOk", 0);
    estado.setText((ok > 0 && System.currentTimeMillis() - ok < 30 * 60000L ? "✅ Vigia ligado, mesmo com o app fechado\n" : "⏳ Vigia ligado, aguardando dados\n") + "Avisa com chuva a até " + new Ajustes(this).km() + " km · volume " + new Ajustes(this).volume() + "%" + (p.getBoolean("noite", true) ? " · silêncio " + hm(new Ajustes(this).ini()) + " às " + hm(new Ajustes(this).fim()) : "") + " · versão " + versao() + "\n" + p.getString("resumo", "Conferindo a chuva…"));
    List<Button> l = new ArrayList<>(); int am = 0xFFFFC94D, pr = 0xFF1A1300;
    if (!temAviso()) l.add(botao("Permitir notificações", am, pr, v -> info()));
    if (!temLocal()) l.add(botao("Permitir localização (usando Morungaba)", am, pr, v -> info()));
    else if (!temSempre()) l.add(botao("Permitir localização o tempo todo", am, pr, v -> requestPermissions(new String[]{Manifest.permission.ACCESS_BACKGROUND_LOCATION}, 2)));
    if (!semBateria()) l.add(botao("Permitir funcionar com a tela apagada", am, pr, v -> bateria()));
    if ("xiaomi redmi poco".contains(Build.MANUFACTURER.toLowerCase(Locale.ROOT)) && !p.getBoolean("autoVisto", false)) l.add(botao("Ligar início automático", am, pr, v -> autoInicio()));
    if (Atualizacao.disponivel(this)) l.add(botao("Atualizar para a versão " + p.getString("novaNome", "nova"), 0xFF4CC9F0, pr, v -> instalarNova()));
    else if (!getPackageManager().canRequestPackageInstalls()) l.add(botao("Permitir atualização automática", am, pr, v -> permitirInstalar()));
    StringBuilder k = new StringBuilder(); for (Button b : l) k.append(b.getText());
    if (!k.toString().equals(pendencias.getTag())) { pendencias.setTag(k.toString()); pendencias.removeAllViews(); for (Button b : l) pendencias.addView(b); }
  }
  @Override protected void onResume() { super.onResume(); visivel = true; web.onResume(); web.evaluateJavascript("window.definirRaio&&definirRaio(" + new Ajustes(this).km() + ")", null); h.post(tick); new Thread(() -> Atualizacao.conferir(getApplicationContext(), false)).start(); }
  @Override protected void onPause() { super.onPause(); visivel = false; web.onPause(); h.removeCallbacks(tick); }
  @Override public void onBackPressed() { moveTaskToBack(true); }
}
