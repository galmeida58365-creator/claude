package br.controleremoto.app;

import android.app.Activity;
import android.content.Context;
import android.hardware.ConsumerIrManager;
import android.os.Bundle;
import android.view.HapticFeedbackConstants;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/** Mostra a tela do controle (assets/index.html) e liga os botões ao emissor infravermelho. */
public class MainActivity extends Activity {
    private WebView web;
    private ConsumerIrManager ir;
    private final ExecutorService fila = Executors.newSingleThreadExecutor();
    private final AtomicInteger pendentes = new AtomicInteger();

    @Override
    protected void onCreate(Bundle estado) {
        super.onCreate(estado);
        ir = (ConsumerIrManager) getSystemService(Context.CONSUMER_IR_SERVICE);

        web = new WebView(this);
        web.setBackgroundColor(getResources().getColor(R.color.fundo, getTheme()));
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        web.addJavascriptInterface(new Ponte(), "IR");
        setContentView(web);
        web.loadUrl("file:///android_asset/index.html");
    }

    @Override
    protected void onDestroy() {
        fila.shutdownNow();
        super.onDestroy();
    }

    /** Funções que a página chama como window.IR.nome(...). */
    private class Ponte {
        @JavascriptInterface
        public boolean temEmissor() {
            return ir != null && ir.hasIrEmitter();
        }

        /** Envia um sinal. padrao = durações em microssegundos (liga, desliga, liga...), separadas por vírgula. */
        @JavascriptInterface
        public boolean transmitir(final int frequencia, String padrao) {
            if (!temEmissor()) return false;
            String[] partes = padrao.split(",");
            final int[] tempos = new int[partes.length];
            for (int i = 0; i < partes.length; i++) tempos[i] = Integer.parseInt(partes[i].trim());
            // Segurando o botão chegam muitos pedidos; descarta o excesso para não continuar mandando depois de soltar.
            if (pendentes.get() > 1) return true;
            pendentes.incrementAndGet();
            fila.execute(new Runnable() {
                @Override
                public void run() {
                    try {
                        ir.transmit(frequencia, tempos);
                    } catch (Exception ignorado) {
                        // Emissor ocupado ou indisponível: ignora este toque.
                    } finally {
                        pendentes.decrementAndGet();
                    }
                }
            });
            return true;
        }

        @JavascriptInterface
        public void vibrar() {
            web.post(new Runnable() {
                @Override
                public void run() {
                    web.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY,
                            HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING);
                }
            });
        }
    }
}
