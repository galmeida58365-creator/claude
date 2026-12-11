package br.aumentarvolume.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.View;

import java.util.Locale;

/** Botão de volume de amplificador: arraste em volta para ir de 100% a 300%. */
public class DialView extends View {
    interface Mudou { void mudou(int pct); }

    static final int MIN = 100, MAX = 300, PASSO = 5;
    static final int AMARELO = 0xFFFFD23F, QUENTE = 0xFFFF5F7A, TRILHO = 0xFF2E2E2E;

    int valor = 150;
    boolean ligado;
    Mudou ouvinte;

    private final Paint trilho = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint arco = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint risco = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rotulo = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint botao = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint borda = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ponto = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint numero = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint legenda = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF caixa = new RectF();
    private float cx, cy, raio;

    public DialView(Context c) {
        super(c);
        trilho.setStyle(Paint.Style.STROKE);
        trilho.setStrokeCap(Paint.Cap.ROUND);
        trilho.setColor(TRILHO);
        arco.setStyle(Paint.Style.STROKE);
        arco.setStrokeCap(Paint.Cap.ROUND);
        risco.setColor(0xFF6A6A6A);
        risco.setStrokeCap(Paint.Cap.ROUND);
        rotulo.setColor(0xFFBDBDBD);
        rotulo.setTextAlign(Paint.Align.CENTER);
        rotulo.setTypeface(Typeface.DEFAULT_BOLD);
        borda.setStyle(Paint.Style.STROKE);
        borda.setColor(0xFF4A4A4A);
        numero.setTextAlign(Paint.Align.CENTER);
        numero.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        legenda.setTextAlign(Paint.Align.CENTER);
        legenda.setColor(0xFFA8A8A8);
        setClickable(true);
        atualizarDescricao();
    }

    void definir(int pct, boolean ligado) {
        valor = Math.max(MIN, Math.min(MAX, pct));
        this.ligado = ligado;
        atualizarDescricao();
        invalidate();
    }

    private void atualizarDescricao() {
        setContentDescription("Volume " + valor + " por cento. Arraste em volta para mudar.");
    }

    static String decibeis(int pct) {
        return String.format(new Locale("pt", "BR"), "+%.1f dB", BoostService.milibeis(pct) / 100.0);
    }

    @Override
    protected void onMeasure(int w, int h) {
        int largura = getDefaultSize(getSuggestedMinimumWidth(), w);
        int altura = Math.min(largura, Math.round(340 * getResources().getDisplayMetrics().density));
        setMeasuredDimension(largura, altura);
    }

    private float angulo(int v) {
        return 135f + 270f * (v - MIN) / (MAX - MIN);
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight(), lado = Math.min(w, h);
        cx = w / 2f;
        cy = h / 2f + lado * 0.03f;
        raio = lado * 0.38f;
        float grossura = lado * 0.06f;
        caixa.set(cx - raio, cy - raio, cx + raio, cy + raio);

        trilho.setStrokeWidth(grossura);
        c.drawArc(caixa, 135, 270, false, trilho);

        // Até 200% em amarelo; acima disso em rosa, que é onde começa a distorcer.
        float fr = (valor - MIN) / (float) (MAX - MIN);
        arco.setStrokeWidth(grossura);
        int corValor = ligado ? AMARELO : 0xFF8A8A8A;
        int corQuente = ligado ? QUENTE : 0xFF6E6E6E;
        if (fr > 0.5f) {
            arco.setColor(corQuente);
            c.drawArc(caixa, 135 + 135, 270 * (fr - 0.5f), false, arco);
        }
        arco.setColor(corValor);
        c.drawArc(caixa, 135, 270 * Math.min(fr, 0.5f) + 0.01f, false, arco);

        // Marcas a cada 25%, números a cada 50%, por fora do arco.
        rotulo.setTextSize(lado * 0.045f);
        for (int v = MIN; v <= MAX; v += 25) {
            double a = Math.toRadians(angulo(v));
            boolean grande = v % 50 == 0;
            float r1 = raio - grossura * 0.9f, r2 = raio - grossura * (grande ? 1.6f : 1.3f);
            risco.setStrokeWidth(grande ? lado * 0.009f : lado * 0.006f);
            c.drawLine(cx + (float) Math.cos(a) * r1, cy + (float) Math.sin(a) * r1,
                    cx + (float) Math.cos(a) * r2, cy + (float) Math.sin(a) * r2, risco);
            if (grande) {
                float rr = raio + grossura * 1.25f;
                c.drawText(String.valueOf(v), cx + (float) Math.cos(a) * rr,
                        cy + (float) Math.sin(a) * rr + rotulo.getTextSize() * 0.35f, rotulo);
            }
        }

        // O botão em si, com luz vindo de cima.
        float rb = raio * 0.66f;
        botao.setShader(new RadialGradient(cx, cy - rb * 0.5f, rb * 1.6f, 0xFF3C3C3C, 0xFF0E0E0E, Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy + lado * 0.012f, rb, sombra());
        c.drawCircle(cx, cy, rb, botao);
        borda.setStrokeWidth(lado * 0.006f);
        c.drawCircle(cx, cy, rb, borda);
        double a = Math.toRadians(angulo(valor));
        ponto.setColor(valor > 200 ? corQuente : corValor);
        c.drawCircle(cx + (float) Math.cos(a) * rb * 0.78f, cy + (float) Math.sin(a) * rb * 0.78f, lado * 0.02f, ponto);

        numero.setColor(ligado ? 0xFFFFFFFF : 0xFF9A9A9A);
        numero.setTextSize(rb * 0.52f);
        c.drawText(valor + "%", cx, cy + rb * 0.12f, numero);
        legenda.setTextSize(rb * 0.17f);
        c.drawText(ligado ? decibeis(valor) : "desligado", cx, cy + rb * 0.42f, legenda);
    }

    private final Paint sombraPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private Paint sombra() {
        sombraPaint.setColor(0x66000000);
        return sombraPaint;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        int acao = e.getActionMasked();
        if (acao == MotionEvent.ACTION_DOWN || acao == MotionEvent.ACTION_MOVE) {
            if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
            double graus = Math.toDegrees(Math.atan2(e.getY() - cy, e.getX() - cx));
            double t = ((graus - 135) % 360 + 360) % 360;
            if (t > 270) t = t < 315 ? 270 : 0; // vão embaixo: gruda na ponta mais perto
            int v = MIN + (int) Math.round(t / 270 * (MAX - MIN) / PASSO) * PASSO;
            // Arrastando, não deixa pular de uma ponta à outra pelo vão (100% para 300% de uma vez).
            boolean pulo = acao == MotionEvent.ACTION_MOVE && Math.abs(v - valor) > 100;
            if (v != valor && !pulo) {
                valor = v;
                atualizarDescricao();
                invalidate();
                if (ouvinte != null) ouvinte.mudou(v);
            }
            return true;
        }
        if (acao == MotionEvent.ACTION_UP) performClick();
        return super.onTouchEvent(e) || acao == MotionEvent.ACTION_UP;
    }

    @Override
    public boolean performClick() {
        return super.performClick();
    }
}
