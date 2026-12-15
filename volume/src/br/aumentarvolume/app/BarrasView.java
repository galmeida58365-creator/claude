package br.aumentarvolume.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;

import java.util.Random;

/**
 * Barrinhas de som que pulam enquanto o reforço está ligado e algo está tocando, como o painel
 * de um aparelho de som. É uma animação: não lê a música (isso exigiria gravar o som).
 * Pulam mais alto quanto maior o reforço; com o reforço desligado, ficam quietinhas embaixo.
 */
public class BarrasView extends View {
    private static final int N = 28;
    private static final float BASE = 0.05f;

    private final float[] altura = new float[N], alvo = new float[N], pico = new float[N];
    private final Random sorte = new Random();
    private final Paint barra = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint apagada = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tampa = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private boolean ativo, pausado;
    private float forca = 0.6f;
    private long ultimo, proximaBatida;

    public BarrasView(Context c) {
        super(c);
        apagada.setColor(0xFF242424);
        tampa.setColor(0xFFFFFFFF);
        for (int i = 0; i < N; i++) altura[i] = alvo[i] = pico[i] = BASE;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    /** Ligado e tocando: pulam; senão, descem devagar e param. */
    void definir(boolean ativo, int pct) {
        this.ativo = ativo;
        forca = 0.45f + 0.55f * Math.max(0, Math.min(200, pct - 100)) / 200f;
        acordar();
    }

    /** A tela saiu da frente: para de animar para não gastar bateria. */
    void pausar(boolean sim) {
        pausado = sim;
        acordar();
    }

    private void acordar() {
        ultimo = 0;
        postInvalidateOnAnimation();
    }

    @Override
    protected void onMeasure(int w, int h) {
        setMeasuredDimension(getDefaultSize(getSuggestedMinimumWidth(), w),
                Math.round(64 * getResources().getDisplayMetrics().density));
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        barra.setShader(new LinearGradient(0, h, 0, 0,
                new int[]{DialView.AMARELO, DialView.LARANJA, DialView.VERMELHO},
                new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
    }

    @Override
    protected void onDraw(Canvas c) {
        long agora = SystemClock.uptimeMillis();
        float passo = ultimo == 0 ? 1f : Math.min(3f, (agora - ultimo) / 16.7f);
        ultimo = agora;
        boolean pulando = ativo && !pausado;

        if (pulando && agora >= proximaBatida) {
            // Uma "batida": os graves sobem juntos, de tempos em tempos.
            proximaBatida = agora + 380 + sorte.nextInt(220);
            for (int i = 0; i < N / 3; i++) alvo[i] = Math.max(alvo[i], forca * (0.75f + 0.25f * sorte.nextFloat()));
        }
        boolean mexendo = false;
        for (int i = 0; i < N; i++) {
            if (pulando) {
                if (sorte.nextFloat() < 0.12f * passo) {
                    float graves = 1f - 0.5f * i / (N - 1);
                    alvo[i] = BASE + (forca - BASE) * graves * (0.2f + 0.8f * (float) Math.pow(sorte.nextFloat(), 0.7));
                }
            } else {
                alvo[i] = BASE;
            }
            float d = alvo[i] - altura[i];
            altura[i] += d * (d > 0 ? Math.min(1f, 0.45f * passo) : Math.min(1f, 0.10f * passo));
            if (pulando && Math.abs(d) < 0.02f) alvo[i] = BASE + (alvo[i] - BASE) * 0.5f;
            // A tampinha branca fica um pouco no alto e cai devagar.
            pico[i] = Math.max(altura[i], pico[i] - 0.012f * passo);
            if (Math.abs(d) > 0.003f || pico[i] - altura[i] > 0.003f) mexendo = true;
        }

        float w = getWidth(), h = getHeight();
        float larg = w / N, folga = larg * 0.28f, raio = (larg - folga) * 0.35f;
        for (int i = 0; i < N; i++) {
            float x = i * larg + folga / 2, x2 = x + larg - folga;
            r.set(x, 0, x2, h);
            c.drawRoundRect(r, raio, raio, apagada);
            float topo = h * (1 - altura[i]);
            r.set(x, topo, x2, h);
            c.drawRoundRect(r, raio, raio, ativo ? barra : apagada);
            if (ativo) {
                float tp = h * (1 - pico[i]) - h * 0.06f;
                tampa.setAlpha(200);
                r.set(x, Math.max(0, tp), x2, Math.max(0, tp) + h * 0.035f);
                c.drawRoundRect(r, raio, raio, tampa);
            }
        }
        if ((pulando || mexendo) && !pausado) postInvalidateOnAnimation();
    }
}
