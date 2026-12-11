package br.aumentarvolume.app;

import android.annotation.TargetApi;
import android.media.audiofx.AudioEffect;
import android.media.audiofx.DynamicsProcessing;

/**
 * Reforço com o DynamicsProcessing (Android 9+), em prioridade máxima, montado igual ao EZ Booster:
 * ganho na entrada, compressor de 10 faixas (deixa o som mais denso e alto), equalizadores de 10 faixas
 * em espera e um limitador por canal no fim, com um pouco de ganho depois dele.
 * Fica numa classe separada para o Android 7 e 8 nunca carregarem essa parte.
 */
@TargetApi(28)
final class Motor28 extends Motor {
    private static final float[] CORTES = {31, 62, 125, 250, 500, 1000, 2000, 4000, 8000, 16000};
    private static final int FAIXAS = CORTES.length;

    private final DynamicsProcessing dp;

    Motor28(int sessao) {
        super(sessao);
        DynamicsProcessing.Config.Builder cfg = new DynamicsProcessing.Config.Builder(
                DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION, 2,
                true, FAIXAS, true, FAIXAS, true, FAIXAS, true);

        // Equalizadores antes e depois: existem, mas ficam desligados e em 0 dB (o timbre não muda).
        cfg.setPreEqAllChannelsTo(eqEmEspera());
        cfg.setPostEqAllChannelsTo(eqEmEspera());

        // Compressor por faixa: graves mais lentos, agudos mais rápidos.
        DynamicsProcessing.Mbc mbc = new DynamicsProcessing.Mbc(true, true, FAIXAS);
        mbc.setEnabled(true);
        for (int i = 0; i < FAIXAS; i++) {
            DynamicsProcessing.MbcBand b = mbc.getBand(i);
            b.setEnabled(true);
            b.setCutoffFrequency(CORTES[i]);
            b.setAttackTime(i < 2 ? 50f : i < 4 ? 20f : 5f);
            b.setReleaseTime(i < 2 ? 400f : i < 4 ? 200f : 80f);
            b.setRatio(5.5f);
            b.setThreshold(-12f);
            b.setKneeWidth(4f);
            b.setPreGain(0f);
            b.setPostGain(0f);
        }
        cfg.setMbcAllChannelsTo(mbc);

        // Um limitador para cada canal (esquerdo e direito), segurando em 0 dB.
        cfg.setLimiterByChannelIndex(0, new DynamicsProcessing.Limiter(true, true, 0, 1f, 120f, 20f, 0f, 0f));
        cfg.setLimiterByChannelIndex(1, new DynamicsProcessing.Limiter(true, true, 1, 1f, 120f, 20f, 0f, 0f));

        dp = new DynamicsProcessing(Integer.MAX_VALUE, sessao, cfg.build());
    }

    private static DynamicsProcessing.Eq eqEmEspera() {
        DynamicsProcessing.Eq eq = new DynamicsProcessing.Eq(true, true, FAIXAS);
        eq.setEnabled(false);
        for (int i = 0; i < FAIXAS; i++) {
            DynamicsProcessing.EqBand b = eq.getBand(i);
            b.setEnabled(false);
            b.setCutoffFrequency(CORTES[i]);
            b.setGain(0f);
        }
        return eq;
    }

    /** Ganho depois do limitador: 30% do reforço, no máximo 6 dB. */
    private static float posGanho(float db) {
        return Math.min(0.3f * db, 6f);
    }

    @Override
    String nome() {
        return "DynamicsProcessing";
    }

    @Override
    AudioEffect efeito() {
        return dp;
    }

    @Override
    void ganho(int pct) {
        float db = BoostService.reforcoDb(pct);
        dp.setInputGainAllChannelsTo(db);
        for (int c = 0; c < 2; c++) {
            DynamicsProcessing.Limiter l = dp.getLimiterByChannelIndex(c);
            if (Math.abs(l.getPostGain() - posGanho(db)) > 0.001f) {
                l.setPostGain(posGanho(db));
                dp.setLimiterByChannelIndex(c, l);
            }
        }
    }
}
