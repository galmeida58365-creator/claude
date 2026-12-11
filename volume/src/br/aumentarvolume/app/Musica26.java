package br.aumentarvolume.app;

import android.annotation.TargetApi;
import android.media.AudioAttributes;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.media.AudioPlaybackConfiguration;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import java.util.List;

/**
 * Avisa quando algum som começa ou para de tocar (Android 8+). O Android não diz qual app é,
 * só quantos players estão tocando; o EZ Booster usa exatamente isso no Android 14.
 */
@TargetApi(26)
class Musica26 extends AudioManager.AudioPlaybackCallback {
    interface Aviso { void tocadoresMudaram(int ativos); }

    private final AudioManager am;
    private final Aviso aviso;

    Musica26(AudioManager am, Aviso aviso) {
        this.am = am;
        this.aviso = aviso;
        am.registerAudioPlaybackCallback(this, new Handler(Looper.getMainLooper()));
    }

    int ativosAgora() {
        return am.getActivePlaybackConfigurations().size();
    }

    @Override
    public void onPlaybackConfigChanged(List<AudioPlaybackConfiguration> lista) {
        aviso.tocadoresMudaram(lista == null ? 0 : lista.size());
    }

    void parar() {
        am.unregisterAudioPlaybackCallback(this);
    }

    /** Para o diagnóstico: o tipo de cada som tocando agora e para onde ele vai. */
    static String resumo(AudioManager am) {
        List<AudioPlaybackConfiguration> l = am.getActivePlaybackConfigurations();
        if (l.isEmpty()) return "nada";
        StringBuilder sb = new StringBuilder();
        sb.append(l.size()).append(" -> ");
        for (int i = 0; i < l.size(); i++) {
            AudioAttributes a = l.get(i).getAudioAttributes();
            if (i > 0) sb.append("; ");
            sb.append(Diagnostico.uso(a.getUsage())).append(" (conteúdo ").append(a.getContentType())
                    .append(", flags 0x").append(Integer.toHexString(a.getFlags())).append(')');
            if (Build.VERSION.SDK_INT >= 31) {
                try {
                    AudioDeviceInfo d = l.get(i).getAudioDeviceInfo();
                    if (d != null) sb.append(" em ").append(Diagnostico.aparelho(d));
                } catch (Throwable ignorado) {
                }
            }
        }
        return sb.toString();
    }
}
