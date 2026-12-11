package br.aumentarvolume.app;

import android.annotation.TargetApi;
import android.media.audiofx.DynamicsProcessing;

/**
 * Reforço na mistura de todos os apps com o DynamicsProcessing (Android 9+), pedindo prioridade máxima
 * para passar na frente de efeitos de som do próprio fabricante. Tem um limitador no fim para não estourar.
 * Fica numa classe separada para o Android 7 e 8 nunca carregarem essa parte.
 */
@TargetApi(28)
class Geral28 {
    private final DynamicsProcessing dp;

    Geral28(float db) {
        DynamicsProcessing.Config cfg = new DynamicsProcessing.Config.Builder(
                DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION, 2,
                false, 0, false, 0, false, 0, true).build();
        cfg.setLimiterAllChannelsTo(new DynamicsProcessing.Limiter(true, true, 0, 1f, 60f, 10f, -1f, 0f));
        cfg.setInputGainAllChannelsTo(db);
        dp = new DynamicsProcessing(Integer.MAX_VALUE, 0, cfg);
        dp.setInputGainAllChannelsTo(db);
        dp.setEnabled(true);
    }

    void ganho(float db) {
        dp.setInputGainAllChannelsTo(db);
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
