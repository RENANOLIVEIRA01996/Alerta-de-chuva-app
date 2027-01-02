package br.app.alertadechuva;
import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.webkit.*;
import android.widget.*;
import java.util.*;

public class MainActivity extends Activity {
  static final String BASE = "https://appassets.androidplatform.net/";
  static volatile boolean visivel;
  volatile boolean instalando; WebView web; volatile int topo;

  @Override protected void onCreate(Bundle s) {
    super.onCreate(s);
    getWindow().setStatusBarColor(0); getWindow().setNavigationBarColor(0xFFFFFFFF);
    FrameLayout raiz = new FrameLayout(this); raiz.setBackgroundColor(0xFFFFFFFF);
    web = new WebView(this); web.setBackgroundColor(0xFF7FAEDC); web.setOverScrollMode(View.OVER_SCROLL_NEVER); web.setVerticalScrollBarEnabled(false);
    WebSettings w = web.getSettings(); w.setJavaScriptEnabled(true); w.setDomStorageEnabled(true); w.setGeolocationEnabled(true); w.setTextZoom(100); w.setAllowFileAccess(false); w.setAllowContentAccess(false);
    barra(true);
    raiz.setOnApplyWindowInsetsListener((v, in) -> { topo = Math.round(in.getSystemWindowInsetTop() / getResources().getDisplayMetrics().density); v.setPadding(0, 0, 0, in.getSystemWindowInsetBottom()); web.evaluateJavascript("window.margem&&margem(" + topo + ")", null); return in; });
    web.addJavascriptInterface(new Ponte(), "App");
    web.setWebChromeClient(new WebChromeClient() {
      @Override public void onGeolocationPermissionsShowPrompt(String o, GeolocationPermissions.Callback c) { c.invoke(o, o.startsWith("https://appassets.androidplatform.net") && temLocal(), false); }
      @Override public boolean onConsoleMessage(ConsoleMessage m) { if (m.messageLevel() == ConsoleMessage.MessageLevel.ERROR) android.util.Log.w(VigiaService.TAG, "pagina: " + m.message() + " linha " + m.lineNumber()); return true; }
    });
    web.setWebViewClient(new WebViewClient() {
      @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
        Uri u = r.getUrl(); String c = u.getPath() == null ? "" : u.getPath();
        if ("appassets.androidplatform.net".equals(u.getHost())) try {   // arquivos que vem dentro do app
          String n = c.length() < 2 ? "app.html" : c.substring(1), t = n.endsWith(".html") ? "text/html" : n.endsWith(".js") ? "text/javascript" : n.endsWith(".css") ? "text/css" : n.endsWith(".webp") ? "image/webp" : n.endsWith(".woff2") ? "font/woff2" : n.endsWith(".png") ? "image/png" : "application/octet-stream";
          return new WebResourceResponse(t, t.startsWith("text") ? "UTF-8" : null, getAssets().open(n));
        } catch (java.io.IOException e) { return new WebResourceResponse("text/plain", "UTF-8", 404, "Nao encontrado", new HashMap<>(), new java.io.ByteArrayInputStream(new byte[0])); }
        // raios, avisos e nome da cidade: o celular busca direto da fonte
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
        if ("appassets.androidplatform.net".equals(r.getUrl().getHost())) return false;
        try { startActivity(new Intent(Intent.ACTION_VIEW, r.getUrl())); } catch (ActivityNotFoundException e) {} return true;
      }
    });
    raiz.addView(web, new FrameLayout.LayoutParams(-1, -1)); setContentView(raiz);
    List<String> p = new ArrayList<>();
    if (!temLocal()) { p.add(Manifest.permission.ACCESS_COARSE_LOCATION); p.add(Manifest.permission.ACCESS_FINE_LOCATION); }
    if (!temAviso()) p.add(Manifest.permission.POST_NOTIFICATIONS);
    if (p.isEmpty()) iniciar(); else requestPermissions(p.toArray(new String[0]), 1);
  }
  /** claro = icones brancos na barra de cima. */
  void barra(boolean claro) {
    web.setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR | (claro ? 0 : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR));
  }

  /** O que a pagina (que vem dentro do app) pode ler e pedir. */
  class Ponte {
    final Set<String> NUM = new HashSet<>(Arrays.asList("km", "kmRaio", "volume", "vezes", "noiteIni", "noiteFim", "m_fraca", "m_forte", "m_raio", "m_inmet")), LOG = new HashSet<>(Arrays.asList("vibrar", "noite", "noiteTudo"));
    @JavascriptInterface public String estado() {
      SharedPreferences p = VigiaService.prefs(MainActivity.this); Ajustes a = new Ajustes(MainActivity.this);
      try {
        org.json.JSONArray f = new org.json.JSONArray();
        if (!temAviso()) f.put("aviso"); if (!temLocal()) f.put("local"); else if (!temSempre()) f.put("sempre"); if (!semBateria()) f.put("bateria");
        if ("xiaomi redmi poco".contains(Build.MANUFACTURER.toLowerCase(Locale.ROOT)) && !p.getBoolean("autoVisto", false)) f.put("auto");
        if (Atualizacao.disponivel(MainActivity.this)) f.put("atualizar"); else if (!getPackageManager().canRequestPackageInstalls()) f.put("instalar");
        return new org.json.JSONObject().put("topo", topo).put("versao", versao()).put("nova", p.getString("novaNome", "")).put("falta", f).put("resumo", p.getString("resumo", "")).put("ultimaOk", p.getLong("ultimaOk", 0))
          .put("lat", Double.parseDouble(p.getString("lat", "" + VigiaService.CASA_LAT))).put("lon", Double.parseDouble(p.getString("lon", "" + VigiaService.CASA_LON))).put("temLocal", temLocal())
          .put("tKm", p.getFloat("tKm", 999)).put("tForte", p.getFloat("tForte", 999)).put("tDir", p.getInt("tDir", 0)).put("tVindo", p.getBoolean("tVindo", false)).put("tMin", p.getInt("tMin", 0)).put("tRaio", p.getFloat("tRaio", 999)).put("tHora", p.getLong("tHora", 0))
          .put("km", a.km()).put("kmRaio", a.kmRaio()).put("volume", a.volume()).put("vezes", a.vezes()).put("vibrar", a.vibrar()).put("noite", p.getBoolean("noite", true)).put("noiteTudo", a.noiteTudo()).put("noiteIni", a.ini()).put("noiteFim", a.fim())
          .put("m_fraca", a.modo("fraca")).put("m_forte", a.modo("forte")).put("m_raio", a.modo("raio")).put("m_inmet", a.modo("inmet")).toString();
      } catch (org.json.JSONException e) { return "{}"; }
    }
    @JavascriptInterface public boolean salvar(String chave, String valor) {
      SharedPreferences.Editor e = VigiaService.prefs(MainActivity.this).edit();
      try { if (NUM.contains(chave)) e.putInt(chave, Integer.parseInt(valor)); else if (LOG.contains(chave)) e.putBoolean(chave, valor.equals("true")); else return false; } catch (NumberFormatException x) { return false; }
      return e.commit();
    }
    @JavascriptInterface public void acao(String a) { runOnUiThread(() -> {
      switch (a) {
        case "checar": VigiaService.enviar(MainActivity.this, VigiaService.CHECAR); break;
        case "parar": VigiaService.enviar(MainActivity.this, VigiaService.PARAR); break;
        case "ouvir": VigiaService.enviar(MainActivity.this, VigiaService.TESTE); break;
        case "testar": testar(); break;
        case "aviso": case "local": info(); break;
        case "sempre": requestPermissions(new String[]{Manifest.permission.ACCESS_BACKGROUND_LOCATION}, 2); break;
        case "bateria": bateria(); break;
        case "auto": autoInicio(); break;
        case "instalar": permitirInstalar(); break;
        case "atualizar": instalarNova(); break;
        case "claro": barra(true); break;
        case "escuro": barra(false); break;
      }
    }); }
  }

  boolean temLocal() { return checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED; }
  boolean temSempre() { return Build.VERSION.SDK_INT < 29 || checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED; }
  boolean temAviso() { return Build.VERSION.SDK_INT < 33 || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED; }
  boolean semBateria() { return getSystemService(PowerManager.class).isIgnoringBatteryOptimizations(getPackageName()); }
  void iniciar() {
    VigiaService.prefs(this).edit().putBoolean("ligado", true).apply(); VigiaService.enviar(this, VigiaService.CHECAR);
    if (web.getUrl() == null) web.loadUrl(BASE + "app.html");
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
  @Override protected void onResume() { super.onResume(); visivel = true; web.onResume(); web.evaluateJavascript("window.voltou&&voltou()", null); new Thread(() -> Atualizacao.conferir(getApplicationContext(), false)).start(); }
  @Override protected void onPause() { super.onPause(); visivel = false; web.onPause(); }
  @Override public void onBackPressed() { web.evaluateJavascript("window.voltar?voltar():false", r -> { if (!"true".equals(r)) moveTaskToBack(true); }); }
}
