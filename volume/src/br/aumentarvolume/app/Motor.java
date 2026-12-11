package br.aumentarvolume.app;

import android.media.audiofx.AudioEffect;
import android.os.Build;

/**
 * O efeito que aumenta o som, preso numa sessão de áudio: 0 é a mistura geral do celular,
 * qualquer outro número é a música de um app (o número que o app avisou ao Android).
 */
abstract class Motor {
    /** Por que o DynamicsProcessing não pôde ser usado, quando caiu no LoudnessEnhancer. */
    static String falhaDp;

    final int sessao;
    private boolean ligado;

    Motor(int sessao) {
        this.sessao = sessao;
    }

    abstract String nome();

    abstract AudioEffect efeito();

    abstract void ganho(int pct);

    /** O que este app mandou: ligado ou em espera. */
    boolean ligado() {
        return ligado;
    }

    void ligar(boolean sim) {
        efeito().setEnabled(sim);
        ligado = sim;
    }

    /** O que o efeito diz de si mesmo (outro app com controle pode ter mudado). */
    boolean ligadoDeVerdade() {
        try {
            return efeito().getEnabled();
        } catch (Throwable t) {
            return false;
        }
    }

    boolean temControle() {
        try {
            return efeito().hasControl();
        } catch (Throwable t) {
            return false;
        }
    }

    void soltar() {
        try {
            efeito().setEnabled(false);
        } catch (Throwable ignorado) {
        }
        try {
            efeito().release();
        } catch (Throwable ignorado) {
        }
    }

    /**
     * Cria o reforço na sessão: DynamicsProcessing no Android 9+, LoudnessEnhancer se ele faltar.
     * Mesma ordem do EZ Booster: cria, liga (ou deixa em espera) e só depois põe o ganho.
     * Se nada funcionar nessa sessão, lança o erro.
     */
    static Motor criar(int sessao, int pct, boolean ligar) {
        falhaDp = null;
        if (Build.VERSION.SDK_INT >= 28) {
            Motor m = null;
            try {
                m = new Motor28(sessao);
                m.ligar(ligar);
                m.ganho(pct);
                return m;
            } catch (Throwable t) {
                if (m != null) m.soltar();
                falhaDp = t.toString();
            }
        }
        Motor m = new MotorLe(sessao);
        try {
            m.ligar(ligar);
            m.ganho(pct);
            return m;
        } catch (RuntimeException e) {
            m.soltar();
            throw e;
        }
    }
}
