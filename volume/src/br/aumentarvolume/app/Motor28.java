package br.aumentarvolume.app;

import android.annotation.TargetApi;
import android.media.audiofx.DynamicsProcessing;

/**
 * Reforço na mistura de todos os apps com o DynamicsProcessing (Android 9+), em prioridade máxima:
 * ganho na entrada, compressor de 10 faixas (deixa o som mais denso e alto), equalizadores neutros
 * antes e depois e um limitador por canal no fim, com um pouco de ganho depois dele.
 * Fica numa classe separada para o Android 7 e 8 nunca carregarem essa parte.
 */
@TargetApi(28)
class Motor28 {
    private static final float[] CORTES = {31, 62, 125, 250, 500, 1000, 2000, 4000, 8000, 16000};
    private static final int FAIXAS = CORTES.length;

    private final DynamicsProcessing dp;

    Motor28(float db) {
        DynamicsProcessing.Config.Builder cfg = new DynamicsProcessing.Config.Builder(
                DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION, 2,
                true, FAIXAS, true, FAIXAS, true, FAIXAS, true);

        // Equalizadores antes e depois, todos em 0 dB: ficam no caminho, mas não mudam o timbre.
        cfg.setPreEqAllChannelsTo(eqNeutro());
        cfg.setPostEqAllChannelsTo(eqNeutro());

        // Compressor por faixa: graves mais lentos, agudos mais rápidos.
        DynamicsProcessing.Mbc mbc = new DynamicsProcessing.Mbc(true, true, FAIXAS);
        for (int i = 0; i < FAIXAS; i++) {
            DynamicsProcessing.MbcBand b = mbc.getBand(i);
            b.setEnabled(true);
            b.setCutoffFrequency(CORTES[i]);
            float ataque = i < 2 ? 50f : i < 4 ? 20f : 5f;
            float soltura = i < 2 ? 400f : i < 4 ? 200f : 80f;
            b.setAttackTime(ataque);
            b.setReleaseTime(soltura);
            b.setRatio(5.5f);
            b.setThreshold(-12f);
            b.setKneeWidth(4f);
            b.setPreGain(0f);
            b.setPostGain(0f);
        }
        cfg.setMbcAllChannelsTo(mbc);

        // Um limitador para cada canal (esquerdo e direito), sem estourar acima de 0 dB.
        cfg.setLimiterByChannelIndex(0, limitador(0, db));
        cfg.setLimiterByChannelIndex(1, limitador(1, db));

        dp = new DynamicsProcessing(Integer.MAX_VALUE, 0, cfg.build());
        dp.setEnabled(true);
        ganho(db);
    }

    private static DynamicsProcessing.Eq eqNeutro() {
        DynamicsProcessing.Eq eq = new DynamicsProcessing.Eq(true, true, FAIXAS);
        for (int i = 0; i < FAIXAS; i++) {
            DynamicsProcessing.EqBand b = eq.getBand(i);
            b.setEnabled(true);
            b.setCutoffFrequency(CORTES[i]);
            b.setGain(0f);
        }
        return eq;
    }

    private static DynamicsProcessing.Limiter limitador(int grupo, float db) {
        return new DynamicsProcessing.Limiter(true, true, grupo, 1f, 120f, 20f, 0f, posGanho(db));
    }

    /** Ganho depois do limitador: 30% do reforço, no máximo 6 dB. */
    private static float posGanho(float db) {
        return Math.min(0.3f * db, 6f);
    }

    void ganho(float db) {
        dp.setInputGainAllChannelsTo(db);
        for (int c = 0; c < 2; c++) {
            DynamicsProcessing.Limiter l = dp.getLimiterByChannelIndex(c);
            l.setPostGain(posGanho(db));
            dp.setLimiterByChannelIndex(c, l);
        }
        if (!dp.getEnabled()) dp.setEnabled(true);
    }

    boolean temControle() {
        return dp.hasControl();
    }

    void soltar() {
        try {
            dp.setEnabled(false);
            dp.release();
        } catch (Throwable ignorado) {
        }
    }
}
