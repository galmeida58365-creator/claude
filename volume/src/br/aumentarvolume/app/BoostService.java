package br.aumentarvolume.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.media.audiofx.LoudnessEnhancer;
import android.os.Build;
import android.os.IBinder;

/**
 * Mantém o reforço ligado no som do celular inteiro (sessão de áudio 0 = mistura de todos os apps),
 * inclusive com a tela apagada. Fica em primeiro plano, com uma notificação que tem o botão Desligar.
 */
public class BoostService extends Service {
    static final String PARAR = "br.aumentarvolume.app.PARAR";
    static final String CANAL = "reforco";
    static final int NOTIF = 1;

    interface Ouvinte { void estadoMudou(); }

    static Ouvinte ouvinte;
    static BoostService ativo;
    static String erro;

    private LoudnessEnhancer reforco;

    /** 150% de volume = +3,5 dB = 352 milibéis. */
    static int milibeis(int pct) {
        return (int) Math.round(2000 * Math.log10(pct / 100.0));
    }

    static int pctSalvo(Context c) {
        return c.getSharedPreferences("cfg", 0).getInt("pct", 150);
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
        erro = null;
        salvarLigado(true);
        avisar();
        return START_STICKY;
    }

    /** Chamado pela tela enquanto o botão gira. */
    void mudar(int pct) {
        if (aplicar(pct)) {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            nm.notify(NOTIF, notificacao(pct));
        } else {
            desligar();
        }
    }

    private boolean aplicar(int pct) {
        try {
            if (reforco == null) reforco = new LoudnessEnhancer(0);
            reforco.setTargetGain(milibeis(pct));
            reforco.setEnabled(true);
            return true;
        } catch (Throwable t) {
            erro = "Este celular não deixou aumentar o som dos outros apps (" + t.getClass().getSimpleName() + ").";
            soltar();
            return false;
        }
    }

    private void soltar() {
        if (reforco == null) return;
        try {
            reforco.setEnabled(false);
            reforco.release();
        } catch (Throwable ignorado) {
        }
        reforco = null;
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
        soltar();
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
