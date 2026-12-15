package br.aumentarvolume.app;

import android.content.Context;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.View;

import java.util.Locale;

/**
 * Botão de volume de amplificador: arraste em volta para ir de 100% a 300%.
 * O arco vai do amarelo ao vermelho e brilha mais conforme o volume sobe; em volta, luzinhas
 * acendem até o valor escolhido, e o botão do meio tem borda serrilhada e um ponteiro aceso.
 */
public class DialView extends View {
    interface Mudou { void mudou(int pct); }

    static final int MIN = 100, MAX = 300, PASSO = 5;
    static final int AMARELO = 0xFFFFD23F, LARANJA = 0xFFFF9A1F, VERMELHO = 0xFFFF3B30;

    int valor = 150;
    boolean ligado;
    Mudou ouvinte;

    private final Paint moldura = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint aro = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint trilho = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint arco = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint brilho = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint luz = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rotulo = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sombra = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint botao = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint serrilha = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint face = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint reflexo = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ponteiro = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint numero = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint legenda = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF caixa = new RectF();
    private float cx, cy, raio;
    private float ladoShader = -1;
    private Shader degrade;

    public DialView(Context c) {
        super(c);
        // O brilho (desfoque) só é desenhado com a camada em software.
        setLayerType(LAYER_TYPE_SOFTWARE, null);
        aro.setStyle(Paint.Style.STROKE);
        aro.setColor(0xFF2C2C2C);
        trilho.setStyle(Paint.Style.STROKE);
        trilho.setStrokeCap(Paint.Cap.ROUND);
        trilho.setColor(0xFF242424);
        arco.setStyle(Paint.Style.STROKE);
        arco.setStrokeCap(Paint.Cap.ROUND);
        brilho.setStyle(Paint.Style.STROKE);
        brilho.setStrokeCap(Paint.Cap.ROUND);
        rotulo.setTextAlign(Paint.Align.CENTER);
        rotulo.setTypeface(Typeface.DEFAULT_BOLD);
        sombra.setColor(0xAA000000);
        serrilha.setStrokeCap(Paint.Cap.ROUND);
        reflexo.setStyle(Paint.Style.STROKE);
        ponteiro.setStrokeCap(Paint.Cap.ROUND);
        numero.setTextAlign(Paint.Align.CENTER);
        numero.setTypeface(Typeface.create("sans-serif-black", Typeface.BOLD));
        legenda.setTextAlign(Paint.Align.CENTER);
        legenda.setTypeface(Typeface.DEFAULT_BOLD);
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
        return String.format(new Locale("pt", "BR"), "+%.1f dB", BoostService.dbMostrado(pct));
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

    /** A cor do arco naquele ponto: amarelo em 100%, laranja em 200%, vermelho em 300%. */
    static int cor(int v) {
        float f = (v - MIN) / (float) (MAX - MIN);
        return f < 0.5f ? mistura(AMARELO, LARANJA, f * 2) : mistura(LARANJA, VERMELHO, (f - 0.5f) * 2);
    }

    static int mistura(int a, int b, float t) {
        t = Math.max(0, Math.min(1, t));
        int r = (int) (((a >> 16) & 255) + (((b >> 16) & 255) - ((a >> 16) & 255)) * t);
        int g = (int) (((a >> 8) & 255) + (((b >> 8) & 255) - ((a >> 8) & 255)) * t);
        int bl = (int) ((a & 255) + ((b & 255) - (a & 255)) * t);
        return 0xFF000000 | (r << 16) | (g << 8) | bl;
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight(), lado = Math.min(w, h);
        cx = w / 2f;
        cy = h / 2f + lado * 0.02f;
        raio = lado * 0.355f;
        float grossura = lado * 0.05f;
        caixa.set(cx - raio, cy - raio, cx + raio, cy + raio);
        if (ladoShader != lado) {
            ladoShader = lado;
            // Degradê que acompanha o arco: começa em 135° (100%) e vai até 405° (300%).
            SweepGradient sg = new SweepGradient(cx, cy, new int[]{AMARELO, LARANJA, VERMELHO, VERMELHO},
                    new float[]{0f, 0.375f, 0.75f, 1f});
            Matrix m = new Matrix();
            m.setRotate(135, cx, cy);
            sg.setLocalMatrix(m);
            degrade = sg;
        }

        // Moldura redonda escura atrás de tudo, como o painel de um amplificador.
        float rm = lado * 0.485f;
        moldura.setShader(new RadialGradient(cx, cy - rm * 0.4f, rm * 1.3f, 0xFF222222, 0xFF0C0C0C, Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, rm, moldura);
        aro.setStrokeWidth(lado * 0.004f);
        c.drawCircle(cx, cy, rm, aro);

        trilho.setStrokeWidth(grossura);
        c.drawArc(caixa, 135, 270, false, trilho);

        float fr = (valor - MIN) / (float) (MAX - MIN);
        float varre = Math.max(0.6f, 270 * fr);
        if (ligado) {
            // Brilho embaixo do arco: mais forte quanto mais alto o volume.
            brilho.setShader(degrade);
            brilho.setStrokeWidth(grossura * 1.9f);
            brilho.setMaskFilter(new BlurMaskFilter(grossura * 0.9f, BlurMaskFilter.Blur.NORMAL));
            brilho.setAlpha(110 + (int) (120 * fr));
            c.drawArc(caixa, 135, varre, false, brilho);
            arco.setShader(degrade);
        } else {
            arco.setShader(null);
            arco.setColor(0xFF5A5A5A);
        }
        arco.setStrokeWidth(grossura);
        c.drawArc(caixa, 135, varre, false, arco);

        // Luzinhas a cada 10%, por dentro do arco; acendem até o valor escolhido.
        float rl = raio - grossura * 1.45f;
        for (int v = MIN; v <= MAX; v += 10) {
            double a = Math.toRadians(angulo(v));
            boolean acesa = ligado && v <= valor;
            float lx = cx + (float) Math.cos(a) * rl, ly = cy + (float) Math.sin(a) * rl;
            float rp = v % 50 == 0 ? lado * 0.0105f : lado * 0.0065f;
            luz.setColor(acesa ? cor(v) : 0xFF3A3A3A);
            if (acesa) {
                luz.setMaskFilter(new BlurMaskFilter(rp * 1.6f, BlurMaskFilter.Blur.NORMAL));
                luz.setAlpha(150);
                c.drawCircle(lx, ly, rp * 1.9f, luz);
                luz.setAlpha(255);
            }
            luz.setMaskFilter(null);
            c.drawCircle(lx, ly, rp, luz);
        }

        // Números a cada 50%, por fora do arco.
        rotulo.setTextSize(lado * 0.042f);
        for (int v = MIN; v <= MAX; v += 50) {
            double a = Math.toRadians(angulo(v));
            float rr = raio + grossura * 1.35f;
            rotulo.setColor(ligado && v <= valor ? 0xFFE0E0E0 : 0xFF7A7A7A);
            c.drawText(String.valueOf(v), cx + (float) Math.cos(a) * rr,
                    cy + (float) Math.sin(a) * rr + rotulo.getTextSize() * 0.35f, rotulo);
        }

        // O botão: sombra, borda serrilhada de metal e a face lisa por cima.
        float rb = raio * 0.66f;
        sombra.setMaskFilter(new BlurMaskFilter(rb * 0.14f, BlurMaskFilter.Blur.NORMAL));
        c.drawCircle(cx, cy + rb * 0.08f, rb * 1.02f, sombra);
        botao.setShader(new RadialGradient(cx - rb * 0.3f, cy - rb * 0.5f, rb * 1.7f, 0xFF5A5A5A, 0xFF121212, Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, rb, botao);
        serrilha.setStrokeWidth(lado * 0.004f);
        for (int i = 0; i < 72; i++) {
            double a = Math.toRadians(i * 5);
            serrilha.setColor(i % 2 == 0 ? 0xFF6A6A6A : 0xFF1A1A1A);
            c.drawLine(cx + (float) Math.cos(a) * rb * 0.9f, cy + (float) Math.sin(a) * rb * 0.9f,
                    cx + (float) Math.cos(a) * rb * 0.99f, cy + (float) Math.sin(a) * rb * 0.99f, serrilha);
        }
        float rf = rb * 0.86f;
        face.setShader(new RadialGradient(cx, cy - rf * 0.6f, rf * 1.5f, 0xFF333333, 0xFF0F0F0F, Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, rf, face);
        reflexo.setStrokeWidth(lado * 0.004f);
        reflexo.setColor(0x33FFFFFF);
        caixa.set(cx - rf, cy - rf, cx + rf, cy + rf);
        c.drawArc(caixa, 200, 140, false, reflexo);

        // Ponteiro aceso na cor do volume.
        double a = Math.toRadians(angulo(valor));
        int corPonteiro = ligado ? cor(valor) : 0xFF8A8A8A;
        float x1 = cx + (float) Math.cos(a) * rf * 0.62f, y1 = cy + (float) Math.sin(a) * rf * 0.62f;
        float x2 = cx + (float) Math.cos(a) * rf * 0.9f, y2 = cy + (float) Math.sin(a) * rf * 0.9f;
        ponteiro.setColor(corPonteiro);
        if (ligado) {
            ponteiro.setStrokeWidth(lado * 0.03f);
            ponteiro.setMaskFilter(new BlurMaskFilter(lado * 0.014f, BlurMaskFilter.Blur.NORMAL));
            c.drawLine(x1, y1, x2, y2, ponteiro);
        }
        ponteiro.setMaskFilter(null);
        ponteiro.setStrokeWidth(lado * 0.016f);
        c.drawLine(x1, y1, x2, y2, ponteiro);

        numero.setColor(ligado ? 0xFFFFFFFF : 0xFF8A8A8A);
        numero.setTextSize(rf * 0.46f);
        c.drawText(valor + "%", cx, cy + rf * 0.12f, numero);
        legenda.setColor(ligado ? cor(valor) : 0xFF777777);
        legenda.setTextSize(rf * 0.17f);
        c.drawText(ligado ? decibeis(valor) : "DESLIGADO", cx, cy + rf * 0.42f, legenda);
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
