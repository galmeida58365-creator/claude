package br.aumentarvolume.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.media.audiofx.AudioEffect;
import android.media.audiofx.LoudnessEnhancer;
import android.media.audiofx.Visualizer;
import android.os.Build;
import android.os.IBinder;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Mantém o reforço ligado, inclusive com a tela apagada, com uma notificação que tem o botão Desligar.
 * Dois modos:
 * - geral: um efeito na mistura de todos os apps (sessão de áudio 0). Alguns celulares, como os Xiaomi, ignoram.
 * - app: um efeito em cada música que um app avisa que começou a tocar (Spotify e outros players avisam).
 */
public class BoostService extends Service {
    static final String PARAR = "br.aumentarvolume.app.PARAR";
    static final String CANAL = "reforco";
    static final int NOTIF = 1;

    interface Ouvinte { void estadoMudou(); }

    static Ouvinte ouvinte;
    static BoostService ativo;
    static String erro;
    /** Frase que a tela mostra dizendo o que está sendo aumentado. */
    static String info = "";

    private LoudnessEnhancer geralLe;
    private Motor28 geralDp;
    /**
     * Visualizador ligado na saída geral, como o EZ Booster faz. Ele não mostra nada: só de existir,
     * faz o Android passar a música pelo caminho onde o reforço age. Precisa da permissão de microfone
     * (é o nome que o Android dá para "ouvir o som que está tocando"); nada é gravado.
     */
    private Visualizer visual;
    /** Sessões de áudio que os apps abriram (sessão -> nome do app) e o efeito em cada uma. */
    private final LinkedHashMap<Integer, String> sessoes = new LinkedHashMap<Integer, String>();
    private final HashMap<Integer, LoudnessEnhancer> porSessao = new HashMap<Integer, LoudnessEnhancer>();
    private int pctAtual = 100;
    private int midiaTocando;
    private Musica26 musica;
    private final android.os.Handler espera = new android.os.Handler(android.os.Looper.getMainLooper());

    /** Uma música começou ou mudou: religa o reforço para ele ir para a saída de som que ela está usando. */
    private final Runnable religar = new Runnable() {
        @Override
        public void run() {
            if (ativo != BoostService.this) return;
            if (modoApp(BoostService.this)) {
                aplicarSessoes();
            } else {
                soltarGeral();
                aplicarGeral(pctAtual);
            }
            avisar();
        }
    };

    private final BroadcastReceiver sessaoRx = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            int s = i.getIntExtra(AudioEffect.EXTRA_AUDIO_SESSION, -1);
            if (s <= 0) return;
            if (AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION.equals(i.getAction())) {
                abrirSessao(s, nomeDoApp(i.getStringExtra(AudioEffect.EXTRA_PACKAGE_NAME)));
            } else {
                fecharSessao(s);
            }
        }
    };

    /**
     * Ganho do LoudnessEnhancer em milibéis: de 0 (100%) a +67,5 dB (300%), subindo por igual.
     * Precisa ser forte assim porque o limitador dele "come" quase todo o reforço pequeno
     * quando a música já vem gravada alta; o som de teste, baixinho, enganava.
     */
    static final double GANHO_POR_PONTO = 33.75;

    /** Reforço do DynamicsProcessing (Android 9+): de 0 (100%) a +15 dB (300%). */
    static float reforcoDb(int pct) {
        return (pct - 100) * 0.075f;
    }

    /** O que a tela mostra embaixo da porcentagem. */
    static float dbMostrado(int pct) {
        return Build.VERSION.SDK_INT >= 28 ? reforcoDb(pct) : milibeis(pct) / 100f;
    }

    static int milibeis(int pct) {
        return (int) Math.round((pct - 100) * GANHO_POR_PONTO);
    }

    static int pctSalvo(Context c) {
        return c.getSharedPreferences("cfg", 0).getInt("pct", 150);
    }

    static boolean modoApp(Context c) {
        return "app".equals(c.getSharedPreferences("cfg", 0).getString("modo", "geral"));
    }

    @Override
    public void onCreate() {
        super.onCreate();
        // Fone ligado ou desligado: religa o reforço na nova saída de som.
        if (Build.VERSION.SDK_INT >= 23) {
            try {
                ((android.media.AudioManager) getSystemService(AUDIO_SERVICE)).registerAudioDeviceCallback(
                        new android.media.AudioDeviceCallback() {
                            @Override
                            public void onAudioDevicesAdded(android.media.AudioDeviceInfo[] d) {
                                espera.removeCallbacks(religar);
                                espera.postDelayed(religar, 700);
                            }

                            @Override
                            public void onAudioDevicesRemoved(android.media.AudioDeviceInfo[] d) {
                                espera.removeCallbacks(religar);
                                espera.postDelayed(religar, 700);
                            }
                        }, espera);
            } catch (Throwable ignorado) {
            }
        }
        if (Build.VERSION.SDK_INT >= 26) {
            try {
                musica = new Musica26((android.media.AudioManager) getSystemService(AUDIO_SERVICE), new Musica26.Aviso() {
                    @Override
                    public void tocadoresMudaram(int midia) {
                        midiaTocando = midia;
                        espera.removeCallbacks(religar);
                        if (midia > 0) espera.postDelayed(religar, 700);
                    }
                });
                midiaTocando = musica.midiaAgora();
            } catch (Throwable ignorado) {
                musica = null;
            }
        }
        IntentFilter f = new IntentFilter();
        f.addAction(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION);
        f.addAction(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(sessaoRx, f, 2 /* RECEIVER_EXPORTED */);
        else registerReceiver(sessaoRx, f);
    }

    static boolean ligado() {
        return ativo != null;
    }

    @Override
    public IBinder onBind(Intent i) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int id) {
        if (intent != null && PARAR.equals(intent.getAction())) {
            desligar();
            return START_NOT_STICKY;
        }
        int pct = pctSalvo(this);
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(NOTIF, notificacao(pct), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
            } else {
                startForeground(NOTIF, notificacao(pct));
            }
        } catch (Throwable t) {
            erro = "Não consegui manter o reforço ligado (" + t.getClass().getSimpleName() + ").";
            desligar();
            return START_NOT_STICKY;
        }
        if (!aplicar(pct)) {
            desligar();
            return START_NOT_STICKY;
        }
        ativo = this;
        salvarLigado(true);
        avisar();
        return START_STICKY;
    }

    /** Chamado pela tela enquanto o botão gira. */
    void mudar(int pct) {
        if (aplicar(pct)) {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            nm.notify(NOTIF, notificacao(pct));
            avisar();
        } else {
            desligar();
        }
    }

    private boolean aplicar(int pct) {
        pctAtual = pct;
        if (modoApp(this)) {
            soltarGeral();
            soltarVisualizador();
            aplicarSessoes();
            return true;
        }
        soltarSessoes();
        if (aplicarGeral(pct)) return true;
        // O celular recusou o modo geral: passa para o modo Por app em vez de desligar.
        getSharedPreferences("cfg", 0).edit().putString("modo", "app").commit();
        erro = "Seu celular não aceita o modo Todos os apps. Mudei para o modo Por app.";
        aplicarSessoes();
        return true;
    }

    static final String SEM_CONTROLE = "Outro app de som está no controle (por exemplo, outro app de aumentar volume ou "
            + "o Dolby/Mi Sound). Desligue o outro app e toque em Desligar e Ligar reforço de novo.";

    static boolean temMicrofone(Context c) {
        return Build.VERSION.SDK_INT < 23 || c.checkSelfPermission("android.permission.RECORD_AUDIO") == 0;
    }

    private void ligarVisualizador() {
        if (visual != null || !temMicrofone(this)) return;
        try {
            Visualizer v = new Visualizer(0);
            v.setEnabled(false);
            v.setCaptureSize(Visualizer.getCaptureSizeRange()[1]);
            v.setDataCaptureListener(new Visualizer.OnDataCaptureListener() {
                @Override
                public void onWaveFormDataCapture(Visualizer vis, byte[] dados, int taxa) {
                }

                @Override
                public void onFftDataCapture(Visualizer vis, byte[] dados, int taxa) {
                }
            }, Visualizer.getMaxCaptureRate() / 2, false, true);
            if (Build.VERSION.SDK_INT >= 19) v.setScalingMode(Visualizer.SCALING_MODE_NORMALIZED);
            v.setEnabled(true);
            visual = v;
        } catch (Throwable t) {
            visual = null;
        }
    }

    private void soltarVisualizador() {
        if (visual == null) return;
        try {
            visual.setEnabled(false);
            visual.release();
        } catch (Throwable ignorado) {
        }
        visual = null;
    }

    private boolean aplicarGeral(int pct) {
        // Primeiro o visualizador, depois o reforço na mistura de todos os apps (sessão 0).
        // Tudo é recriado quando a música muda ou o fone é ligado/desligado.
        ligarVisualizador();
        // Android 9+: DynamicsProcessing com compressor e limitador (o jeito que funciona no Xiaomi).
        if (Build.VERSION.SDK_INT >= 28) {
            soltar(geralLe);
            geralLe = null;
            try {
                if (geralDp == null) geralDp = new Motor28(reforcoDb(pct));
                else geralDp.ganho(reforcoDb(pct));
                info = geralDp.temControle() ? textoGeral() : SEM_CONTROLE;
                if (!temMicrofone(this)) info += " Falta permitir o microfone: sem ele o reforço pode não chegar na música.";
                return true;
            } catch (Throwable t) {
                if (geralDp != null) geralDp.soltar();
                geralDp = null;
            }
        }
        try {
            if (geralLe == null) geralLe = new LoudnessEnhancer(0);
            geralLe.setTargetGain(milibeis(pct));
            geralLe.setEnabled(true);
            info = geralLe.hasControl() ? textoGeral() : SEM_CONTROLE;
            if (!temMicrofone(this)) info += " Falta permitir o microfone: sem ele o reforço pode não chegar na música.";
            return true;
        } catch (Throwable t) {
            soltarGeral();
            return false;
        }
    }

    private void aplicarSessoes() {
        Iterator<Map.Entry<Integer, String>> it = sessoes.entrySet().iterator();
        while (it.hasNext()) {
            int s = it.next().getKey();
            try {
                LoudnessEnhancer le = porSessao.get(s);
                if (le == null) {
                    le = new LoudnessEnhancer(s);
                    porSessao.put(s, le);
                }
                le.setTargetGain(milibeis(pctAtual));
                le.setEnabled(true);
            } catch (Throwable t) {
                soltar(porSessao.remove(s));
                it.remove();
            }
        }
        if (sessoes.isEmpty()) {
            info = midiaTocando > 0
                    ? "Tem música tocando, mas o app dela não avisou (o YouTube Music não avisa). Use o modo Todos os apps."
                    : "Esperando música: abra o Spotify (ou outro player) e dê pause e play.";
        } else {
            List<String> nomes = new ArrayList<String>();
            for (String n : sessoes.values()) if (!nomes.contains(n)) nomes.add(n);
            info = "Aumentando: " + android.text.TextUtils.join(", ", nomes);
        }
    }

    boolean temSessao(int s) {
        return sessoes.containsKey(s);
    }

    void abrirSessao(int s, String nome) {
        sessoes.put(s, nome);
        if (modoApp(this)) {
            aplicarSessoes();
            avisar();
        }
    }

    void fecharSessao(int s) {
        sessoes.remove(s);
        soltar(porSessao.remove(s));
        if (modoApp(this)) {
            aplicarSessoes();
            avisar();
        }
    }

    private String textoGeral() {
        return midiaTocando > 0
                ? "Todos os apps: ligado na música que está tocando agora."
                : "Todos os apps: ligado. Quando a música começar, ele se conecta a ela sozinho.";
    }

    private String nomeDoApp(String pacote) {
        if (pacote == null) return "um app";
        try {
            PackageManager pm = getPackageManager();
            return pm.getApplicationLabel(pm.getApplicationInfo(pacote, 0)).toString();
        } catch (Throwable t) {
            return pacote;
        }
    }

    private static void soltar(AudioEffect e) {
        if (e == null) return;
        try {
            e.setEnabled(false);
            e.release();
        } catch (Throwable ignorado) {
        }
    }

    private void soltarGeral() {
        if (geralDp != null) geralDp.soltar();
        geralDp = null;
        soltar(geralLe);
        geralLe = null;
    }

    private void soltarSessoes() {
        for (LoudnessEnhancer le : porSessao.values()) soltar(le);
        porSessao.clear();
    }

    private void soltar() {
        soltarVisualizador();
        soltarGeral();
        soltarSessoes();
    }

    void desligar() {
        soltar();
        salvarLigado(false);
        ativo = null;
        if (Build.VERSION.SDK_INT >= 24) stopForeground(STOP_FOREGROUND_REMOVE);
        else stopForeground(true);
        stopSelf();
        avisar();
    }

    @Override
    public void onDestroy() {
        espera.removeCallbacks(religar);
        if (musica != null) musica.parar();
        soltar();
        try {
            unregisterReceiver(sessaoRx);
        } catch (IllegalArgumentException ignorado) {
        }
        if (ativo == this) ativo = null;
        avisar();
        super.onDestroy();
    }

    private void salvarLigado(boolean sim) {
        getSharedPreferences("cfg", 0).edit().putBoolean("ligado", sim).apply();
    }

    private static void avisar() {
        if (ouvinte != null) ouvinte.estadoMudou();
    }

    private Notification notificacao(int pct) {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel canal = new NotificationChannel(CANAL, "Reforço de volume", NotificationManager.IMPORTANCE_LOW);
            canal.setShowBadge(false);
            nm.createNotificationChannel(canal);
            b = new Notification.Builder(this, CANAL);
        } else {
            b = new Notification.Builder(this);
        }
        int fl = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
        PendingIntent abrir = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), fl);
        PendingIntent parar = PendingIntent.getService(this, 1, new Intent(this, BoostService.class).setAction(PARAR), fl);
        return b.setSmallIcon(R.drawable.ic_notif)
                .setContentTitle("Volume em " + pct + "%")
                .setContentText("Toque para ajustar")
                .setColor(0xFFE23A2C)
                .setContentIntent(abrir)
                .setOngoing(true)
                .setShowWhen(false)
                .addAction(new Notification.Action.Builder(0, "Desligar", parar).build())
                .build();
    }
}
