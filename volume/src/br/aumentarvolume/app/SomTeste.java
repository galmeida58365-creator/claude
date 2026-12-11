package br.aumentarvolume.app;

import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

/** Um arpejo curto em loop, num volume médio, para ouvir na hora se o reforço está mudando o som. */
class SomTeste {
    private AudioTrack faixa;

    boolean tocando() {
        return faixa != null;
    }

    /** Devolve a sessão de áudio do som de teste. */
    int tocar() {
        parar();
        int taxa = 44100;
        double[] notas = {440.0, 554.37, 659.25, 880.0, 659.25, 554.37};
        int porNota = taxa / 4;
        short[] pcm = new short[porNota * notas.length];
        for (int n = 0; n < notas.length; n++) {
            for (int i = 0; i < porNota; i++) {
                double t = i / (double) taxa;
                double env = Math.min(1, i / 400.0) * Math.exp(-3.0 * i / porNota);
                double s = Math.sin(2 * Math.PI * notas[n] * t) + 0.3 * Math.sin(4 * Math.PI * notas[n] * t);
                pcm[n * porNota + i] = (short) (s / 1.3 * env * 0.28 * 32767);
            }
        }
        @SuppressWarnings("deprecation")
        AudioTrack f = new AudioTrack(AudioManager.STREAM_MUSIC, taxa, AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT, pcm.length * 2, AudioTrack.MODE_STATIC);
        f.write(pcm, 0, pcm.length);
        f.setLoopPoints(0, pcm.length, -1);
        f.play();
        faixa = f;
        return f.getAudioSessionId();
    }

    void parar() {
        if (faixa == null) return;
        try {
            faixa.stop();
        } catch (Throwable ignorado) {
        }
        faixa.release();
        faixa = null;
    }
}
