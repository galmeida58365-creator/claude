package br.aumentarvolume.app;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.os.Build;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

public class MainActivity extends Activity implements BoostService.Ouvinte {
    static final int VERMELHO = 0xFFE23A2C, FUNDO = 0xFF141414, PAINEL = 0xFF1F1F1F, AMARELO = 0xFFFFD23F,
            BRANCO = 0xFFFFFFFF, CINZA = 0xFFA8A8A8, PRETO = 0xFF141414;
    static final int[] ATALHOS = {110, 120, 130, 150, 175, 200, 250, 300};

    private SharedPreferences prefs;
    private AudioManager audio;
    private DialView dial;
    private Button ligar;
    private TextView estado, aviso, volTexto, info;
    private Button teste, modoGeral, modoApp, motorA, motorB, motorC;
    private LinearLayout linhaMotor;
    private final SomTeste somTeste = new SomTeste();
    private int sessaoTeste;
    private SeekBar volCel;
    private final List<Button> atalhos = new ArrayList<Button>();

    private final BroadcastReceiver volumeMudou = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            mostrarVolumeCelular();
        }
    };

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getSharedPreferences("cfg", 0);
        audio = (AudioManager) getSystemService(AUDIO_SERVICE);

        ScrollView rolagem = new ScrollView(this);
        rolagem.setBackgroundColor(FUNDO);
        LinearLayout tudo = new LinearLayout(this);
        tudo.setOrientation(LinearLayout.VERTICAL);
        rolagem.addView(tudo);

        // Faixa vermelha do topo
        LinearLayout topo = new LinearLayout(this);
        topo.setOrientation(LinearLayout.VERTICAL);
        topo.setBackgroundColor(VERMELHO);
        topo.setPadding(dp(20), dp(18), dp(20), dp(20));
        topo.addView(texto("Aumentar volume", 30, BRANCO, true));
        TextView sub = texto("Deixa o som do celular mais alto que o máximo, em todos os apps: Spotify, YouTube, rádio, vídeos.", 15, 0xFFFFE9E6, false);
        sub.setPadding(0, dp(4), 0, 0);
        topo.addView(sub);
        tudo.addView(topo);

        LinearLayout corpo = new LinearLayout(this);
        corpo.setOrientation(LinearLayout.VERTICAL);
        corpo.setPadding(dp(16), dp(8), dp(16), dp(28));
        tudo.addView(corpo);

        dial = new DialView(this);
        dial.ouvinte = new DialView.Mudou() {
            @Override
            public void mudou(int pct) {
                escolher(pct);
            }
        };
        corpo.addView(dial, new LinearLayout.LayoutParams(-1, -2));

        estado = texto("", 15, CINZA, false);
        estado.setGravity(Gravity.CENTER);
        corpo.addView(estado);

        ligar = new Button(this);
        ligar.setAllCaps(false);
        ligar.setTextSize(TypedValue.COMPLEX_UNIT_SP, 19);
        ligar.setTypeface(Typeface.DEFAULT_BOLD);
        ligar.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (BoostService.ligado()) BoostService.ativo.desligar();
                else ligarReforco();
            }
        });
        LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(-1, dp(60));
        pl.topMargin = dp(14);
        corpo.addView(ligar, pl);

        teste = new Button(this);
        teste.setAllCaps(false);
        teste.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        teste.setTextColor(BRANCO);
        teste.setBackground(fundo(0xFF2E2E2E, 0xFF4A4A4A));
        teste.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                alternarTeste();
            }
        });
        LinearLayout.LayoutParams pt = new LinearLayout.LayoutParams(-1, dp(52));
        pt.topMargin = dp(8);
        corpo.addView(teste, pt);

        info = texto("", 15, AMARELO, false);
        info.setPadding(0, dp(10), 0, 0);
        corpo.addView(info);

        aviso = texto("Acima de 200% o som pode chiar e cansar o ouvido. Se distorcer, abaixe um pouco.", 14, 0xFFFF8FA3, false);
        aviso.setPadding(0, dp(10), 0, 0);
        corpo.addView(aviso);

        corpo.addView(titulo("Modo"));
        LinearLayout lm = new LinearLayout(this);
        modoGeral = botaoOpcao("Todos os apps", "modo", "geral");
        modoApp = botaoOpcao("Por app", "modo", "app");
        LinearLayout.LayoutParams pg = new LinearLayout.LayoutParams(0, dp(52), 1);
        pg.rightMargin = dp(4);
        LinearLayout.LayoutParams pa = new LinearLayout.LayoutParams(0, dp(52), 1);
        pa.leftMargin = dp(4);
        lm.addView(modoGeral, pg);
        lm.addView(modoApp, pa);
        corpo.addView(lm);
        linhaMotor = new LinearLayout(this);
        motorA = botaoOpcao("Método A", "motor", "le");
        motorB = botaoOpcao("Método B", "motor", "dp");
        motorC = botaoOpcao("Método C", "motor", "eq");
        Button[] metodos = {motorC, motorA, motorB};
        for (int i = 0; i < metodos.length; i++) {
            metodos[i].setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            metodos[i].setPadding(0, 0, 0, 0);
            LinearLayout.LayoutParams pmx = new LinearLayout.LayoutParams(0, dp(48), 1);
            pmx.setMargins(i == 0 ? 0 : dp(4), dp(8), i == metodos.length - 1 ? 0 : dp(4), 0);
            linhaMotor.addView(metodos[i], pmx);
        }
        corpo.addView(linhaMotor);
        TextView expl = texto("Todos os apps: aumenta tudo, inclusive YouTube e YouTube Music. Ele se reconecta sozinho "
                + "quando uma música começa; se não aumentar, dê pause e play. "
                + "Comece pelo Método C; se não aumentar, teste o A e o B. "
                + "Por app: só para players que avisam quando tocam, como o Spotify. "
                + "Importante: deixe desligado qualquer outro app de volume ou equalizador, senão eles disputam o controle do som.", 14, CINZA, false);
        expl.setPadding(0, dp(8), 0, 0);
        expl.setLineSpacing(0, 1.2f);
        corpo.addView(expl);

        corpo.addView(titulo("Atalhos"));
        LinearLayout linha = null;
        for (int i = 0; i < ATALHOS.length; i++) {
            if (i % 4 == 0) {
                linha = new LinearLayout(this);
                corpo.addView(linha);
            }
            final int pct = ATALHOS[i];
            Button at = new Button(this);
            at.setText(pct + "%");
            at.setAllCaps(false);
            at.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
            at.setTypeface(Typeface.DEFAULT_BOLD);
            at.setTag(pct);
            at.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    escolher(pct);
                }
            });
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, dp(52), 1);
            p.setMargins(i % 4 == 0 ? 0 : dp(4), dp(4), i % 4 == 3 ? 0 : dp(4), dp(4));
            linha.addView(at, p);
            atalhos.add(at);
        }

        // Volume normal do celular: o reforço soma por cima dele.
        corpo.addView(titulo("Volume do celular"));
        LinearLayout painel = new LinearLayout(this);
        painel.setOrientation(LinearLayout.VERTICAL);
        painel.setPadding(dp(16), dp(12), dp(16), dp(14));
        painel.setBackground(fundo(PAINEL, 0));
        corpo.addView(painel);

        LinearLayout lv = new LinearLayout(this);
        lv.setGravity(Gravity.CENTER_VERTICAL);
        TextView nomeVol = texto("Música e mídia", 16, BRANCO, false);
        lv.addView(nomeVol, new LinearLayout.LayoutParams(0, -2, 1));
        volTexto = texto("", 16, BRANCO, true);
        lv.addView(volTexto);
        painel.addView(lv);

        volCel = new SeekBar(this);
        volCel.setMax(audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
        volCel.setProgressTintList(ColorStateList.valueOf(AMARELO));
        volCel.setThumbTintList(ColorStateList.valueOf(AMARELO));
        volCel.setProgressBackgroundTintList(ColorStateList.valueOf(0xFF555555));
        volCel.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar s, int p, boolean doUsuario) {
                if (doUsuario) audio.setStreamVolume(AudioManager.STREAM_MUSIC, p, 0);
                mostrarVolumeCelular();
            }

            @Override
            public void onStartTrackingTouch(SeekBar s) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar s) {
            }
        });
        LinearLayout.LayoutParams ps = new LinearLayout.LayoutParams(-1, dp(44));
        ps.topMargin = dp(4);
        painel.addView(volCel, ps);

        Button maximo = new Button(this);
        maximo.setText("Pôr no máximo");
        maximo.setAllCaps(false);
        maximo.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        maximo.setTextColor(BRANCO);
        maximo.setBackground(fundo(0xFF2E2E2E, 0xFF4A4A4A));
        maximo.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                // FLAG_SHOW_UI deixa o Android mostrar o aviso de volume alto no fone, se for o caso.
                audio.setStreamVolume(AudioManager.STREAM_MUSIC,
                        audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC), AudioManager.FLAG_SHOW_UI);
                mostrarVolumeCelular();
            }
        });
        LinearLayout.LayoutParams pm = new LinearLayout.LayoutParams(-1, dp(48));
        pm.topMargin = dp(6);
        painel.addView(maximo, pm);

        TextView dica = texto("Como funciona: deixe o volume do celular no máximo, ligue o reforço e escolha quanto a mais quer. "
                + "O reforço continua com a tela apagada e pode ser desligado pela notificação. "
                + "No Xiaomi, para o celular não desligar o reforço sozinho: Configurações > Apps > Aumentar Volume > "
                + "ligue o Início automático e, em Economia de bateria, escolha Sem restrições. "
                + "Ouvir alto por muito tempo, principalmente no fone, prejudica a audição.", 14, CINZA, false);
        dica.setPadding(0, dp(18), 0, 0);
        dica.setLineSpacing(0, 1.2f);
        corpo.addView(dica);

        setContentView(rolagem);

        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != 0) {
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 1);
        }
    }

    private TextView texto(String s, float sp, int cor, boolean negrito) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(cor);
        if (negrito) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private Button botaoOpcao(String nome, final String chave, final String valor) {
        Button b = new Button(this);
        b.setText(nome);
        b.setAllCaps(false);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                prefs.edit().putString(chave, valor).commit();
                if (BoostService.ligado()) BoostService.ativo.mudar(BoostService.pctSalvo(MainActivity.this));
                atualizar();
            }
        });
        return b;
    }

    private void alternarTeste() {
        if (somTeste.tocando()) {
            somTeste.parar();
            if (BoostService.ligado()) BoostService.ativo.fecharSessao(sessaoTeste);
            sessaoTeste = 0;
        } else {
            try {
                sessaoTeste = somTeste.tocar();
                if (BoostService.ligado()) BoostService.ativo.abrirSessao(sessaoTeste, "som de teste");
            } catch (Throwable t) {
                Toast.makeText(this, "Não consegui tocar o som de teste.", Toast.LENGTH_LONG).show();
            }
        }
        atualizar();
    }

    @Override
    protected void onDestroy() {
        somTeste.parar();
        super.onDestroy();
    }

    private TextView titulo(String s) {
        TextView t = texto(s, 18, BRANCO, true);
        t.setPadding(0, dp(24), 0, dp(6));
        return t;
    }

    private GradientDrawable fundo(int cor, int contorno) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(cor);
        g.setCornerRadius(dp(14));
        if (contorno != 0) g.setStroke(dp(1), contorno);
        return g;
    }

    private void escolher(int pct) {
        prefs.edit().putInt("pct", pct).apply();
        if (BoostService.ligado()) BoostService.ativo.mudar(pct);
        atualizar();
    }

    private void ligarReforco() {
        Intent i = new Intent(this, BoostService.class);
        try {
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(i);
            else startService(i);
        } catch (Throwable t) {
            Toast.makeText(this, "Não consegui ligar o reforço: " + t.getClass().getSimpleName(), Toast.LENGTH_LONG).show();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        BoostService.ouvinte = this;
        // Estava ligado e o Android fechou o serviço (ou o celular reiniciou): liga de novo.
        if (prefs.getBoolean("ligado", false) && !BoostService.ligado()) ligarReforco();
        IntentFilter f = new IntentFilter("android.media.VOLUME_CHANGED_ACTION");
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(volumeMudou, f, 2 /* RECEIVER_EXPORTED */);
        else registerReceiver(volumeMudou, f);
        atualizar();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (BoostService.ouvinte == this) BoostService.ouvinte = null;
        try {
            unregisterReceiver(volumeMudou);
        } catch (IllegalArgumentException ignorado) {
        }
    }

    @Override
    public void estadoMudou() {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                // Som de teste já tocando quando o reforço ligou: conecta ele também.
                if (somTeste.tocando() && BoostService.ligado() && !BoostService.ativo.temSessao(sessaoTeste)) {
                    BoostService.ativo.abrirSessao(sessaoTeste, "som de teste");
                }
                if (BoostService.erro != null) {
                    Toast.makeText(MainActivity.this, BoostService.erro, Toast.LENGTH_LONG).show();
                    BoostService.erro = null;
                }
                atualizar();
            }
        });
    }

    private void atualizar() {
        int pct = BoostService.pctSalvo(this);
        boolean on = BoostService.ligado();
        dial.definir(pct, on);
        ligar.setText(on ? "Desligar reforço" : "Ligar reforço");
        ligar.setTextColor(on ? BRANCO : PRETO);
        ligar.setBackground(on ? fundo(0xFF2E2E2E, 0xFF4A4A4A) : fundo(AMARELO, 0));
        estado.setText(on ? "Ligado: o som de todos os apps está em " + pct + "%"
                : "Desligado: o som está normal (100%)");
        aviso.setVisibility(pct > 200 ? View.VISIBLE : View.GONE);
        teste.setText(somTeste.tocando() ? "Parar som de teste" : "Tocar som de teste");
        info.setText(on ? BoostService.info : "Dica: toque o som de teste e ligue e desligue o reforço para ouvir a diferença.");
        boolean app = BoostService.modoApp(this);
        modoGeral.setTextColor(app ? BRANCO : PRETO);
        modoGeral.setBackground(app ? fundo(PAINEL, 0xFF333333) : fundo(AMARELO, 0));
        modoApp.setTextColor(app ? PRETO : BRANCO);
        modoApp.setBackground(app ? fundo(AMARELO, 0) : fundo(PAINEL, 0xFF333333));
        linhaMotor.setVisibility(app ? View.GONE : View.VISIBLE);
        motorB.setVisibility(Build.VERSION.SDK_INT >= 28 ? View.VISIBLE : View.GONE);
        String m = BoostService.motor(this);
        Button[] bs = {motorA, motorB, motorC};
        String[] vs = {"le", "dp", "eq"};
        for (int i = 0; i < bs.length; i++) {
            boolean sel = vs[i].equals(m);
            bs[i].setTextColor(sel ? PRETO : BRANCO);
            bs[i].setBackground(sel ? fundo(AMARELO, 0) : fundo(PAINEL, 0xFF333333));
        }
        for (Button at : atalhos) {
            boolean sel = ((Integer) at.getTag()) == pct;
            at.setTextColor(sel ? PRETO : BRANCO);
            at.setBackground(sel ? fundo(AMARELO, 0) : fundo(PAINEL, 0xFF333333));
        }
        mostrarVolumeCelular();
    }

    private void mostrarVolumeCelular() {
        int atual = audio.getStreamVolume(AudioManager.STREAM_MUSIC);
        int max = Math.max(1, audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
        if (volCel.getProgress() != atual) volCel.setProgress(atual);
        volTexto.setText(Math.round(100f * atual / max) + "%");
    }
}
