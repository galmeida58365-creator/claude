package br.controlehtv.app;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.hardware.ConsumerIrManager;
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
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Tela do controle (index.html dentro do app) e a ponte para:
 * - a Conexao, que fala com o HTV pelo Wi-Fi;
 * - o emissor infravermelho, para as TVs LG e Samsung e o HTV no modo Infra.
 */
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
    /** Para onde vão os botões de volume do celular: "rede" (HTV), "ir" ou "nenhum" (aba Casa). */
    private volatile String modoVolume = "nenhum";
    private ConsumerIrManager ir;
    private final ExecutorService filaIr = Executors.newSingleThreadExecutor();
    private final AtomicInteger irPendentes = new AtomicInteger();

    @Override
    protected void onCreate(Bundle estado) {
        super.onCreate(estado);
        prefs = getSharedPreferences("controle", MODE_PRIVATE);
        volumeDoCelular = prefs.getBoolean("volume_celular", true);
        vibrador = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
        ir = (ConsumerIrManager) getSystemService(Context.CONSUMER_IR_SERVICE);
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
        web.addJavascriptInterface(new Ponte(), "Nativo");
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
    protected void onDestroy() {
        filaIr.shutdownNow();
        super.onDestroy();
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

    /** Os botões de volume do celular mexem no volume do aparelho da aba aberta. */
    private boolean volumeVaiParaAparelho(int codigo) {
        if (!volumeDoCelular) return false;
        if (codigo != KeyEvent.KEYCODE_VOLUME_UP && codigo != KeyEvent.KEYCODE_VOLUME_DOWN) return false;
        String m = modoVolume;
        if ("rede".equals(m)) return conexao.alvo() != null;
        if ("ir".equals(m)) return temEmissor();
        return false;
    }

    @Override
    public boolean onKeyDown(int codigo, KeyEvent ev) {
        if (volumeVaiParaAparelho(codigo)) {
            // A página manda pelo caminho certo (Wi-Fi ou infravermelho) e vibra.
            emitir("{\"tipo\":\"volume\",\"subir\":" + (codigo == KeyEvent.KEYCODE_VOLUME_UP) + "}");
            return true;
        }
        return super.onKeyDown(codigo, ev);
    }

    @Override
    public boolean onKeyUp(int codigo, KeyEvent ev) {
        if (volumeVaiParaAparelho(codigo)) return true;
        return super.onKeyUp(codigo, ev);
    }

    private boolean temEmissor() {
        try {
            return ir != null && ir.hasIrEmitter();
        } catch (Exception e) {
            return false;
        }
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

        @JavascriptInterface public void modoVolume(String m) { modoVolume = m == null ? "nenhum" : m; }

        @JavascriptInterface public boolean temEmissor() { return MainActivity.this.temEmissor(); }

        /** Envia um sinal infravermelho. padrao = durações em microssegundos (aceso, apagado, ...), separadas por vírgula. */
        @JavascriptInterface public boolean transmitir(final int frequencia, String padrao) {
            if (!temEmissor() || padrao == null) return false;
            String[] partes = padrao.split(",");
            final int[] tempos = new int[partes.length];
            try {
                for (int i = 0; i < partes.length; i++) tempos[i] = Integer.parseInt(partes[i].trim());
            } catch (NumberFormatException e) {
                return false;
            }
            // Segurando o botão chegam muitos pedidos; descarta o excesso para não continuar mandando depois de soltar.
            if (irPendentes.get() > 1) return true;
            irPendentes.incrementAndGet();
            try {
                filaIr.execute(new Runnable() {
                    public void run() {
                        try {
                            ir.transmit(frequencia, tempos);
                        } catch (Exception ignorado) {
                            // Emissor ocupado ou indisponível: ignora este toque.
                        } finally {
                            irPendentes.decrementAndGet();
                        }
                    }
                });
            } catch (Exception e) {
                irPendentes.decrementAndGet();
                return false;
            }
            return true;
        }
    }
}
