package br.aumentarvolume.app;

import android.annotation.TargetApi;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.AudioPlaybackConfiguration;
import android.os.Handler;
import android.os.Looper;

import java.util.List;

/**
 * Avisa quando algum app começa ou para de tocar áudio (Android 8+). O Android não diz qual app é,
 * mas diz que mudou, e isso basta para religar o reforço na saída de som que a música está usando.
 */
@TargetApi(26)
class Musica26 extends AudioManager.AudioPlaybackCallback {
    interface Aviso { void tocadoresMudaram(int midia); }

    private final AudioManager am;
    private final Aviso aviso;

    Musica26(AudioManager am, Aviso aviso) {
        this.am = am;
        this.aviso = aviso;
        am.registerAudioPlaybackCallback(this, new Handler(Looper.getMainLooper()));
    }

    static int contarMidia(List<AudioPlaybackConfiguration> lista) {
        int n = 0;
        for (AudioPlaybackConfiguration c : lista) {
            int u = c.getAudioAttributes().getUsage();
            if (u == AudioAttributes.USAGE_MEDIA || u == AudioAttributes.USAGE_GAME || u == AudioAttributes.USAGE_UNKNOWN) n++;
        }
        return n;
    }

    int midiaAgora() {
        return contarMidia(am.getActivePlaybackConfigurations());
    }

    @Override
    public void onPlaybackConfigChanged(List<AudioPlaybackConfiguration> lista) {
        aviso.tocadoresMudaram(contarMidia(lista));
    }

    void parar() {
        am.unregisterAudioPlaybackCallback(this);
    }
}
