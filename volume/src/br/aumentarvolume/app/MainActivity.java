package br.aumentarvolume.app;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.media.audiofx.AudioEffect;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.Settings;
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
    private static final int PEDIDO_NOTIFICACAO = 1, PEDIDO_MICROFONE = 3;

    private SharedPreferences prefs;
    private AudioManager audio;
    private DialView dial;
    private Button ligar, teste, modoAuto, modoGeral, diag;
    private TextView estado, aviso, volTexto, info, diagTexto;
    private BarrasView barras;
    private LinearLayout ajuda;
    private Button ajudaBotao;
    private final SomTeste somTeste = new SomTeste();
    private int sessaoTeste;
    private SeekBar volCel;
    private boolean medindo;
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
        Registro.iniciar(this);
        prefs = getSharedPreferences("cfg", 0);
        audio = (AudioManager) getSystemService(AUDIO_SERVICE);

        ScrollView rolagem = new ScrollView(this);
        rolagem.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xFF1C1414, FUNDO, 0xFF0A0A0A}));
        LinearLayout tudo = new LinearLayout(this);
        tudo.setOrientation(LinearLayout.VERTICAL);
        rolagem.addView(tudo);

        // Faixa vermelha do topo
        LinearLayout topo = new LinearLayout(this);
        topo.setOrientation(LinearLayout.VERTICAL);
        topo.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{VERMELHO, 0xFFB0151C}));
        topo.setPadding(dp(20), dp(18), dp(20), dp(20));
        topo.addView(texto("Aumentar volume", 30, BRANCO, true));
        TextView sub = texto("Mais alto que o máximo do celular.", 15, 0xFFFFE9E6, false);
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

        barras = new BarrasView(this);
        LinearLayout.LayoutParams pb = new LinearLayout.LayoutParams(-1, -2);
        pb.setMargins(dp(8), dp(4), dp(8), dp(10));
        corpo.addView(barras, pb);

        // Tudo que é explicação ou ajuste fino fica escondido no botão Ajuda, lá embaixo.
        ajuda = new LinearLayout(this);
        ajuda.setOrientation(LinearLayout.VERTICAL);
        ajuda.setVisibility(View.GONE);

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
                if (BoostService.ligado()) BoostService.ativo.desligar("botão Desligar");
                else iniciarServico(new Intent(MainActivity.this, BoostService.class)
                        .putExtra(BoostService.EXTRA_ORIGEM, "botão Ligar"));
            }
        });
        LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(-1, dp(60));
        pl.topMargin = dp(14);
        corpo.addView(ligar, pl);

        teste = botaoCinza("");
        teste.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                alternarTeste();
            }
        });
        LinearLayout.LayoutParams pt = new LinearLayout.LayoutParams(-1, dp(52));
        pt.topMargin = dp(4);
        ajuda.addView(teste, pt);

        info = texto("", 15, AMARELO, false);
        info.setPadding(0, dp(10), 0, 0);
        info.setLineSpacing(0, 1.15f);
        corpo.addView(info);

        aviso = texto("Acima de 200% o som pode chiar e cansar o ouvido. Se distorcer, abaixe um pouco.", 14, 0xFFFF8FA3, false);
        aviso.setPadding(0, dp(10), 0, 0);
        corpo.addView(aviso);

        // Passo a passo para o YouTube Music: é o que faz o reforço ir direto na música.
        ajuda.addView(titulo("Passo a passo (YouTube Music)"));
        TextView passos = texto("1. Feche o EZ Booster: Configurações > Apps > EZ Booster > Forçar parada. "
                + "Dois apps de volume ao mesmo tempo brigam pelo som (faça o mesmo com outros apps de volume).\n\n"
                + "2. Feche o YouTube Music do mesmo jeito: Configurações > Apps > YouTube Music > Forçar parada. "
                + "É quando ele abre de novo que ele avisa o Android sobre a música.\n\n"
                + "3. Aqui, toque em Ligar reforço.\n\n"
                + "4. Abra o YouTube Music e toque uma música. A frase amarela aqui em cima deve mudar para "
                + "\"Ligado direto no YouTube Music\".\n\n"
                + "Se ela continuar dizendo \"mistura geral\" e a música não aumentar: no YouTube Music, toque na sua foto > "
                + "Configurações > Reprodução e restrições > Equalizador e escolha Aumentar Volume "
                + "(se não achar, procure Equalizador nas Configurações dele).", 15, BRANCO, false);
        passos.setLineSpacing(0, 1.15f);
        passos.setPadding(dp(16), dp(14), dp(16), dp(14));
        passos.setBackground(fundo(PAINEL, 0));
        ajuda.addView(passos);

        ajuda.addView(titulo("Onde o reforço fica"));
        LinearLayout lm = new LinearLayout(this);
        modoAuto = botaoOpcao("Automático", "auto");
        modoGeral = botaoOpcao("Mistura geral", "geral");
        LinearLayout.LayoutParams pg = new LinearLayout.LayoutParams(0, dp(52), 1);
        pg.rightMargin = dp(4);
        LinearLayout.LayoutParams pa = new LinearLayout.LayoutParams(0, dp(52), 1);
        pa.leftMargin = dp(4);
        lm.addView(modoAuto, pg);
        lm.addView(modoGeral, pa);
        ajuda.addView(lm);
        TextView expl = texto("Automático (o melhor): quando o app de música avisa o Android que abriu a música, "
                + "o reforço vai direto nela, do jeito que o EZ Booster faz. Enquanto nenhum app avisou, ele fica na mistura geral. "
                + "Mistura geral: sempre na mistura de todos os apps juntos.", 14, CINZA, false);
        expl.setPadding(0, dp(8), 0, 0);
        expl.setLineSpacing(0, 1.2f);
        ajuda.addView(expl);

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
        painel.setBackground(fundo(PAINEL, 0xFF2A2A2A));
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

        Button maximo = botaoCinza("Pôr no máximo");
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

        // Para o reforço já estar rodando quando o YouTube Music abrir (e não perder o aviso dele).
        ajuda.addView(titulo("Deixar sempre ligado"));
        Button bateria = botaoCinza("Liberar bateria");
        bateria.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pedirBateria();
            }
        });
        ajuda.addView(bateria, new LinearLayout.LayoutParams(-1, dp(52)));
        if (ehXiaomi()) {
            Button auto = botaoCinza("Início automático (Xiaomi)");
            auto.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    abrirInicioAutomatico();
                }
            });
            LinearLayout.LayoutParams pi = new LinearLayout.LayoutParams(-1, dp(52));
            pi.topMargin = dp(8);
            ajuda.addView(auto, pi);
        }
        TextView sempre = texto("Com isso o celular não fecha o reforço sozinho, e ele volta a ligar quando o celular reinicia. "
                + (ehXiaomi() ? "No Xiaomi, ligue o Início automático do Aumentar Volume e trave o app na tela de recentes: "
                + "segure o Aumentar Volume e toque no cadeado. " : "")
                + "O reforço continua com a tela apagada e pode ser desligado pela notificação.", 14, CINZA, false);
        sempre.setPadding(0, dp(8), 0, 0);
        sempre.setLineSpacing(0, 1.2f);
        ajuda.addView(sempre);

        ajuda.addView(titulo("Se não funcionar"));
        TextView dd = texto("Deixe a música tocando, com o reforço ligado, e toque no botão abaixo. O app mede o som por "
                + "2 segundos e copia um texto. Cole esse texto na conversa com o Claude: ele mostra o que está acontecendo "
                + "no seu celular. O texto só tem informações do som e do celular.", 14, CINZA, false);
        dd.setLineSpacing(0, 1.2f);
        ajuda.addView(dd);
        diag = botaoCinza("Copiar diagnóstico");
        diag.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pedirDiagnostico();
            }
        });
        LinearLayout.LayoutParams pd = new LinearLayout.LayoutParams(-1, dp(52));
        pd.topMargin = dp(8);
        ajuda.addView(diag, pd);
        diagTexto = texto("", 12, CINZA, false);
        diagTexto.setTypeface(Typeface.MONOSPACE);
        diagTexto.setTextIsSelectable(true);
        diagTexto.setPadding(dp(12), dp(10), dp(12), dp(10));
        diagTexto.setBackground(fundo(PAINEL, 0));
        diagTexto.setVisibility(View.GONE);
        LinearLayout.LayoutParams pdt = new LinearLayout.LayoutParams(-1, -2);
        pdt.topMargin = dp(8);
        ajuda.addView(diagTexto, pdt);

        TextView dica = texto("Dica: deixe o volume do celular no máximo e use o reforço por cima. "
                + "Ouvir alto por muito tempo, principalmente no fone, prejudica a audição.", 14, CINZA, false);
        dica.setPadding(0, dp(18), 0, 0);
        dica.setLineSpacing(0, 1.2f);
        ajuda.addView(dica);

        ajudaBotao = botaoCinza("");
        ajudaBotao.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                ajuda.setVisibility(ajuda.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE);
                mostrarBotaoAjuda();
            }
        });
        LinearLayout.LayoutParams pj = new LinearLayout.LayoutParams(-1, dp(52));
        pj.topMargin = dp(24);
        corpo.addView(ajudaBotao, pj);
        corpo.addView(ajuda);
        mostrarBotaoAjuda();

        setContentView(rolagem);

        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != 0) {
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, PEDIDO_NOTIFICACAO);
        }
        if (b == null) lerEqualizador(getIntent());
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        setIntent(i);
        lerEqualizador(i);
    }

    /**
     * O YouTube Music (e outros players) abrem este app quando a pessoa toca em Equalizador nas
     * configurações deles, e mandam junto o número da música que está tocando. Com ele o reforço
     * vai direto na música, sem depender do aviso.
     */
    private void lerEqualizador(Intent i) {
        if (i == null || !AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL.equals(i.getAction())) return;
        setResult(RESULT_OK);
        int s = i.getIntExtra(AudioEffect.EXTRA_AUDIO_SESSION, 0);
        String pacote = i.getStringExtra(AudioEffect.EXTRA_PACKAGE_NAME);
        if (pacote == null) pacote = getCallingPackage();
        String nome = Diagnostico.nomeDoApp(this, pacote);
        if (s <= 0) {
            Registro.anotar(nome + " abriu este app pelo Equalizador, mas sem o número da música (" + s + ")");
            Toast.makeText(this, nome + " abriu o Aumentar Volume, mas não mandou a música. Use o passo a passo.",
                    Toast.LENGTH_LONG).show();
            return;
        }
        iniciarServico(new Intent(this, BoostService.class)
                .putExtra(BoostService.EXTRA_ORIGEM, "Equalizador do " + nome)
                .putExtra(BoostService.EXTRA_SESSAO, s)
                .putExtra(BoostService.EXTRA_PACOTE, pacote)
                .putExtra(BoostService.EXTRA_TIPO, i.getIntExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)));
        Toast.makeText(this, "Pronto: reforço ligado direto no " + nome + ".", Toast.LENGTH_LONG).show();
    }

    private void mostrarBotaoAjuda() {
        ajudaBotao.setText(ajuda.getVisibility() == View.VISIBLE ? "Fechar ajuda  \u25B4" : "Ajuda e ajustes  \u25BE");
    }

    private TextView texto(String s, float sp, int cor, boolean negrito) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(cor);
        if (negrito) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private Button botaoCinza(String s) {
        Button b = new Button(this);
        b.setText(s);
        b.setAllCaps(false);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        b.setTextColor(BRANCO);
        b.setBackground(fundo(0xFF222222, 0xFF3A3A3A));
        return b;
    }

    private Button botaoOpcao(String nome, final String valor) {
        Button b = new Button(this);
        b.setText(nome);
        b.setAllCaps(false);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                prefs.edit().putString("alvo", valor).commit();
                if (BoostService.ligado()) BoostService.ativo.mudouModo();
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
                if (BoostService.ligado()) {
                    BoostService.ativo.abrirSessao(sessaoTeste, getPackageName(), AudioEffect.CONTENT_TYPE_MUSIC, "teste");
                }
            } catch (Throwable t) {
                Toast.makeText(this, "Não consegui tocar o som de teste.", Toast.LENGTH_LONG).show();
            }
        }
        atualizar();
    }

    @Override
    protected void onDestroy() {
        if (somTeste.tocando()) {
            somTeste.parar();
            if (BoostService.ligado()) BoostService.ativo.fecharSessao(sessaoTeste);
        }
        super.onDestroy();
    }

    private TextView titulo(String s) {
        TextView t = texto(s, 18, BRANCO, true);
        t.setPadding(0, dp(24), 0, dp(6));
        return t;
    }

    /** Fundo amarelo puxando para o laranja, para o que está escolhido ou é o botão principal. */
    private GradientDrawable aceso() {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{AMARELO, DialView.LARANJA});
        g.setCornerRadius(dp(16));
        return g;
    }

    private GradientDrawable fundo(int cor, int contorno) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(cor);
        g.setCornerRadius(dp(16));
        if (contorno != 0) g.setStroke(dp(1), contorno);
        return g;
    }

    private void escolher(int pct) {
        prefs.edit().putInt("pct", pct).apply();
        if (BoostService.ligado()) BoostService.ativo.mudar(pct);
        atualizar();
    }

    private void iniciarServico(Intent i) {
        try {
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(i);
            else startService(i);
        } catch (Throwable t) {
            Registro.anotar("A tela não conseguiu ligar o reforço: " + t);
            Toast.makeText(this, "Não consegui ligar o reforço: " + t.getClass().getSimpleName(), Toast.LENGTH_LONG).show();
        }
    }

    static boolean ehXiaomi() {
        String m = (Build.MANUFACTURER + " " + Build.BRAND).toLowerCase();
        return m.contains("xiaomi") || m.contains("redmi") || m.contains("poco");
    }

    /** Pede para o Android não economizar bateria com este app (senão ele pode fechar o reforço). */
    private void pedirBateria() {
        try {
            PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
            if (pm.isIgnoringBatteryOptimizations(getPackageName())) {
                Toast.makeText(this, "A bateria já está liberada para o Aumentar Volume.", Toast.LENGTH_LONG).show();
                return;
            }
            startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:" + getPackageName())));
        } catch (Throwable t) {
            abrirDetalhesDoApp("Em Economia de bateria, escolha Sem restrições.");
        }
    }

    private void abrirInicioAutomatico() {
        try {
            startActivity(new Intent().setComponent(new ComponentName("com.miui.securitycenter",
                    "com.miui.permcenter.autostart.AutoStartManagementActivity")));
            Toast.makeText(this, "Ligue o Aumentar Volume na lista.", Toast.LENGTH_LONG).show();
        } catch (Throwable t) {
            abrirDetalhesDoApp("Ligue o Início automático.");
        }
    }

    private void abrirDetalhesDoApp(String dica) {
        try {
            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())));
            Toast.makeText(this, dica, Toast.LENGTH_LONG).show();
        } catch (Throwable t) {
            Toast.makeText(this, "Abra Configurações > Apps > Aumentar Volume. " + dica, Toast.LENGTH_LONG).show();
        }
    }

    private void pedirDiagnostico() {
        if (medindo) return;
        if (!Diagnostico.temMicrofone(this)) {
            Toast.makeText(this, "Permita o microfone para o app medir o som da música. Nada é gravado.",
                    Toast.LENGTH_LONG).show();
            requestPermissions(new String[]{"android.permission.RECORD_AUDIO"}, PEDIDO_MICROFONE);
            return;
        }
        fazerDiagnostico();
    }

    private void fazerDiagnostico() {
        medindo = true;
        diag.setEnabled(false);
        diag.setText("Medindo o som (2 segundos)...");
        Diagnostico.montar(this, new Diagnostico.Pronto() {
            @Override
            public void pronto(String texto) {
                medindo = false;
                diag.setEnabled(true);
                diag.setText("Copiar diagnóstico");
                diagTexto.setText(texto);
                diagTexto.setVisibility(View.VISIBLE);
                try {
                    ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                    cm.setPrimaryClip(ClipData.newPlainText("Diagnóstico do Aumentar Volume", texto));
                    Toast.makeText(MainActivity.this, "Copiado! Agora cole na conversa com o Claude.", Toast.LENGTH_LONG).show();
                } catch (Throwable t) {
                    Toast.makeText(MainActivity.this, "Não consegui copiar. Segure o texto abaixo para copiar.",
                            Toast.LENGTH_LONG).show();
                }
            }
        });
    }

    @Override
    public void onRequestPermissionsResult(int pedido, String[] perms, int[] resultados) {
        super.onRequestPermissionsResult(pedido, perms, resultados);
        if (pedido == PEDIDO_MICROFONE) fazerDiagnostico();
    }

    @Override
    protected void onResume() {
        super.onResume();
        BoostService.ouvinte = this;
        barras.pausar(false);
        // Estava ligado e o Android fechou o serviço (ou o celular reiniciou): liga de novo.
        if (prefs.getBoolean("ligado", false) && !BoostService.ligado()) {
            iniciarServico(new Intent(this, BoostService.class).putExtra(BoostService.EXTRA_ORIGEM, "app aberto"));
        }
        IntentFilter f = new IntentFilter("android.media.VOLUME_CHANGED_ACTION");
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(volumeMudou, f, 2 /* RECEIVER_EXPORTED */);
        else registerReceiver(volumeMudou, f);
        atualizar();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (BoostService.ouvinte == this) BoostService.ouvinte = null;
        barras.pausar(true);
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
                    BoostService.ativo.abrirSessao(sessaoTeste, getPackageName(), AudioEffect.CONTENT_TYPE_MUSIC, "teste");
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
        ligar.setBackground(on ? fundo(0xFF1C1C1C, VERMELHO) : aceso());
        estado.setText(on ? "Ligado: o som está em " + pct + "%" : "Desligado: o som está normal (100%)");
        aviso.setVisibility(pct > 200 ? View.VISIBLE : View.GONE);
        teste.setText(somTeste.tocando() ? "Parar som de teste" : "Tocar som de teste");
        info.setText(on ? BoostService.info : "Toque em Ligar reforço e gire o botão para aumentar.");
        boolean geral = BoostService.modoGeral(this);
        modoAuto.setTextColor(geral ? BRANCO : PRETO);
        modoAuto.setBackground(geral ? fundo(PAINEL, 0xFF333333) : aceso());
        modoGeral.setTextColor(geral ? PRETO : BRANCO);
        modoGeral.setBackground(geral ? aceso() : fundo(PAINEL, 0xFF333333));
        for (Button at : atalhos) {
            boolean sel = ((Integer) at.getTag()) == pct;
            at.setTextColor(sel ? PRETO : BRANCO);
            at.setBackground(sel ? aceso() : fundo(PAINEL, 0xFF333333));
        }
        barras.definir(on && BoostService.ativo.tocandoAgora(), pct);
        mostrarVolumeCelular();
    }

    private void mostrarVolumeCelular() {
        int atual = audio.getStreamVolume(AudioManager.STREAM_MUSIC);
        int max = Math.max(1, audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
        if (volCel.getProgress() != atual) volCel.setProgress(atual);
        volTexto.setText(Math.round(100f * atual / max) + "%");
    }
}
