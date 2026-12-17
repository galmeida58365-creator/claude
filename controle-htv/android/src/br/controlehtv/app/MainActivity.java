package br.controlehtv.app;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Bundle;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.view.KeyEvent;
import android.view.View;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.util.List;

/** Tela do controle (index.html dentro do app) + ponte para a Conexao, que fala com o HTV. */
public class MainActivity extends Activity implements Conexao.Ouvinte {
    private static final String PAGINA = "file:///android_asset/index.html";
    /** IP em que o HTV estava quando o app foi feito; se mudar, o app procura sozinho. */
    private static final String IP_INICIAL = "192.168.100.10";

    private WebView web;
    private Conexao conexao;
    private SharedPreferences prefs;
    private WifiManager.MulticastLock trava;
    private Vibrator vibrador;
    private volatile boolean volumeDoCelular = true;

    @Override
    protected void onCreate(Bundle estado) {
        super.onCreate(estado);
        prefs = getSharedPreferences("controle", MODE_PRIVATE);
        volumeDoCelular = prefs.getBoolean("volume_celular", true);
        vibrador = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
        WifiManager wifi = (WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE);
        if (wifi != null) {
            trava = wifi.createMulticastLock("controle-htv");
            trava.setReferenceCounted(false);
        }
        conexao = new Conexao(this, prefs.getString("ip", IP_INICIAL));

        web = new WebView(this);
        web.setBackgroundColor(getResources().getColor(R.color.fundo, getTheme()));
        web.setOverScrollMode(View.OVER_SCROLL_NEVER);
        web.setHapticFeedbackEnabled(false);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setTextZoom(100);
        s.setSupportZoom(false);
        web.addJavascriptInterface(new Ponte(), "HTVNativo");
        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, String url) {
                return !url.startsWith("file:///android_asset/");
            }
        });
        setContentView(web);
        web.loadUrl(PAGINA);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (trava != null) trava.acquire();
        conexao.iniciar();
    }

    @Override
    protected void onPause() {
        conexao.parar();
        if (trava != null && trava.isHeld()) trava.release();
        super.onPause();
    }

    @Override
    public void onBackPressed() {
        // Se houver uma janela aberta na tela, o Voltar fecha ela primeiro.
        web.evaluateJavascript("window.htv ? htv.voltar() : false", new ValueCallback<String>() {
            public void onReceiveValue(String fechou) {
                if (!"true".equals(fechou)) MainActivity.super.onBackPressed();
            }
        });
    }

    /** Os botões de volume do celular mexem no volume da TV. */
    @Override
    public boolean onKeyDown(int codigo, KeyEvent ev) {
        if (volumeDoCelular && conexao.alvo() != null
                && (codigo == KeyEvent.KEYCODE_VOLUME_UP || codigo == KeyEvent.KEYCODE_VOLUME_DOWN)) {
            conexao.tecla(codigo == KeyEvent.KEYCODE_VOLUME_UP ? 24 : 25, 0);
            vibrar(0);
            emitir("{\"tipo\":\"volume\",\"subir\":" + (codigo == KeyEvent.KEYCODE_VOLUME_UP) + "}");
            return true;
        }
        return super.onKeyDown(codigo, ev);
    }

    @Override
    public boolean onKeyUp(int codigo, KeyEvent ev) {
        if (volumeDoCelular && conexao.alvo() != null
                && (codigo == KeyEvent.KEYCODE_VOLUME_UP || codigo == KeyEvent.KEYCODE_VOLUME_DOWN)) return true;
        return super.onKeyUp(codigo, ev);
    }

    // ---------------------------------------------------------------- Conexao.Ouvinte

    private String ultimoIpSalvo;

    @Override
    public void estado(boolean online, String ip, String meuIp, boolean procurando, String problema) {
        if (ip != null && !ip.equals(ultimoIpSalvo)) {
            ultimoIpSalvo = ip;
            prefs.edit().putString("ip", ip).apply();
        }
        emitir("{\"tipo\":\"estado\",\"online\":" + online + ",\"ip\":" + json(ip) + ",\"meuIp\":" + json(meuIp)
                + ",\"procurando\":" + procurando + ",\"problema\":" + json(problema) + "}");
    }

    @Override
    public void encontrada(String ip) {
        emitir("{\"tipo\":\"encontrada\",\"ip\":" + json(ip) + "}");
    }

    @Override
    public void buscaTerminou(List<String> aparelhos) {
        StringBuilder sb = new StringBuilder("{\"tipo\":\"buscaTerminou\",\"aparelhos\":[");
        for (int i = 0; i < aparelhos.size(); i++) {
            if (i > 0) sb.append(',');
            sb.append(json(aparelhos.get(i)));
        }
        emitir(sb.append("]}").toString());
    }

    @Override
    @SuppressWarnings("deprecation")
    public Inet4Address ipDoWifi() {
        try {
            WifiManager w = (WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            int ip = w == null ? 0 : w.getConnectionInfo().getIpAddress();
            if (ip == 0) return null;
            byte[] b = {(byte) ip, (byte) (ip >> 8), (byte) (ip >> 16), (byte) (ip >> 24)};
            return (Inet4Address) InetAddress.getByAddress(b);
        } catch (Exception e) {
            return null;
        }
    }

    // ---------------------------------------------------------------- utilidades

    private void emitir(final String json) {
        runOnUiThread(new Runnable() {
            public void run() {
                if (web != null) web.evaluateJavascript("window.htv && htv.evento(" + json + ")", null);
            }
        });
    }

    /** 0 = toque leve (teclas), 1 = toque firme (OK, ligar). */
    private void vibrar(int forca) {
        if (vibrador == null || !vibrador.hasVibrator()) return;
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                vibrador.vibrate(VibrationEffect.createPredefined(
                        forca == 0 ? VibrationEffect.EFFECT_TICK : VibrationEffect.EFFECT_CLICK));
            } else {
                vibrador.vibrate(VibrationEffect.createOneShot(forca == 0 ? 12 : 25, VibrationEffect.DEFAULT_AMPLITUDE));
            }
        } catch (Exception ignorado) {
            // sem permissão ou sem motor: tudo bem
        }
    }

    private static String json(String s) {
        if (s == null) return "null";
        StringBuilder sb = new StringBuilder("\"");
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '"' || c == '\\') sb.append('\\').append(c);
            else if (c < 0x20) sb.append(String.format("\\u%04x", (int) c));
            else sb.append(c);
        }
        return sb.append('"').toString();
    }

    /** O que a página pode chamar (window.HTVNativo). */
    private final class Ponte {
        @JavascriptInterface public boolean tecla(int codigo, int meta) { return conexao.tecla(codigo, meta); }

        @JavascriptInterface public int texto(String s) { return conexao.texto(s); }

        @JavascriptInterface public void apagar(int vezes) { conexao.apagar(vezes); }

        @JavascriptInterface public void buscar() { conexao.buscar(); }

        @JavascriptInterface public boolean conectar(String ip) {
            if (!Conexao.ipValido(ip)) return false;
            conexao.conectar(ip.trim());
            return true;
        }

        @JavascriptInterface public void vibrar(int forca) { MainActivity.this.vibrar(forca); }

        @JavascriptInterface public void usarVolumeDoCelular(boolean sim) {
            volumeDoCelular = sim;
            prefs.edit().putBoolean("volume_celular", sim).apply();
        }

        @JavascriptInterface public boolean volumeDoCelular() { return volumeDoCelular; }

        @JavascriptInterface public String versao() { return BuildConfigVersao.NOME; }
    }
}
