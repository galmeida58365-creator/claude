package br.aumentarvolume.app;

import android.app.NotificationManager;
import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.media.AudioAttributes;
import android.media.AudioDeviceInfo;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.Spatializer;
import android.media.audiofx.AudioEffect;
import android.media.audiofx.Visualizer;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Monta um texto com tudo que ajuda a descobrir por que o reforço não chega na música:
 * celular, Android, onde o reforço está, o que está tocando, os efeitos de som que o celular tem,
 * uma medição do som na mistura geral e na música do app, e o registro do que aconteceu.
 */
final class Diagnostico {
    interface Pronto { void pronto(String texto); }

    private static final Locale BR = new Locale("pt", "BR");

    private Diagnostico() {
    }

    static boolean temMicrofone(Context c) {
        return Build.VERSION.SDK_INT < 23 || c.checkSelfPermission("android.permission.RECORD_AUDIO") == 0;
    }

    /** Mede o som por 2 segundos (precisa da permissão de microfone) e depois entrega o texto. */
    static void montar(final Context c, final Pronto pronto) {
        final List<Integer> ids = new ArrayList<Integer>();
        ids.add(0);
        BoostService s = BoostService.ativo;
        if (s != null) {
            for (int id : s.sessoesParaMedir()) if (!ids.contains(id)) ids.add(id);
        }
        final List<Visualizer> medidores = new ArrayList<Visualizer>();
        final List<String> falhas = new ArrayList<String>();
        boolean pode = temMicrofone(c);
        for (int id : ids) {
            Visualizer v = null;
            String falha = null;
            if (pode) {
                try {
                    v = new Visualizer(id);
                    v.setMeasurementMode(Visualizer.MEASUREMENT_MODE_PEAK_RMS);
                    v.setEnabled(true);
                } catch (Throwable t) {
                    if (v != null) v.release();
                    v = null;
                    falha = "não deu para medir: " + t;
                }
            } else {
                falha = "sem permissão de microfone, não medi";
            }
            medidores.add(v);
            falhas.add(falha);
        }
        new Handler(Looper.getMainLooper()).postDelayed(new Runnable() {
            @Override
            public void run() {
                StringBuilder med = new StringBuilder();
                for (int i = 0; i < ids.size(); i++) {
                    int id = ids.get(i);
                    med.append("  sessão ").append(id).append(id == 0 ? " (mistura geral)" : "").append(": ");
                    Visualizer v = medidores.get(i);
                    if (v == null) {
                        med.append(falhas.get(i));
                    } else {
                        try {
                            Visualizer.MeasurementPeakRms m = new Visualizer.MeasurementPeakRms();
                            int r = v.getMeasurementPeakRms(m);
                            if (r != Visualizer.SUCCESS) med.append("erro ").append(r);
                            else if (m.mPeak <= -9000) med.append("silêncio");
                            else med.append("pico ").append(db(m.mPeak)).append(", média ").append(db(m.mRms));
                        } catch (Throwable t) {
                            med.append(t);
                        }
                        try {
                            v.setEnabled(false);
                        } catch (Throwable ignorado) {
                        }
                        v.release();
                    }
                    med.append('\n');
                }
                String texto;
                try {
                    texto = relatorio(c, med.toString());
                } catch (Throwable t) {
                    texto = "Erro montando o diagnóstico: " + t + "\n" + med + "Registro:\n" + Registro.texto();
                }
                pronto.pronto(texto);
            }
        }, 2000);
    }

    private static String relatorio(Context c, String medicao) {
        StringBuilder sb = new StringBuilder();
        sb.append("=== Diagnóstico do Aumentar Volume ===\n");
        linha(sb, "App", versao(c, c.getPackageName()));
        String mercado = prop("ro.product.marketname");
        linha(sb, "Celular", Build.MANUFACTURER + " " + Build.MODEL + " (" + Build.DEVICE + ")"
                + (mercado.length() > 0 ? ", " + mercado : ""));
        String hyper = prop("ro.mi.os.version.name"), miui = prop("ro.miui.ui.version.name");
        linha(sb, "Android", Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + "), " + Build.VERSION.INCREMENTAL
                + (hyper.length() > 0 ? ", HyperOS " + hyper : "") + (miui.length() > 0 ? ", MIUI " + miui : ""));
        BoostService s = BoostService.ativo;
        sb.append(s != null ? s.estadoParaDiagnostico() : "Reforço: desligado\n");

        AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        try {
            linha(sb, "Tocando agora", Build.VERSION.SDK_INT >= 26 ? Musica26.resumo(am) : "(Android antigo, não sei)");
            linha(sb, "Música ativa", BoostService.simNao(am.isMusicActive()));
            linha(sb, "Volume de mídia", am.getStreamVolume(AudioManager.STREAM_MUSIC) + "/"
                    + am.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
            linha(sb, "Saídas conectadas", saidas(am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)));
            if (Build.VERSION.SDK_INT >= 33) {
                List<AudioDeviceInfo> d = am.getAudioDevicesForAttributes(atributosMusica());
                linha(sb, "Saída da música", saidas(d.toArray(new AudioDeviceInfo[0])));
            }
            linha(sb, "Saída do mixer", am.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE) + " Hz, buffer "
                    + am.getProperty(AudioManager.PROPERTY_OUTPUT_FRAMES_PER_BUFFER));
        } catch (Throwable t) {
            linha(sb, "Áudio", "erro " + t);
        }
        if (Build.VERSION.SDK_INT >= 32) {
            try {
                Spatializer sp = am.getSpatializer();
                linha(sb, "Áudio espacial", "disponível " + BoostService.simNao(sp.isAvailable()) + ", ligado "
                        + BoostService.simNao(sp.isEnabled()) + ", nível " + sp.getImmersiveAudioLevel()
                        + ", espacializa música estéreo " + BoostService.simNao(sp.canBeSpatialized(atributosMusica(),
                        formato(AudioFormat.ENCODING_PCM_16BIT, 48000))));
            } catch (Throwable t) {
                linha(sb, "Áudio espacial", "erro " + t);
            }
        }
        if (Build.VERSION.SDK_INT >= 29) {
            StringBuilder o = new StringBuilder();
            o.append("AAC ").append(offload(AudioFormat.ENCODING_AAC_LC, 44100));
            o.append(", MP3 ").append(offload(AudioFormat.ENCODING_MP3, 44100));
            if (Build.VERSION.SDK_INT >= 30) o.append(", Opus ").append(offload(AudioFormat.ENCODING_OPUS, 48000));
            if (Build.VERSION.SDK_INT >= 33) {
                try {
                    o.append(", direto PCM 48k 0x").append(Integer.toHexString(AudioManager.getDirectPlaybackSupport(
                            formato(AudioFormat.ENCODING_PCM_16BIT, 48000), atributosMusica())));
                } catch (Throwable t) {
                    o.append(", direto: erro");
                }
            }
            linha(sb, "Offload (chip de som)", o.toString());
        }
        StringBuilder p = new StringBuilder();
        p.append("microfone ").append(BoostService.simNao(temMicrofone(c)));
        try {
            p.append(", notificações ").append(BoostService.simNao(
                    ((NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE)).areNotificationsEnabled()));
            p.append(", bateria sem restrição ").append(BoostService.simNao(
                    ((PowerManager) c.getSystemService(Context.POWER_SERVICE)).isIgnoringBatteryOptimizations(c.getPackageName())));
        } catch (Throwable ignorado) {
        }
        linha(sb, "Permissões", p.toString());
        linha(sb, "Outros apps", "YouTube Music " + versao(c, "com.google.android.apps.youtube.music")
                + "; EZ Booster " + versao(c, "volumebooster.soundspeaker.louder")
                + "; Volume Booster " + versao(c, "com.volumebooster.soundbooster.loudspeaker")
                + "; GOODEV " + versao(c, "com.goodev.volume.booster"));
        sb.append("Medição do som agora (depois do reforço):\n").append(medicao);
        sb.append(efeitos());
        sb.append("Registro:\n").append(Registro.texto());
        return sb.toString();
    }

    private static void linha(StringBuilder sb, String nome, String valor) {
        sb.append(nome).append(": ").append(valor).append('\n');
    }

    private static String db(int milibeis) {
        return String.format(BR, "%.1f dB", milibeis / 100f);
    }

    private static AudioAttributes atributosMusica() {
        return new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build();
    }

    private static AudioFormat formato(int codificacao, int taxa) {
        return new AudioFormat.Builder().setEncoding(codificacao).setSampleRate(taxa)
                .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build();
    }

    private static String offload(int codificacao, int taxa) {
        try {
            return BoostService.simNao(AudioManager.isOffloadedPlaybackSupported(formato(codificacao, taxa), atributosMusica()));
        } catch (Throwable t) {
            return "?";
        }
    }

    /** Os efeitos de som que o celular oferece aos apps (nome, quem fez e o tipo). */
    private static String efeitos() {
        StringBuilder sb = new StringBuilder();
        try {
            AudioEffect.Descriptor[] lista = AudioEffect.queryEffects();
            int n = lista == null ? 0 : lista.length;
            sb.append("Efeitos de som do celular (").append(n).append("):\n");
            for (int i = 0; i < n; i++) {
                AudioEffect.Descriptor d = lista[i];
                sb.append("  ").append(d.name).append(" | ").append(d.implementor).append(" | ")
                        .append(tipoEfeito(String.valueOf(d.type))).append(" | ").append(d.connectMode).append('\n');
            }
        } catch (Throwable t) {
            sb.append("Efeitos de som do celular: erro ").append(t).append('\n');
        }
        return sb.toString();
    }

    private static String tipoEfeito(String uuid) {
        if (uuid.equals("fe3199be-aed0-413f-87bb-11260eb63cf1")) return "LoudnessEnhancer";
        if (uuid.equals("7261676f-6d75-7369-6364-28e2fd3ac39e")) return "DynamicsProcessing";
        if (uuid.equals("0bed4300-ddd6-11db-8f34-0002a5d5c51b")) return "Equalizer";
        if (uuid.equals("0634f220-ddd4-11db-a0fc-0002a5d5c51b")) return "BassBoost";
        if (uuid.equals("37cc2c00-dddd-11db-8577-0002a5d5c51b")) return "Virtualizer";
        if (uuid.equals("e46b26a0-dddd-11db-8afd-0002a5d5c51b")) return "Visualizer";
        return "tipo " + uuid;
    }

    static String uso(int u) {
        switch (u) {
            case 0: return "desconhecido";
            case 1: return "mídia";
            case 2: return "ligação";
            case 4: return "alarme";
            case 5: return "notificação";
            case 6: return "toque";
            case 12: return "navegação";
            case 13: return "som do sistema";
            case 14: return "jogo";
            case 16: return "assistente";
            default: return "uso " + u;
        }
    }

    static String aparelho(AudioDeviceInfo d) {
        String nome;
        switch (d.getType()) {
            case 1: nome = "auricular"; break;
            case 2: nome = "alto-falante"; break;
            case 3: nome = "fone com fio (com microfone)"; break;
            case 4: nome = "fone com fio"; break;
            case 7: nome = "bluetooth de ligação"; break;
            case 8: nome = "bluetooth"; break;
            case 9: nome = "HDMI"; break;
            case 11: nome = "USB"; break;
            case 22: nome = "fone USB"; break;
            case 24: nome = "alto-falante (seguro)"; break;
            case 26: nome = "fone bluetooth LE"; break;
            case 27: nome = "caixa bluetooth LE"; break;
            default: nome = "tipo " + d.getType();
        }
        return nome;
    }

    /** Só as saídas de som (alto-falante, fone...), sem repetir. */
    static String saidas(AudioDeviceInfo[] lista) {
        List<String> nomes = new ArrayList<String>();
        if (lista != null) {
            for (AudioDeviceInfo d : lista) {
                if (!d.isSink()) continue;
                String n = aparelho(d);
                if (!nomes.contains(n)) nomes.add(n);
            }
        }
        StringBuilder sb = new StringBuilder();
        for (String n : nomes) {
            if (sb.length() > 0) sb.append(", ");
            sb.append(n);
        }
        return sb.toString();
    }

    static String nomeDoApp(Context c, String pacote) {
        if (pacote == null) return "um app";
        if (pacote.equals("com.google.android.apps.youtube.music")) return "YouTube Music";
        if (pacote.equals("com.google.android.youtube")) return "YouTube";
        if (pacote.equals("com.spotify.music")) return "Spotify";
        if (pacote.equals("deezer.android.app")) return "Deezer";
        if (pacote.equals("com.amazon.mp3")) return "Amazon Music";
        if (pacote.equals("com.miui.player")) return "Música do Xiaomi";
        if (pacote.equals("volumebooster.soundspeaker.louder")) return "EZ Booster";
        try {
            PackageManager pm = c.getPackageManager();
            return pm.getApplicationLabel(pm.getApplicationInfo(pacote, 0)).toString();
        } catch (Throwable t) {
            return pacote;
        }
    }

    private static String versao(Context c, String pacote) {
        try {
            PackageInfo pi = c.getPackageManager().getPackageInfo(pacote, 0);
            @SuppressWarnings("deprecation")
            int codigo = pi.versionCode;
            return pi.versionName + " (" + codigo + ")";
        } catch (Throwable t) {
            return "não instalado";
        }
    }

    /** Propriedade do sistema (por exemplo, a versão do HyperOS); vazio se não der para ler. */
    private static String prop(String chave) {
        try {
            Object v = Class.forName("android.os.SystemProperties").getMethod("get", String.class).invoke(null, chave);
            return v == null ? "" : v.toString();
        } catch (Throwable t) {
            return "";
        }
    }
}
