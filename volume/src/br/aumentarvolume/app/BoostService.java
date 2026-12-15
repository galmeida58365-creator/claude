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
import android.content.pm.ServiceInfo;
import android.media.AudioDeviceCallback;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.media.audiofx.AudioEffect;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;

/**
 * Mantém o reforço ligado, inclusive com a tela apagada, com uma notificação que tem o botão Desligar.
 * Trabalha do mesmo jeito que o EZ Booster, que é o único app testado que aumentou o YouTube Music:
 * - fica ouvindo os avisos que os players mandam ao Android quando abrem uma música (a "sessão de áudio")
 *   e põe o reforço direto na música do último que avisou. Também aceita a sessão que o YouTube Music
 *   entrega quando a pessoa escolhe este app em Configurações > Equalizador;
 * - se nenhum app avisou, põe o reforço na mistura geral do celular (sessão 0);
 * - no Android 14, na mistura geral, o reforço só fica ativo enquanto algo toca: 0,6 s depois que o som
 *   começa ele é criado de novo, já ativo, e quando o som para ele entra em espera.
 */
public class BoostService extends Service {
    static final String PARAR = "br.aumentarvolume.app.PARAR";
    static final String EXTRA_ORIGEM = "origem", EXTRA_SESSAO = "sessao", EXTRA_PACOTE = "pacote", EXTRA_TIPO = "tipo";
    static final String CANAL = "reforco";
    static final int NOTIF = 1;
    /** Quantas músicas avisadas guardar, como o EZ. */
    private static final int MAX_SESSOES = 8;

    interface Ouvinte { void estadoMudou(); }

    static Ouvinte ouvinte;
    static BoostService ativo;
    static String erro;
    /** Frase que a tela mostra dizendo onde o reforço está. */
    static String info = "";

    /** Uma música que um app avisou que abriu. */
    static final class Sessao {
        final int id;
        final String pacote, nome, origem;
        final int tipo;

        Sessao(int id, String pacote, String nome, int tipo, String origem) {
            this.id = id;
            this.pacote = pacote;
            this.nome = nome;
            this.tipo = tipo;
            this.origem = origem;
        }
    }

    private final LinkedHashMap<Integer, Sessao> sessoes = new LinkedHashMap<Integer, Sessao>();
    private final HashSet<Integer> falharam = new HashSet<Integer>();
    private Motor motor;
    private int pct = 150;
    private int ativos;
    private boolean tocando = true;
    private Musica26 musica;
    private AudioManager am;
    private AudioDeviceCallback aparelhos;
    private final Handler h = new Handler(Looper.getMainLooper());

    private final BroadcastReceiver sessaoRx = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            int s = i.getIntExtra(AudioEffect.EXTRA_AUDIO_SESSION, -1);
            String pacote = i.getStringExtra(AudioEffect.EXTRA_PACKAGE_NAME);
            if (AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION.equals(i.getAction())) {
                abrirSessao(s, pacote, i.getIntExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC), "aviso");
            } else {
                Registro.anotar(nomeDoApp(pacote, "aviso") + " avisou que fechou a sessão " + s);
                fecharSessao(s);
            }
        }
    };

    /** Android 14, mistura geral: 0,6 s depois que o som começa, cria o reforço de novo já ativo. */
    private final Runnable ativarDepois = new Runnable() {
        @Override
        public void run() {
            if (ativo != BoostService.this || !tocando) return;
            if (motor == null) {
                posicionar("o som começou");
            } else if (motor.sessao == 0 && Build.VERSION.SDK_INT == 34 && pct > 100 && !motor.ligado()) {
                soltarMotor();
                criar(0, "o som começou (Android 14)");
            } else {
                return;
            }
            mostrar();
        }
    };

    /**
     * Ganho do LoudnessEnhancer (só quando não há DynamicsProcessing): de 0 (100%) a +67,5 dB (300%),
     * a mesma conta do EZ Booster. O limitador dele "come" quase todo reforço pequeno em música alta.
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

    /** Modo "mistura geral": ignora os avisos dos apps e fica sempre na sessão 0. */
    static boolean modoGeral(Context c) {
        return "geral".equals(c.getSharedPreferences("cfg", 0).getString("alvo", "auto"));
    }

    static boolean ligado() {
        return ativo != null;
    }

    /** Se tem algum som tocando agora (para as barrinhas da tela pularem). */
    boolean tocandoAgora() {
        return tocando;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        Registro.iniciar(this);
        am = (AudioManager) getSystemService(AUDIO_SERVICE);
        if (Build.VERSION.SDK_INT >= 26) {
            try {
                musica = new Musica26(am, new Musica26.Aviso() {
                    @Override
                    public void tocadoresMudaram(int n) {
                        BoostService.this.tocadoresMudaram(n);
                    }
                });
                ativos = musica.ativosAgora();
                tocando = ativos > 0;
            } catch (Throwable t) {
                musica = null;
                tocando = true;
            }
        }
        // Só anota no registro quando o fone entra ou sai; o reforço não é recriado (o EZ também não recria).
        aparelhos = new AudioDeviceCallback() {
            private boolean primeira = true;

            @Override
            public void onAudioDevicesAdded(AudioDeviceInfo[] d) {
                if (primeira) {
                    primeira = false;
                    return;
                }
                String s = Diagnostico.saidas(d);
                if (s.length() > 0) Registro.anotar("Conectou: " + s);
            }

            @Override
            public void onAudioDevicesRemoved(AudioDeviceInfo[] d) {
                String s = Diagnostico.saidas(d);
                if (s.length() > 0) Registro.anotar("Desconectou: " + s);
            }
        };
        try {
            am.registerAudioDeviceCallback(aparelhos, h);
        } catch (Throwable t) {
            aparelhos = null;
        }
        IntentFilter f = new IntentFilter();
        f.addAction(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION);
        f.addAction(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(sessaoRx, f, 2 /* RECEIVER_EXPORTED */);
        else registerReceiver(sessaoRx, f);
    }

    @Override
    public IBinder onBind(Intent i) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int id) {
        if (intent != null && PARAR.equals(intent.getAction())) {
            desligar("botão Desligar da notificação");
            return START_NOT_STICKY;
        }
        pct = pctSalvo(this);
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(NOTIF, notificacao(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
            } else {
                startForeground(NOTIF, notificacao());
            }
        } catch (Throwable t) {
            Registro.anotar("O Android não deixou o reforço ficar ligado: " + t);
            if (intent != null) {
                erro = "Não consegui manter o reforço ligado (" + t.getClass().getSimpleName() + ").";
                salvarLigado(false);
            }
            soltarMotor();
            if (ativo == this) ativo = null;
            stopSelf();
            avisar();
            return START_NOT_STICKY;
        }
        boolean novo = ativo != this;
        ativo = this;
        salvarLigado(true);
        if (novo) {
            String porque = intent == null ? "o Android reabriu o app" : intent.getStringExtra(EXTRA_ORIGEM);
            Registro.anotar("Reforço ligado em " + pct + "% (" + (porque == null ? "botão" : porque) + "), modo "
                    + (modoGeral(this) ? "mistura geral" : "automático") + ", Android " + Build.VERSION.RELEASE
                    + " (API " + Build.VERSION.SDK_INT + "), sons tocando: " + ativos);
        }
        if (intent != null && intent.hasExtra(EXTRA_SESSAO)) {
            abrirSessao(intent.getIntExtra(EXTRA_SESSAO, 0), intent.getStringExtra(EXTRA_PACOTE),
                    intent.getIntExtra(EXTRA_TIPO, AudioEffect.CONTENT_TYPE_MUSIC), "equalizador");
        }
        posicionar(novo ? "ligou" : "pedido da tela");
        if (motor == null) {
            erro = "Seu celular recusou o reforço agora. Tente de novo; se repetir, copie o diagnóstico.";
            desligar("o celular recusou o reforço");
            return START_NOT_STICKY;
        }
        mostrar();
        return START_STICKY;
    }

    /** Chamado pela tela enquanto o botão gira. */
    void mudar(int novo) {
        pct = novo;
        if (motor == null) posicionar("ajuste");
        else ajustar("ajuste");
        mostrar();
    }

    void mudouModo() {
        Registro.anotar("Modo mudou para " + (modoGeral(this) ? "mistura geral" : "automático"));
        posicionar("mudou o modo");
        mostrar();
    }

    // ---------- Sessões que os apps avisam ----------

    boolean temSessao(int s) {
        return sessoes.containsKey(s);
    }

    void abrirSessao(int s, String pacote, int tipo, String origem) {
        String nome = nomeDoApp(pacote, origem);
        String como = "equalizador".equals(origem) ? " abriu este app pelo Equalizador com"
                : "teste".equals(origem) ? " começou na" : " avisou que abriu";
        Registro.anotar(nome + como + " a sessão " + s + " (" + tipoTexto(tipo) + ")");
        if (s <= 0) return;
        if (tipo == AudioEffect.CONTENT_TYPE_VOICE) {
            Registro.anotar("  ignorada: é voz (ligação ou áudio de conversa)");
            return;
        }
        sessoes.remove(s);
        sessoes.put(s, new Sessao(s, pacote, nome, tipo, origem));
        while (sessoes.size() > MAX_SESSOES) sessoes.remove(sessoes.keySet().iterator().next());
        falharam.remove(s);
        if (ativo == this) {
            posicionar("chegou a sessão " + s);
            mostrar();
        }
    }

    void fecharSessao(int s) {
        if (sessoes.remove(s) == null) return;
        if (ativo == this) {
            posicionar("a sessão " + s + " fechou");
            mostrar();
        }
    }

    /** Onde o reforço deve ficar: a música do último app que avisou, ou a mistura geral. */
    private int escolherAlvo() {
        if (modoGeral(this)) return 0;
        List<Integer> ids = new ArrayList<Integer>(sessoes.keySet());
        for (int i = ids.size() - 1; i >= 0; i--) {
            if (!falharam.contains(ids.get(i))) return ids.get(i);
        }
        return 0;
    }

    /** Em 100% fica em espera; no Android 14, na mistura geral, também fica em espera quando nada toca. */
    private boolean deveLigar(int sessao) {
        if (pct <= 100) return false;
        return !(sessao == 0 && Build.VERSION.SDK_INT == 34 && !tocando);
    }

    // ---------- O reforço em si ----------

    /** Põe o reforço na sessão certa. Só cria de novo quando ele muda de lugar. */
    private void posicionar(String motivo) {
        int alvo = escolherAlvo();
        if (motor != null && motor.sessao == alvo) {
            ajustar(motivo);
            return;
        }
        soltarMotor();
        criar(alvo, motivo);
    }

    /** Cria o reforço; se a sessão de um app recusar, tenta a próxima e por fim a mistura geral. */
    private void criar(int alvo, String motivo) {
        while (true) {
            boolean liga = deveLigar(alvo);
            try {
                motor = Motor.criar(alvo, pct, liga);
                if (Motor.falhaDp != null) Registro.anotar("DynamicsProcessing recusado " + onde(alvo) + ": " + Motor.falhaDp);
                ouvir(motor);
                Registro.anotar("Reforço " + motor.nome() + " " + onde(alvo) + (liga ? ", ativo" : ", em espera")
                        + ", controle " + simNao(motor.temControle()) + " (" + motivo + ")");
                return;
            } catch (Throwable t) {
                motor = null;
                if (Motor.falhaDp != null) Registro.anotar("DynamicsProcessing recusado " + onde(alvo) + ": " + Motor.falhaDp);
                Registro.anotar("Não deu para pôr o reforço " + onde(alvo) + ": " + t);
                if (alvo == 0) return;
                falharam.add(alvo);
                alvo = escolherAlvo();
                motivo = "a sessão anterior recusou";
            }
        }
    }

    /** Mesmo lugar: só acerta o ganho e se fica ativo ou em espera. */
    private void ajustar(String motivo) {
        try {
            motor.ganho(pct);
            boolean quer = deveLigar(motor.sessao);
            if (quer == motor.ligado()) return;
            if (quer && motor.sessao == 0 && Build.VERSION.SDK_INT == 34) {
                // Como o EZ no Android 14: em vez de só ativar, cria de novo já ativo.
                soltarMotor();
                criar(0, motivo);
            } else {
                motor.ligar(quer);
                Registro.anotar("Reforço " + (quer ? "ativo" : "em espera") + " (" + motivo + ")");
            }
        } catch (Throwable t) {
            Registro.anotar("Erro ajustando o reforço: " + t + ". Criando de novo.");
            int s = motor != null ? motor.sessao : escolherAlvo();
            soltarMotor();
            criar(s, "erro ao ajustar");
        }
    }

    /** Anota quando outro app pega o controle do reforço ou muda ele. */
    private void ouvir(final Motor m) {
        try {
            m.efeito().setControlStatusListener(new AudioEffect.OnControlStatusChangeListener() {
                @Override
                public void onControlStatusChange(AudioEffect e, final boolean controle) {
                    h.post(new Runnable() {
                        @Override
                        public void run() {
                            if (motor != m) return;
                            Registro.anotar(controle ? "Este app voltou a controlar o reforço"
                                    : "Outro app pegou o controle do reforço " + onde(m.sessao) + " (outro app de volume aberto?)");
                            mostrar();
                        }
                    });
                }
            });
            m.efeito().setEnableStatusListener(new AudioEffect.OnEnableStatusChangeListener() {
                @Override
                public void onEnableStatusChange(AudioEffect e, final boolean sim) {
                    h.post(new Runnable() {
                        @Override
                        public void run() {
                            if (motor != m) return;
                            Registro.anotar("Outro app " + (sim ? "ativou" : "desativou") + " o efeito " + onde(m.sessao));
                        }
                    });
                }
            });
        } catch (Throwable ignorado) {
        }
    }

    /** Algum som começou ou parou (só conta quantos; o Android não diz qual app). */
    private void tocadoresMudaram(int n) {
        ativos = n;
        boolean agora = n > 0;
        if (agora == tocando) return;
        tocando = agora;
        Registro.anotar(agora ? "Começou a tocar som (" + n + ")" : "Parou todo som");
        h.removeCallbacks(ativarDepois);
        if (Build.VERSION.SDK_INT == 34 && (motor == null || motor.sessao == 0)) {
            if (agora) {
                h.postDelayed(ativarDepois, 600);
            } else if (motor != null && motor.ligado()) {
                try {
                    motor.ligar(false);
                    Registro.anotar("Reforço em espera: nada tocando (Android 14)");
                } catch (Throwable t) {
                    Registro.anotar("Erro pondo o reforço em espera: " + t);
                }
            }
        }
        mostrar();
    }

    private void soltarMotor() {
        if (motor != null) motor.soltar();
        motor = null;
    }

    // ---------- Textos ----------

    static final String SEM_CONTROLE = "Outro app de som pegou o controle do reforço (por exemplo, o EZ Booster ou outro app "
            + "de volume). Feche o outro app (Configurações > Apps > o app > Forçar parada) e toque em Desligar e Ligar reforço.";

    private void atualizarInfo() {
        String i;
        if (motor == null) {
            i = "O celular não deixou ligar o reforço agora. Toque em Desligar e Ligar de novo.";
        } else if (!motor.temControle()) {
            i = SEM_CONTROLE;
        } else if (pct <= 100) {
            i = "Em 100% o som fica normal. Gire o botão para aumentar.";
        } else if (motor.sessao != 0) {
            Sessao s = sessoes.get(motor.sessao);
            i = "Ligado direto no " + (s != null ? s.nome : "app") + ". É o jeito mais garantido.";
        } else if (modoGeral(this)) {
            i = "Ligado na mistura geral do celular (todos os apps juntos).";
        } else {
            i = "Ligado na mistura geral do celular: o app de música ainda não avisou o Android. "
                    + "Se a música não aumentar, siga o passo a passo abaixo.";
        }
        if (motor != null && motor.sessao == 0 && pct > 100 && !motor.ligado()) {
            i += " Ele ativa sozinho quando a música começar.";
        }
        info = i;
    }

    private String lugarCurto() {
        if (motor == null) return "Reforço com problema: abra o app";
        if (motor.sessao == 0) return "Na mistura geral do celular";
        Sessao s = sessoes.get(motor.sessao);
        return "Direto no " + (s != null ? s.nome : "app");
    }

    String nomeDoApp(String pacote, String origem) {
        if ("teste".equals(origem)) return "som de teste";
        return Diagnostico.nomeDoApp(this, pacote);
    }

    private String onde(int sessao) {
        if (sessao == 0) return "na mistura geral";
        Sessao s = sessoes.get(sessao);
        return "na sessão " + sessao + (s != null ? " (" + s.nome + ")" : "");
    }

    static String tipoTexto(int tipo) {
        switch (tipo) {
            case AudioEffect.CONTENT_TYPE_MUSIC: return "música";
            case AudioEffect.CONTENT_TYPE_MOVIE: return "filme";
            case AudioEffect.CONTENT_TYPE_GAME: return "jogo";
            case AudioEffect.CONTENT_TYPE_VOICE: return "voz";
            default: return "tipo " + tipo;
        }
    }

    static String simNao(boolean b) {
        return b ? "sim" : "não";
    }

    /** Sessões que vale medir no diagnóstico: a do reforço e as últimas avisadas. */
    List<Integer> sessoesParaMedir() {
        List<Integer> l = new ArrayList<Integer>();
        if (motor != null && motor.sessao != 0) l.add(motor.sessao);
        List<Integer> ids = new ArrayList<Integer>(sessoes.keySet());
        for (int i = ids.size() - 1; i >= 0 && l.size() < 4; i--) if (!l.contains(ids.get(i))) l.add(ids.get(i));
        return l;
    }

    String estadoParaDiagnostico() {
        StringBuilder sb = new StringBuilder();
        sb.append("Reforço: ligado em ").append(pct).append("% (").append(DialView.decibeis(pct)).append("), modo ")
                .append(modoGeral(this) ? "mistura geral" : "automático").append('\n');
        if (motor == null) {
            sb.append("Motor: nenhum\n");
        } else {
            sb.append("Motor: ").append(motor.nome()).append(' ').append(onde(motor.sessao))
                    .append(", ativo ").append(simNao(motor.ligado()))
                    .append(" (o efeito diz ").append(simNao(motor.ligadoDeVerdade())).append(')')
                    .append(", controle ").append(simNao(motor.temControle())).append('\n');
        }
        sb.append("Sons tocando agora (contagem): ").append(ativos).append('\n');
        sb.append("Sessões avisadas: ");
        if (sessoes.isEmpty()) sb.append("nenhuma");
        for (Sessao s : sessoes.values()) {
            sb.append(s.id).append(" = ").append(s.nome).append(" [").append(s.pacote).append(", ")
                    .append(tipoTexto(s.tipo)).append(", por ").append(s.origem).append("]; ");
        }
        sb.append('\n');
        if (!falharam.isEmpty()) sb.append("Sessões que recusaram: ").append(falharam).append('\n');
        return sb.toString();
    }

    // ---------- Ligar, desligar, notificação ----------

    void desligar(String porque) {
        Registro.anotar("Reforço desligado (" + porque + ")");
        h.removeCallbacks(ativarDepois);
        soltarMotor();
        salvarLigado(false);
        if (ativo == this) ativo = null;
        if (Build.VERSION.SDK_INT >= 24) stopForeground(STOP_FOREGROUND_REMOVE);
        else stopForeground(true);
        stopSelf();
        avisar();
    }

    @Override
    public void onDestroy() {
        h.removeCallbacksAndMessages(null);
        if (musica != null) musica.parar();
        if (aparelhos != null) {
            try {
                am.unregisterAudioDeviceCallback(aparelhos);
            } catch (Throwable ignorado) {
            }
        }
        soltarMotor();
        try {
            unregisterReceiver(sessaoRx);
        } catch (IllegalArgumentException ignorado) {
        }
        if (ativo == this) {
            ativo = null;
            Registro.anotar("O Android encerrou o reforço");
        }
        avisar();
        super.onDestroy();
    }

    private void salvarLigado(boolean sim) {
        getSharedPreferences("cfg", 0).edit().putBoolean("ligado", sim).apply();
    }

    private void mostrar() {
        atualizarInfo();
        try {
            ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).notify(NOTIF, notificacao());
        } catch (Throwable ignorado) {
        }
        avisar();
    }

    private static void avisar() {
        if (ouvinte != null) ouvinte.estadoMudou();
    }

    private Notification notificacao() {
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
                .setContentText(lugarCurto())
                .setColor(0xFFE23A2C)
                .setContentIntent(abrir)
                .setOngoing(true)
                .setShowWhen(false)
                .addAction(new Notification.Action.Builder(0, "Desligar", parar).build())
                .build();
    }
}
