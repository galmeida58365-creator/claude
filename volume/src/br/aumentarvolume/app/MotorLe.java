package br.aumentarvolume.app;

import android.media.audiofx.AudioEffect;
import android.media.audiofx.LoudnessEnhancer;

/** Reforço com o LoudnessEnhancer: no Android 7 e 8, ou quando o celular recusa o DynamicsProcessing. */
final class MotorLe extends Motor {
    private final LoudnessEnhancer le;

    MotorLe(int sessao) {
        super(sessao);
        le = new LoudnessEnhancer(sessao);
    }

    @Override
    String nome() {
        return "LoudnessEnhancer";
    }

    @Override
    AudioEffect efeito() {
        return le;
    }

    @Override
    void ganho(int pct) {
        le.setTargetGain(BoostService.milibeis(pct));
    }
}
