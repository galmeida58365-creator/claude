package br.baixarinstagram.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.MediaStore;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.Size;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.webkit.CookieManager;
import android.webkit.ValueCallback;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebStorage;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONTokener;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Baixar Instagram: recebe o link de um Reel ou post do Instagram (pelo "Compartilhar",
 * colando ou copiando) e salva na galeria: vídeos em Movies/Instagram e fotos em
 * Pictures/Instagram. Carrossel: baixa todos os itens, e a lista mostra o post numa linha só.
 * É um app separado do Baixar TikTok, feito a partir dele (mesma tela e mesma fila).
 *
 * Como funciona: o post é aberto num WebView, como num navegador comum. O
 * assets/extrair-instagram.js lê da própria página os itens do post (fotos e vídeos), e o
 * app baixa a melhor versão de cada um. Plano C: o app anota os .mp4 que a página pede (Instagram.java). Se o
 * Instagram mostrar alguma verificação, a página aparece na tela para a pessoa resolver.
 *
 * Muitos vídeos só abrem com login. O menu ⋮ do topo abre a página oficial de login do
 * Instagram no WebView; os cookies ficam guardados e valem para os downloads.
 *
 * A tela segue a linha da aba de downloads do YouTube: fundo liso, barra de link
 * arredondada e uma lista com miniatura, duração e o menu ⋮.
 */
public class MainActivity extends Activity {

    static final String MSG_LOGIN = "O Instagram pediu login. Entre no Instagram pelo menu ⋮ "
            + "(no alto da tela) para baixar este post.";
    static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;
    static final Locale BR = new Locale("pt", "BR");
    static final long MOSTRAR_PAGINA_APOS = 15_000;   // ms sem achar o vídeo: mostra a página
    static final long PLANO_C_APOS = 6_000;           // Instagram: usa o que a página baixou
    static final long DESISTIR_APOS = 120_000;
    static final int VERMELHO_YT = 0xFFFF0033;        // a barrinha de andamento

    // Cores do tema claro ou escuro, definidas em definirCores().
    int FUNDO, CAMPO, TEXTO, CINZA, ERRO, TOQUE;

    final Handler h = new Handler(Looper.getMainLooper());
    final ArrayDeque<Pedido> fila = new ArrayDeque<>();
    final Set<String> pedidos = new HashSet<>();
    final List<Pedido> itens = new ArrayList<>();
    Pedido atual;
    volatile Pedido naPagina;                         // o pedido da página aberta (lido fora da tela)
    String script;
    SharedPreferences prefs;

    EditText campo;
    LinearLayout lista;
    LinearLayout caixaPagina;
    TextView avisoPagina;
    TextView contagem;
    WebView web;
    View vazio;
    boolean escuro;

    static class Pedido {
        String link, chave, autor = "", qualidade = "";
        long inicio, bytes;
        boolean baixando, paginaVisivel, temCapa, comErro;
        Uri arquivo;                                         // o primeiro item do post
        final List<Uri> arquivos = new ArrayList<>();        // todos (carrossel: vários)
        final List<String> mimes = new ArrayList<>();
        int faltaram;                                        // itens do carrossel que não baixaram
        volatile String parte = "";                          // "2 de 5 · " enquanto baixa
        View linha;
        TextView titulo, meta, duracao;
        ImageView capa;
        ProgressBar barra;
        // Para o "Copiar detalhes do erro": nada de senha nem cookies.
        String erroMsg = "", paginaFinal = "";
        long procurouMs = -1;
        JSONObject diag;
        final List<String> rede = new ArrayList<>();        // .mp4 que a página do Instagram pediu
        final List<String> respostas = new ArrayList<>();   // o que o servidor respondeu no download
    }

    // ------------------------------------------------------------------ tela

    @Override
    protected void onCreate(Bundle salvo) {
        super.onCreate(salvo);
        prefs = getSharedPreferences("baixar", MODE_PRIVATE);
        script = lerAsset("extrair-instagram.js");
        definirCores();
        montarTela();
        carregarSalvos();
        receberIntent(getIntent());
    }

    void definirCores() {
        escuro = (getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        FUNDO = escuro ? 0xFF0F0F0F : 0xFFFFFFFF;
        CAMPO = escuro ? 0xFF272727 : 0xFFF2F2F2;
        TEXTO = escuro ? 0xFFF1F1F1 : 0xFF0F0F0F;
        CINZA = escuro ? 0xFFAAAAAA : 0xFF606060;
        ERRO = escuro ? 0xFFFF8A80 : 0xFFCC0000;
        TOQUE = escuro ? 0x33FFFFFF : 0x1F000000;
    }

    void montarTela() {
        LinearLayout raiz = new LinearLayout(this);
        raiz.setOrientation(LinearLayout.VERTICAL);
        raiz.setBackgroundColor(FUNDO);

        // Barra do link, no formato da busca do YouTube: campo arredondado + botão redondo.
        LinearLayout barraLink = new LinearLayout(this);
        barraLink.setGravity(Gravity.CENTER_VERTICAL);
        barraLink.setPadding(dp(12), dp(14), dp(12), 0);
        campo = new EditText(this);
        campo.setHint("Colar link do Instagram");
        campo.setHintTextColor(CINZA);
        campo.setTextColor(TEXTO);
        campo.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        campo.setBackground(forma(GradientDrawable.RECTANGLE, CAMPO, 24));
        campo.setPadding(dp(18), 0, dp(18), 0);
        campo.setSingleLine(true);
        campo.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        campo.setImeOptions(EditorInfo.IME_ACTION_GO);
        campo.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override
            public boolean onEditorAction(TextView v, int acao, android.view.KeyEvent e) {
                pegarDoCampo(true);
                return true;
            }
        });
        campo.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {}
            public void afterTextChanged(Editable s) {
                if (!acharLinks(s.toString()).isEmpty()) {
                    h.post(new Runnable() { public void run() { pegarDoCampo(false); } });
                }
            }
        });
        barraLink.addView(campo, new LinearLayout.LayoutParams(0, dp(48), 1));

        ImageView botao = new ImageView(this);
        botao.setImageResource(R.drawable.ic_baixar);
        botao.setImageTintList(ColorStateList.valueOf(FUNDO));
        botao.setScaleType(ImageView.ScaleType.CENTER);
        botao.setBackground(new RippleDrawable(ColorStateList.valueOf(0x55888888),
                forma(GradientDrawable.OVAL, TEXTO, 0), null));
        botao.setContentDescription("Colar o link e baixar");
        botao.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (!acharLinks(campo.getText().toString()).isEmpty()) pegarDoCampo(true);
                else colarEBaixar();
            }
        });
        LinearLayout.LayoutParams lpBotao = new LinearLayout.LayoutParams(dp(48), dp(48));
        lpBotao.leftMargin = dp(10);
        barraLink.addView(botao, lpBotao);

        final TextView menuTopo = texto("⋮", 22, TEXTO);
        menuTopo.setGravity(Gravity.CENTER);
        menuTopo.setContentDescription("Menu: entrar ou sair do Instagram");
        menuTopo.setBackground(new RippleDrawable(ColorStateList.valueOf(TOQUE), null, null));
        menuTopo.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { abrirMenuTopo(menuTopo); }
        });
        barraLink.addView(menuTopo, new LinearLayout.LayoutParams(dp(36), dp(48)));
        raiz.addView(barraLink);

        TextView dica = texto("Ou, no Instagram: Compartilhar → Baixar Instagram", 13, CINZA);
        dica.setPadding(dp(30), dp(8), dp(16), 0);
        raiz.addView(dica);

        // Página do vídeo. Fica com 1 px enquanto tudo vai bem; cresce se precisar de verificação.
        caixaPagina = new LinearLayout(this);
        caixaPagina.setOrientation(LinearLayout.VERTICAL);
        caixaPagina.setPadding(dp(12), 0, dp(12), 0);
        avisoPagina = texto("", 14, TEXTO);
        avisoPagina.setVisibility(View.GONE);
        avisoPagina.setBackground(forma(GradientDrawable.RECTANGLE, CAMPO, 12));
        avisoPagina.setPadding(dp(14), dp(12), dp(14), dp(12));
        LinearLayout.LayoutParams lpAviso = new LinearLayout.LayoutParams(MATCH, WRAP);
        lpAviso.setMargins(0, dp(14), 0, dp(8));
        caixaPagina.addView(avisoPagina, lpAviso);
        web = new WebView(this);
        configurarWeb();
        caixaPagina.addView(web, new LinearLayout.LayoutParams(MATCH, 1));
        raiz.addView(caixaPagina);

        // Título da lista.
        LinearLayout cabecalho = new LinearLayout(this);
        cabecalho.setGravity(Gravity.BOTTOM);
        cabecalho.setPadding(dp(16), dp(22), dp(16), dp(8));
        TextView secao = texto("Downloads", 20, TEXTO);
        secao.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        cabecalho.addView(secao);
        contagem = texto("", 14, CINZA);
        contagem.setPadding(dp(8), 0, 0, dp(2));
        cabecalho.addView(contagem);
        raiz.addView(cabecalho);

        FrameLayout area = new FrameLayout(this);
        ScrollView rolagem = new ScrollView(this);
        lista = new LinearLayout(this);
        lista.setOrientation(LinearLayout.VERTICAL);
        lista.setPadding(0, 0, 0, dp(24));
        rolagem.addView(lista);
        area.addView(rolagem, new FrameLayout.LayoutParams(MATCH, MATCH));
        vazio = estadoVazio();
        area.addView(vazio, new FrameLayout.LayoutParams(MATCH, MATCH));
        raiz.addView(area, new LinearLayout.LayoutParams(MATCH, 0, 1));

        setContentView(raiz);
        atualizarContagem();
    }

    View estadoVazio() {
        LinearLayout v = new LinearLayout(this);
        v.setOrientation(LinearLayout.VERTICAL);
        v.setGravity(Gravity.CENTER_HORIZONTAL);
        v.setPadding(dp(40), dp(56), dp(40), 0);
        ImageView icone = new ImageView(this);
        icone.setImageResource(R.drawable.ic_baixar);
        icone.setImageTintList(ColorStateList.valueOf(CINZA));
        v.addView(icone, new LinearLayout.LayoutParams(dp(64), dp(64)));
        TextView t = texto("Nenhum download ainda", 16, TEXTO);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        t.setPadding(0, dp(16), 0, dp(6));
        v.addView(t);
        TextView d = texto("Copie o link de um Reel ou post do Instagram (vídeo, foto ou carrossel) e "
                + "volte aqui. O download começa sozinho e tudo vai para a galeria. Muitos posts pedem "
                + "login: use o ⋮ do topo para entrar no Instagram.", 14, CINZA);
        d.setGravity(Gravity.CENTER_HORIZONTAL);
        v.addView(d);
        return v;
    }

    void configurarWeb() {
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(true); // não sai som do vídeo enquanto procura
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true);
        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest pedido) {
                // Só páginas da web; links "abrir no app" (intent://, snssdk://) ficam de fora.
                String esquema = pedido.getUrl().getScheme();
                return !"http".equals(esquema) && !"https".equals(esquema);
            }

            @Override
            public void onPageFinished(WebView v, String url) {
                if (atual != null && !atual.baixando) {
                    h.removeCallbacks(procurar);
                    h.postDelayed(procurar, 500);
                }
            }

            // Plano C: anota os .mp4 que a página pede. Roda fora da tela.
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest pedido) {
                Pedido p = naPagina;
                if (p != null) {
                    String u = pedido.getUrl().toString();
                    if (Instagram.ehVideoDaRede(u)) {
                        synchronized (p.rede) {
                            if (!p.rede.contains(u) && p.rede.size() < 60) p.rede.add(u);
                        }
                    }
                }
                return null; // não muda nada: a página segue normal
            }
        });
    }

    /** Uma linha da lista: miniatura vertical, título, detalhes e o menu ⋮. */
    View linha(final Pedido p) {
        LinearLayout l = new LinearLayout(this);
        l.setPadding(dp(16), dp(8), dp(4), dp(8));
        l.setBackground(new RippleDrawable(ColorStateList.valueOf(TOQUE), null, new ColorDrawable(0xFFFFFFFF)));

        FrameLayout moldura = new FrameLayout(this);
        moldura.setBackground(forma(GradientDrawable.RECTANGLE, CAMPO, 8));
        moldura.setClipToOutline(true);
        p.capa = new ImageView(this);
        p.capa.setScaleType(ImageView.ScaleType.CENTER_CROP);
        moldura.addView(p.capa, new FrameLayout.LayoutParams(MATCH, MATCH));
        p.duracao = texto("", 11, 0xFFFFFFFF);
        p.duracao.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        p.duracao.setBackground(forma(GradientDrawable.RECTANGLE, 0xCC000000, 4));
        p.duracao.setPadding(dp(4), dp(1), dp(4), dp(1));
        p.duracao.setVisibility(View.GONE);
        FrameLayout.LayoutParams lpDur = new FrameLayout.LayoutParams(WRAP, WRAP, Gravity.BOTTOM | Gravity.END);
        lpDur.setMargins(0, 0, dp(4), dp(6));
        moldura.addView(p.duracao, lpDur);
        // Andamento: a barrinha vermelha no pé da miniatura, como a do "continuar assistindo".
        p.barra = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        p.barra.setMax(100);
        p.barra.setIndeterminate(true);
        p.barra.setProgressTintList(ColorStateList.valueOf(VERMELHO_YT));
        p.barra.setIndeterminateTintList(ColorStateList.valueOf(VERMELHO_YT));
        p.barra.setProgressBackgroundTintList(ColorStateList.valueOf(0x66FFFFFF));
        p.barra.setVisibility(View.GONE);
        moldura.addView(p.barra, new FrameLayout.LayoutParams(MATCH, dp(4), Gravity.BOTTOM));
        l.addView(moldura, new LinearLayout.LayoutParams(dp(72), dp(128)));

        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.VERTICAL);
        info.setPadding(dp(12), dp(2), dp(4), 0);
        p.titulo = texto(p.link == null ? "" : p.link, 15, TEXTO);
        p.titulo.setMaxLines(2);
        p.titulo.setEllipsize(TextUtils.TruncateAt.END);
        p.titulo.setLineSpacing(dp(1), 1f);
        info.addView(p.titulo);
        p.meta = texto("", 12, CINZA);
        p.meta.setPadding(0, dp(4), 0, 0);
        p.meta.setMaxLines(3);
        info.addView(p.meta);
        l.addView(info, new LinearLayout.LayoutParams(0, WRAP, 1));

        final TextView mais = texto("⋮", 20, TEXTO);
        mais.setGravity(Gravity.CENTER);
        mais.setContentDescription("Mais opções");
        mais.setBackground(new RippleDrawable(ColorStateList.valueOf(TOQUE), null, null));
        mais.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { abrirMenu(p, mais); }
        });
        l.addView(mais, new LinearLayout.LayoutParams(dp(40), dp(40)));

        l.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { abrirVideo(p); }
        });
        l.setOnLongClickListener(new View.OnLongClickListener() {
            public boolean onLongClick(View v) { abrirMenu(p, mais); return true; }
        });
        p.linha = l;
        return l;
    }

    void abrirMenu(final Pedido p, View ancora) {
        PopupMenu menu = new PopupMenu(this, ancora);
        final Menu m = menu.getMenu();
        if (p.arquivo != null) {
            m.add(0, 1, 0, "Compartilhar");
            m.add(0, 2, 1, "Apagar do celular");
        }
        if ((p.comErro || p.faltaram > 0) && Instagram.ehLinkDeVideo(p.link)) {
            m.add(0, 3, 0, "Tentar de novo");
        }
        if (p.comErro) m.add(0, 6, 4, "Copiar detalhes do erro");
        if (p.arquivo == null && !p.baixando && p != atual && !fila.contains(p)) {
            m.add(0, 4, 2, "Tirar da lista");
        }
        if (p.link != null) m.add(0, 5, 3, "Copiar link");
        if (m.size() == 0) return;
        menu.setOnMenuItemClickListener(new PopupMenu.OnMenuItemClickListener() {
            public boolean onMenuItemClick(MenuItem item) {
                switch (item.getItemId()) {
                    case 1: compartilhar(p); break;
                    case 2: confirmarApagar(p); break;
                    case 3: tentarDeNovo(p); break;
                    case 4: removerLinha(p); break;
                    case 5: copiarLink(p); break;
                    case 6: copiarDetalhes(p); break;
                }
                return true;
            }
        });
        menu.show();
    }

    // ------------------------------------------------------------------ posts já salvos

    /** Um arquivo que o app salvou na galeria. */
    static class Salvo {
        Uri uri;
        String nome = "", mime = "";
        long bytes, data, duracao;
        int largura, altura;
    }

    /** Lê os arquivos de uma pasta do app na galeria (vídeos ou fotos). */
    List<Salvo> lerPasta(Uri colecao, String pasta, boolean video) {
        List<Salvo> lidos = new ArrayList<>();
        List<String> col = new ArrayList<>();
        col.add(MediaStore.MediaColumns._ID);
        col.add(MediaStore.MediaColumns.DISPLAY_NAME);
        col.add(MediaStore.MediaColumns.SIZE);
        col.add(MediaStore.MediaColumns.WIDTH);
        col.add(MediaStore.MediaColumns.HEIGHT);
        col.add(MediaStore.MediaColumns.DATE_ADDED);
        col.add(MediaStore.MediaColumns.MIME_TYPE);
        if (video) col.add(MediaStore.Video.Media.DURATION);
        try (Cursor c = getContentResolver().query(colecao, col.toArray(new String[0]),
                MediaStore.MediaColumns.RELATIVE_PATH + " LIKE ? AND " + MediaStore.MediaColumns.IS_PENDING + "=0",
                new String[]{pasta + "%"}, null)) {
            while (c != null && c.moveToNext()) {
                Salvo a = new Salvo();
                a.uri = ContentUris.withAppendedId(colecao, c.getLong(0));
                a.nome = c.getString(1) == null ? "" : c.getString(1);
                a.bytes = c.getLong(2);
                a.largura = c.getInt(3);
                a.altura = c.getInt(4);
                a.data = c.getLong(5);
                a.mime = c.getString(6) == null ? (video ? "video/mp4" : "image/jpeg") : c.getString(6);
                if (video) a.duracao = c.getLong(7);
                lidos.add(a);
            }
        } catch (Exception ignorado) {
            // sem acesso à galeria: fica sem esses
        }
        return lidos;
    }

    /** Mostra na lista os posts que o app já salvou na galeria (um carrossel vira uma linha só). */
    void carregarSalvos() {
        new Thread(new Runnable() {
            public void run() {
                List<Salvo> todos = lerPasta(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, Instagram.PASTA_VIDEOS, true);
                todos.addAll(lerPasta(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, Instagram.PASTA_FOTOS, false));
                // Junta pelo código do post; dentro do post, na ordem do carrossel.
                final Map<String, List<Salvo>> grupos = new java.util.LinkedHashMap<>();
                final Map<String, Long> recente = new HashMap<>();
                for (Salvo a : todos) {
                    Matcher m = Instagram.NOME_SALVO.matcher(a.nome);
                    String chave = m.matches() ? m.group(3) : "arquivo:" + a.uri;
                    if (!grupos.containsKey(chave)) grupos.put(chave, new ArrayList<Salvo>());
                    grupos.get(chave).add(a);
                    recente.put(chave, Math.max(a.data, recente.containsKey(chave) ? recente.get(chave) : 0L));
                }
                final List<String> ordem = new ArrayList<>(grupos.keySet());
                java.util.Collections.sort(ordem, new java.util.Comparator<String>() {
                    public int compare(String x, String y) { return Long.compare(recente.get(y), recente.get(x)); }
                });
                h.post(new Runnable() {
                    public void run() {
                        for (String chave : ordem) {
                            List<Salvo> post = grupos.get(chave);
                            java.util.Collections.sort(post, new java.util.Comparator<Salvo>() {
                                public int compare(Salvo x, Salvo y) { return Integer.compare(posicao(x), posicao(y)); }
                            });
                            Pedido p = new Pedido();
                            String titulo = post.get(0).nome.replaceAll("\\.\\w+$", "");
                            Matcher m = Instagram.NOME_SALVO.matcher(post.get(0).nome);
                            if (m.matches()) {
                                p.autor = "instagram".equals(m.group(1)) ? "" : m.group(1);
                                titulo = m.group(2) != null ? m.group(2)
                                        : (p.autor.isEmpty() ? "Post do Instagram" : p.autor);
                                p.link = Instagram.linkDoCodigo(m.group(3));
                            }
                            for (Salvo a : post) {
                                p.arquivos.add(a.uri);
                                p.mimes.add(a.mime);
                                p.bytes += a.bytes;
                            }
                            p.arquivo = p.arquivos.get(0);
                            p.qualidade = qualidade(post.get(0).largura, post.get(0).altura);
                            View v = linha(p);
                            lista.addView(v);
                            itens.add(p);
                            p.titulo.setText(titulo);
                            mostrarPronto(p, post.size() == 1 ? post.get(0).duracao : -1);
                            carregarMiniatura(p);
                        }
                        atualizarContagem();
                    }
                });
            }
        }).start();
    }

    static int posicao(Salvo a) {
        Matcher m = Instagram.NOME_SALVO.matcher(a.nome);
        return m.matches() && m.group(4) != null ? Integer.parseInt(m.group(4)) : 0;
    }

    // ------------------------------------------------------------------ receber links

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        receberIntent(intent);
    }

    void receberIntent(Intent intent) {
        if (intent == null || !Intent.ACTION_SEND.equals(intent.getAction())) return;
        String texto = intent.getStringExtra(Intent.EXTRA_TEXT);
        if (texto == null) texto = intent.getStringExtra(Intent.EXTRA_SUBJECT);
        if (texto == null || acharLinks(texto).isEmpty()) {
            Toast.makeText(this, "Não achei um link do Instagram no que foi compartilhado.",
                    Toast.LENGTH_LONG).show();
            return;
        }
        lembrarClipe(texto); // se o mesmo link também estiver copiado, não baixa duas vezes
        receberTexto(texto, false);
    }

    @Override
    public void onWindowFocusChanged(boolean foco) {
        super.onWindowFocusChanged(foco);
        // No Android 10+ só dá para ler a área de transferência com o app em foco.
        if (foco) olharAreaDeTransferencia();
    }

    void olharAreaDeTransferencia() {
        String texto = lerAreaDeTransferencia();
        if (texto.isEmpty() || texto.equals(prefs.getString("ultimo_clipe", ""))) return;
        lembrarClipe(texto);
        receberTexto(texto, true);
    }

    void lembrarClipe(String texto) {
        prefs.edit().putString("ultimo_clipe", texto).apply();
    }

    void colarEBaixar() {
        String texto = lerAreaDeTransferencia();
        if (acharLinks(texto).isEmpty()) {
            Toast.makeText(this, "Nenhum link do Instagram copiado. No Instagram: Compartilhar > "
                    + "Copiar link.", Toast.LENGTH_LONG).show();
            return;
        }
        lembrarClipe(texto);
        if (receberTexto(texto, false) == 0) {
            Toast.makeText(this, "Esse post já está na lista.", Toast.LENGTH_SHORT).show();
        }
    }

    void pegarDoCampo(boolean avisar) {
        String texto = campo.getText().toString();
        if (!acharLinks(texto).isEmpty()) {
            campo.setText("");
            receberTexto(texto, false);
        } else if (avisar && !texto.trim().isEmpty()) {
            Toast.makeText(this, "Isso não parece um link do Instagram.", Toast.LENGTH_SHORT).show();
        }
    }

    /** Põe na fila os links de vídeo do texto. Devolve quantos entraram. */
    int receberTexto(String texto, boolean soVideos) {
        int novos = 0;
        for (String link : acharLinks(texto)) {
            if (!Instagram.ehLinkDeVideo(link)) {
                if (!soVideos) {
                    Pedido p = novaLinha(link);
                    erro(p, "Não é link de vídeo (perfil ou stories). Use o link de um Reel ou post.");
                }
                continue;
            }
            String chave = Instagram.chave(link);
            if (!pedidos.add(chave)) continue;
            Pedido p = novaLinha(link);
            p.chave = chave;
            fila.add(p);
            situacao(p, "Na fila", CINZA);
            novos++;
        }
        processarFila();
        return novos;
    }

    Pedido novaLinha(String link) {
        Pedido p = new Pedido();
        p.link = link;
        lista.addView(linha(p), 0);
        itens.add(0, p);
        atualizarContagem();
        return p;
    }

    void tentarDeNovo(Pedido p) {
        removerLinha(p);
        receberTexto(p.link, false);
    }

    void removerLinha(Pedido p) {
        lista.removeView(p.linha);
        itens.remove(p);
        atualizarContagem();
    }

    void atualizarContagem() {
        int n = 0;
        for (Pedido p : itens) if (p.arquivo != null) n++;
        contagem.setText(n == 0 ? "" : n == 1 ? "1 post" : n + " posts");
        vazio.setVisibility(itens.isEmpty() ? View.VISIBLE : View.GONE);
    }

    static List<String> acharLinks(String texto) {
        List<String> links = new ArrayList<>();
        if (texto == null) return links;
        Matcher m = Instagram.LINK_QUALQUER.matcher(texto);
        while (m.find()) {
            String link = m.group().replaceAll("[.,;:!?)\\]}]+$", "");
            if (!links.contains(link)) links.add(link);
        }
        return links;
    }

    String lerAreaDeTransferencia() {
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            ClipData clip = cm == null ? null : cm.getPrimaryClip();
            if (clip == null || clip.getItemCount() == 0) return "";
            CharSequence t = clip.getItemAt(0).coerceToText(this);
            return t == null ? "" : t.toString();
        } catch (Exception e) {
            return "";
        }
    }

    // ------------------------------------------------------------------ achar o vídeo na página

    void processarFila() {
        if (atual != null || fila.isEmpty()) return;
        atual = fila.poll();
        atual.inicio = SystemClock.uptimeMillis();
        synchronized (atual.rede) { atual.rede.clear(); }
        atual.respostas.clear();
        atual.diag = null;
        naPagina = atual;
        situacao(atual, "Abrindo o post...", CINZA);
        atual.barra.setVisibility(View.VISIBLE);
        atual.barra.setIndeterminate(true);
        web.loadUrl(Instagram.paginaParaAbrir(atual.link));
        h.removeCallbacks(procurar);
        h.postDelayed(procurar, 2000);
    }

    final Runnable procurar = new Runnable() {
        public void run() {
            final Pedido p = atual;
            if (p == null || p.baixando) return;
            web.evaluateJavascript(scriptDe(p), new ValueCallback<String>() {
                public void onReceiveValue(String valor) { tratar(p, valor); }
            });
        }
    };

    /** O script, dentro de uma função que devolve o resultado como texto JSON. */
    String scriptDe(Pedido p) {
        String chamada = "extrair(document, location, " + JSONObject.quote(Instagram.codigo(p.link)) + ")";
        return "(function(){\n" + script + "\nreturn JSON.stringify(" + chamada + ");\n})()";
    }

    void tratar(Pedido p, String valor) {
        if (p != atual || p.baixando) return;
        JSONObject r = null;
        try {
            Object o = new JSONTokener(valor == null ? "null" : valor).nextValue();
            if (o instanceof String) {
                Object dentro = new JSONTokener((String) o).nextValue();
                if (dentro instanceof JSONObject) r = (JSONObject) dentro;
            }
        } catch (Exception ignorado) {
            // página ainda montando
        }

        String url = web.getUrl() == null ? "" : web.getUrl();
        p.paginaFinal = url;
        if (r != null && r.optJSONObject("diag") != null) p.diag = r.optJSONObject("diag");
        if (r != null && r.has("erro")) {
            String e = r.optString("erro");
            if ("login".equals(e)) terminarComErro(p, logadoNoInstagram()
                    ? "O Instagram pediu para entrar de novo. Use o menu ⋮ > Entrar no Instagram e tente de novo."
                    : MSG_LOGIN);
            else terminarComErro(p, "Não consegui baixar esse post (" + e + ").");
            return;
        }
        if (r != null && tamanho(r, "itens") > 0) {
            esconderPagina();
            comecarDownload(p, r, url);
            return;
        }

        long passou = SystemClock.uptimeMillis() - p.inicio;
        if (semDados(p, passou)) return;
        if (passou > DESISTIR_APOS) {
            terminarComErro(p, "Não consegui achar o post nessa página. Tente de novo mais tarde.");
            return;
        }
        if (passou > MOSTRAR_PAGINA_APOS && !p.paginaVisivel) {
            p.paginaVisivel = true;
            mostrarPagina("O post está demorando. Se o Instagram mostrar uma verificação "
                    + "ou um botão aqui embaixo, resolva que o download continua sozinho.");
        }
        h.postDelayed(procurar, 1000);
    }

    /**
     * Quando o script ainda não achou o vídeo nos dados da página. Plano C: usa
     * um .mp4 inteiro (com som) que a página tenha baixado. Sem isso, depois de um tempo,
     * explica o que falta (login, ou vídeo e som separados) em vez de esperar 2 minutos.
     * Devolve true se já resolveu o pedido.
     */
    boolean semDados(Pedido p, long passou) {
        List<String> inteiros = new ArrayList<>();
        int pedacos = 0;
        synchronized (p.rede) {
            for (String u : p.rede) {
                String limpo = Instagram.semPedaco(u);
                if ("inteiro".equals(Instagram.tipoDaRede(u))) {
                    if (!inteiros.contains(limpo)) inteiros.add(limpo);
                } else {
                    pedacos++;
                }
            }
        }
        if (passou > PLANO_C_APOS && !inteiros.isEmpty()) {
            try {
                JSONObject item = new JSONObject();
                item.put("tipo", "video");
                item.put("urls", new JSONArray(inteiros));
                JSONObject r = new JSONObject();
                r.put("id", Instagram.codigo(p.link));
                r.put("itens", new JSONArray().put(item));
                esconderPagina();
                comecarDownload(p, r, p.paginaFinal);
            } catch (Exception e) {
                terminarComErro(p, "Não consegui baixar o vídeo: " + e.getMessage());
            }
            return true;
        }
        if (passou <= MOSTRAR_PAGINA_APOS || p.paginaVisivel) return false;
        boolean logado = logadoNoInstagram();
        boolean pedeLogin = p.diag != null && p.diag.optBoolean("pedeLogin");
        if (!logado && (pedeLogin || pedacos == 0)) {
            terminarComErro(p, MSG_LOGIN);
            return true;
        }
        if (p.diag != null && p.diag.optBoolean("indisponivel")) {
            terminarComErro(p, "O Instagram diz que esse post não está disponível: pode ter sido apagado "
                    + "ou ser de uma conta privada.");
            return true;
        }
        if (pedacos > 0) {
            terminarComErro(p, "Só achei o vídeo com imagem e som separados, e esta versão do app ainda "
                    + "não junta os dois. Toque em ⋮ > Copiar detalhes do erro e mande na conversa.");
            return true;
        }
        return false; // logado e sem pistas: mostra a página para a pessoa ver o que houve
    }

    void mostrarPagina(String aviso) {
        avisoPagina.setText(aviso);
        avisoPagina.setVisibility(View.VISIBLE);
        web.getLayoutParams().height = dp(380);
        web.requestLayout();
    }

    void esconderPagina() {
        avisoPagina.setVisibility(View.GONE);
        web.getLayoutParams().height = 1;
        web.requestLayout();
    }

    void terminarComErro(Pedido p, String msg) {
        p.erroMsg = msg;
        p.procurouMs = SystemClock.uptimeMillis() - p.inicio;
        h.removeCallbacks(procurar);
        esconderPagina();
        pedidos.remove(p.chave); // deixa tentar de novo
        erro(p, msg);
        proximo();
    }

    void proximo() {
        atual = null;
        naPagina = null;
        web.stopLoading();
        web.loadUrl("about:blank");
        processarFila();
    }

    // ------------------------------------------------------------------ baixar

    /** Um item do post para baixar: tipo, endereços (do melhor para o pior) e posição. */
    static class Tarefa {
        boolean foto;
        int numero;                                          // 0 = post de um item só
        final List<String> urls = new ArrayList<>();
        final List<String> cookies = new ArrayList<>();
    }

    void comecarDownload(final Pedido p, JSONObject r, final String pagina) {
        p.baixando = true;
        p.procurouMs = SystemClock.uptimeMillis() - p.inicio;
        h.removeCallbacks(procurar);

        final List<Tarefa> tarefas = new ArrayList<>();
        JSONArray lista = r.optJSONArray("itens");
        CookieManager cm = CookieManager.getInstance();
        for (int i = 0; lista != null && i < lista.length(); i++) {
            JSONObject it = lista.optJSONObject(i);
            JSONArray urls = it == null ? null : it.optJSONArray("urls");
            if (urls == null || urls.length() == 0) continue;
            Tarefa t = new Tarefa();
            t.foto = "foto".equals(it.optString("tipo"));
            t.numero = lista.length() > 1 ? i + 1 : 0;
            for (int j = 0; j < urls.length(); j++) {
                t.urls.add(urls.optString(j));
                t.cookies.add(cm.getCookie(urls.optString(j)));
            }
            tarefas.add(t);
        }
        JSONObject primeiro = lista == null ? null : lista.optJSONObject(0);

        final String agente = web.getSettings().getUserAgentString();
        final String id = r.optString("id");
        final String autor = r.optString("autor");
        final String legenda = r.optString("titulo");
        p.autor = autor.replaceAll("[^\\w.-]+", "");
        p.qualidade = primeiro == null ? "" : qualidade(primeiro.optInt("largura"), primeiro.optInt("altura"));
        String desc = legenda.trim();
        p.titulo.setText(desc.isEmpty() ? "Post do Instagram" : desc);
        carregarCapa(p, r.optString("capa"), agente, pagina);

        // A página já fez o trabalho dela; libera o WebView para o próximo da fila.
        atual = null;
        naPagina = null;
        web.loadUrl("about:blank");

        situacao(p, "Baixando" + (tarefas.size() > 1 ? " " + tarefas.size() + " itens" : "")
                + (p.qualidade.isEmpty() ? "" : " · " + p.qualidade), CINZA);
        new Thread(new Runnable() {
            public void run() {
                final List<Salvo> salvos = new ArrayList<>();
                int jaTinha = 0;
                String falha = "não consegui baixar o arquivo.";
                for (int k = 0; k < tarefas.size(); k++) {
                    Tarefa t = tarefas.get(k);
                    p.parte = tarefas.size() > 1 ? (k + 1) + " de " + tarefas.size() + " · " : "";
                    Salvo existente = id.isEmpty() ? null : acharJaBaixado(id, t.numero);
                    if (existente != null) {
                        salvos.add(existente);
                        jaTinha++;
                        continue;
                    }
                    for (int i = 0; i < t.urls.size(); i++) {
                        try {
                            Salvo s = baixarArquivo(p, t.urls.get(i), t.cookies.get(i), agente, pagina,
                                    autor, legenda, id, t.numero, t.foto);
                            if (s != null) {
                                salvos.add(s);
                                break;
                            }
                        } catch (IOException e) {
                            anotarResposta(p, e.getClass().getSimpleName());
                            falha = "sem conexão com o Instagram. Confira a internet.";
                        } catch (Exception e) {
                            anotarResposta(p, e.getClass().getSimpleName());
                            falha = "não consegui salvar na galeria.";
                        }
                    }
                }
                p.parte = "";
                final int faltaram = tarefas.size() - salvos.size();
                final boolean tudoJaTinha = !salvos.isEmpty() && jaTinha == salvos.size();
                final long duracao = salvos.size() == 1 && salvos.get(0).mime.startsWith("video/")
                        ? lerDuracao(salvos.get(0).uri) : -1;
                final String msg = falha;
                h.post(new Runnable() {
                    public void run() {
                        p.baixando = false;
                        if (salvos.isEmpty()) {
                            pedidos.remove(p.chave);
                            p.erroMsg = "Erro: " + msg;
                            erro(p, "Erro: " + msg);
                            return;
                        }
                        p.arquivos.clear();
                        p.mimes.clear();
                        p.bytes = 0;
                        for (Salvo s : salvos) {
                            p.arquivos.add(s.uri);
                            p.mimes.add(s.mime);
                            p.bytes += s.bytes;
                        }
                        p.arquivo = p.arquivos.get(0);
                        p.faltaram = faltaram;
                        if (faltaram > 0) pedidos.remove(p.chave); // deixa tentar de novo
                        // O mesmo post já estava na lista (de antes): fica só esta linha, no topo.
                        for (Pedido outro : new ArrayList<>(itens)) {
                            if (outro == p) continue;
                            for (Uri u : outro.arquivos) {
                                if (p.arquivos.contains(u)) { removerLinha(outro); break; }
                            }
                        }
                        mostrarPronto(p, duracao);
                        if (!p.temCapa) carregarMiniatura(p);
                        atualizarContagem();
                        String oQue = Instagram.resumo(contar(p, true), contar(p, false));
                        Toast.makeText(MainActivity.this, tudoJaTinha ? "Esse post já estava salvo"
                                : oQue + (p.arquivos.size() > 1 ? " salvos" : oQue.equals("Foto") ? " salva" : " salvo")
                                + " na galeria", Toast.LENGTH_SHORT).show();
                    }
                });
                fimDoDownload();
            }
        }).start();
        processarFila();
    }

    static int contar(Pedido p, boolean fotos) {
        int n = 0;
        for (String m : p.mimes) if (m.startsWith("image/") == fotos) n++;
        return n;
    }

    void fimDoDownload() {
        h.post(new Runnable() { public void run() { processarFila(); } });
    }

    /**
     * Baixa de um endereço direto para a galeria: vídeo em Movies/Instagram, foto em
     * Pictures/Instagram. Devolve null se esse endereço não serviu.
     */
    Salvo baixarArquivo(final Pedido p, String endereco, String cookie, String agente, String pagina,
                        String autor, String legenda, String id, int numero, boolean foto) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(endereco).openConnection();
        c.setConnectTimeout(20_000);
        c.setReadTimeout(30_000);
        c.setInstanceFollowRedirects(true);
        c.setRequestProperty("User-Agent", agente);
        c.setRequestProperty("Referer", pagina.isEmpty() ? Instagram.REFERER : pagina);
        c.setRequestProperty("Accept", foto ? "image/jpeg,image/*;q=0.8" : "*/*");
        if (cookie != null && !cookie.isEmpty()) c.setRequestProperty("Cookie", cookie);
        try {
            int codigo = c.getResponseCode();
            String tipo = String.valueOf(c.getContentType()).toLowerCase(Locale.ROOT);
            final long total = c.getContentLengthLong();
            anotarResposta(p, codigo + " " + tipo + (total > 0 ? " " + megas(total) : ""));
            if (codigo / 100 != 2 || tipo.startsWith("text/") || tipo.contains("json")) return null;
            if (foto ? tipo.startsWith("video/") : tipo.startsWith("image/")) return null;

            String ext = Instagram.extensao(tipo, endereco, foto);
            String mime = Instagram.mime(ext);
            Uri colecao = foto ? MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                    : MediaStore.Video.Media.EXTERNAL_CONTENT_URI;
            ContentResolver cr = getContentResolver();
            ContentValues v = new ContentValues();
            v.put(MediaStore.MediaColumns.DISPLAY_NAME, Instagram.nomeDoArquivo(autor, legenda, id, numero, ext));
            v.put(MediaStore.MediaColumns.MIME_TYPE, mime);
            v.put(MediaStore.MediaColumns.RELATIVE_PATH, foto ? Instagram.PASTA_FOTOS : Instagram.PASTA_VIDEOS);
            v.put(MediaStore.MediaColumns.IS_PENDING, 1);
            Uri uri = cr.insert(colecao, v);
            if (uri == null) throw new IllegalStateException("galeria recusou o arquivo");

            long feito = 0;
            boolean ok = false;
            try (InputStream in = c.getInputStream(); OutputStream out = cr.openOutputStream(uri)) {
                byte[] buf = new byte[64 * 1024];
                long ultimoAviso = 0;
                int n;
                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n);
                    feito += n;
                    long agora = SystemClock.uptimeMillis();
                    if (agora - ultimoAviso > 250) {
                        ultimoAviso = agora;
                        final long f = feito;
                        h.post(new Runnable() { public void run() { andamento(p, f, total); } });
                    }
                }
                ok = feito > (foto ? 1_000 : 20_000) && (total <= 0 || feito >= total);
            } finally {
                if (ok) {
                    ContentValues fim = new ContentValues();
                    fim.put(MediaStore.MediaColumns.IS_PENDING, 0);
                    cr.update(uri, fim, null, null);
                } else {
                    cr.delete(uri, null, null);
                }
            }
            if (!ok) {
                anotarResposta(p, "incompleto: " + megas(feito));
                return null;
            }
            Salvo s = new Salvo();
            s.uri = uri;
            s.mime = mime;
            s.bytes = feito;
            return s;
        } finally {
            c.disconnect();
        }
    }

    static void anotarResposta(Pedido p, String texto) {
        synchronized (p.respostas) {
            if (p.respostas.size() < 12) p.respostas.add(texto);
        }
    }

    long lerDuracao(Uri uri) {
        MediaMetadataRetriever m = new MediaMetadataRetriever();
        try {
            m.setDataSource(this, uri);
            String d = m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            return d == null ? -1 : Long.parseLong(d);
        } catch (Exception e) {
            return -1;
        } finally {
            try { m.release(); } catch (Exception ignorado) { /* nada */ }
        }
    }

    /** Capa do vídeo, vinda da página, enquanto ele baixa. */
    void carregarCapa(final Pedido p, final String endereco, final String agente, final String pagina) {
        if (endereco == null || !endereco.startsWith("http")) return;
        final String cookie = CookieManager.getInstance().getCookie(endereco);
        new Thread(new Runnable() {
            public void run() {
                HttpURLConnection c = null;
                try {
                    c = (HttpURLConnection) new URL(endereco).openConnection();
                    c.setConnectTimeout(15_000);
                    c.setReadTimeout(15_000);
                    c.setRequestProperty("User-Agent", agente);
                    c.setRequestProperty("Referer", pagina.isEmpty() ? Instagram.REFERER : pagina);
                    if (cookie != null && !cookie.isEmpty()) c.setRequestProperty("Cookie", cookie);
                    if (c.getResponseCode() / 100 != 2) return;
                    Bitmap b;
                    try (InputStream in = c.getInputStream()) {
                        b = BitmapFactory.decodeStream(in);
                    }
                    mostrarCapa(p, b);
                } catch (Exception ignorado) {
                    // sem capa: depois do download a miniatura vem do próprio arquivo
                } finally {
                    if (c != null) c.disconnect();
                }
            }
        }).start();
    }

    /** Miniatura tirada do vídeo salvo (sem internet). */
    void carregarMiniatura(final Pedido p) {
        if (p.arquivo == null) return;
        new Thread(new Runnable() {
            public void run() {
                try {
                    mostrarCapa(p, getContentResolver().loadThumbnail(p.arquivo, new Size(288, 512), null));
                } catch (Exception ignorado) {
                    // fica o fundo cinza
                }
            }
        }).start();
    }

    void mostrarCapa(final Pedido p, Bitmap b) {
        if (b == null) return;
        if (b.getWidth() > 360) {
            b = Bitmap.createScaledBitmap(b, 360, Math.max(1, b.getHeight() * 360 / b.getWidth()), true);
        }
        final Bitmap img = b;
        h.post(new Runnable() {
            public void run() {
                p.temCapa = true;
                p.capa.setImageBitmap(img);
            }
        });
    }

    /** O item já está na galeria? Procura "[codigo].ext" ou "[codigo] N.ext" nas duas pastas. */
    Salvo acharJaBaixado(String id, int numero) {
        // "_" é curinga no LIKE e aparece nos códigos do Instagram: vai escapado.
        String seguro = id.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        String padrao = "%[" + seguro + "]" + (numero > 0 ? " " + numero : "") + ".%";
        Uri[] colecoes = {MediaStore.Video.Media.EXTERNAL_CONTENT_URI, MediaStore.Images.Media.EXTERNAL_CONTENT_URI};
        String[] col = {MediaStore.MediaColumns._ID, MediaStore.MediaColumns.MIME_TYPE, MediaStore.MediaColumns.SIZE};
        for (Uri colecao : colecoes) {
            try (Cursor cur = getContentResolver().query(colecao, col,
                    MediaStore.MediaColumns.DISPLAY_NAME + " LIKE ? ESCAPE '\\' AND "
                            + MediaStore.MediaColumns.IS_PENDING + "=0",
                    new String[]{padrao}, null)) {
                if (cur != null && cur.moveToFirst()) {
                    Salvo s = new Salvo();
                    s.uri = ContentUris.withAppendedId(colecao, cur.getLong(0));
                    s.mime = cur.getString(1) == null ? "" : cur.getString(1);
                    s.bytes = cur.getLong(2);
                    return s;
                }
            } catch (Exception ignorado) {
                // sem acesso: baixa de novo
            }
        }
        return null;
    }

    static int tamanho(JSONObject r, String campo) {
        JSONArray a = r.optJSONArray(campo);
        return a == null ? 0 : a.length();
    }

    static String qualidade(int largura, int altura) {
        int menor = largura > 0 && altura > 0 ? Math.min(largura, altura) : Math.max(largura, altura);
        return menor > 0 ? menor + "p" : "";
    }

    static String megas(long bytes) {
        return String.format(BR, "%.1f MB", bytes / 1048576.0);
    }

    static String tempo(long ms) {
        long s = Math.round(ms / 1000.0);
        return s >= 3600 ? String.format(Locale.ROOT, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
                : String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60);
    }

    // ------------------------------------------------------------------ estado das linhas

    void andamento(Pedido p, long feito, long total) {
        String q = p.qualidade.isEmpty() || !p.parte.isEmpty() ? "" : " · " + p.qualidade;
        if (total > 0) {
            int pct = (int) Math.min(99, feito * 100 / total);
            p.barra.setIndeterminate(false);
            p.barra.setProgress(pct);
            situacao(p, "Baixando " + p.parte + pct + "%" + q + " · " + megas(total), CINZA);
        } else {
            situacao(p, "Baixando " + p.parte + megas(feito) + q, CINZA);
        }
    }

    /**
     * Detalhes de um post salvo: "@autor · 1080p · 8,4 MB" (vídeo), "@autor · Foto · 1,2 MB"
     * ou "@autor · 3 fotos e 2 vídeos · 20 MB" (carrossel). Na miniatura: a duração do vídeo
     * ou quantos itens o carrossel tem.
     */
    void mostrarPronto(Pedido p, long duracaoMs) {
        p.comErro = false;
        p.barra.setVisibility(View.GONE);
        int fotos = contar(p, true), videos = contar(p, false);
        StringBuilder s = new StringBuilder();
        if (!p.autor.isEmpty()) s.append('@').append(p.autor);
        String tipo = fotos + videos > 1 || fotos == 1 ? Instagram.resumo(fotos, videos) : p.qualidade;
        if (!tipo.isEmpty()) s.append(s.length() > 0 ? " · " : "").append(tipo);
        if (p.bytes > 0) s.append(s.length() > 0 ? " · " : "").append(megas(p.bytes));
        if (p.faltaram > 0) {
            s.append("\nFaltou baixar ").append(p.faltaram == 1 ? "1 item" : p.faltaram + " itens")
                    .append(": ⋮ > Tentar de novo");
        }
        situacao(p, s.length() > 0 ? s.toString() : "Salvo na galeria", CINZA);
        if (fotos + videos > 1) {
            p.duracao.setText((fotos + videos) + " itens");
            p.duracao.setVisibility(View.VISIBLE);
        } else if (duracaoMs > 0) {
            p.duracao.setText(tempo(duracaoMs));
            p.duracao.setVisibility(View.VISIBLE);
        } else {
            p.duracao.setVisibility(View.GONE);
        }
    }

    void erro(Pedido p, String msg) {
        p.comErro = true;
        if (p.barra != null) p.barra.setVisibility(View.GONE);
        situacao(p, msg, ERRO);
    }

    void situacao(Pedido p, String msg, int cor) {
        p.meta.setText(msg);
        p.meta.setTextColor(cor);
    }

    // ------------------------------------------------------------------ ações do menu

    void abrirVideo(Pedido p) {
        if (p.arquivo == null) {
            if (p.comErro) abrirMenu(p, p.meta);
            return;
        }
        try {
            Intent i = new Intent(Intent.ACTION_VIEW);
            i.setDataAndType(p.arquivo, p.mimes.isEmpty() ? "video/mp4" : p.mimes.get(0));
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(i);
        } catch (Exception e) {
            Toast.makeText(this, "Abra pela galeria, na pasta Instagram.", Toast.LENGTH_LONG).show();
        }
    }

    void compartilhar(Pedido p) {
        int fotos = contar(p, true), videos = contar(p, false);
        String tipo = videos == 0 ? "image/*" : fotos == 0 ? "video/*" : "*/*";
        Intent i;
        if (p.arquivos.size() > 1) {
            i = new Intent(Intent.ACTION_SEND_MULTIPLE);
            i.putParcelableArrayListExtra(Intent.EXTRA_STREAM, new ArrayList<>(p.arquivos));
        } else {
            i = new Intent(Intent.ACTION_SEND);
            i.putExtra(Intent.EXTRA_STREAM, p.arquivo);
            if (!p.mimes.isEmpty()) tipo = p.mimes.get(0);
        }
        i.setType(tipo);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(Intent.createChooser(i, "Compartilhar"));
    }

    void copiarLink(Pedido p) {
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm == null) return;
        lembrarClipe(p.link); // para o próprio app não baixar de novo ao voltar
        cm.setPrimaryClip(ClipData.newPlainText("link", p.link));
        Toast.makeText(this, "Link copiado", Toast.LENGTH_SHORT).show();
    }

    void confirmarApagar(final Pedido p) {
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(p.arquivos.size() > 1 ? "Apagar este post?" : "Apagar do celular?")
                .setMessage(p.arquivos.size() > 1 ? "Os " + p.arquivos.size() + " itens saem da lista e da galeria do celular."
                        : "Sai da lista e da galeria do celular.")
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Apagar", new android.content.DialogInterface.OnClickListener() {
                    public void onClick(android.content.DialogInterface d, int w) { apagar(p); }
                })
                .show();
    }

    void apagar(Pedido p) {
        try {
            for (Uri u : p.arquivos) getContentResolver().delete(u, null, null);
            removerLinha(p);
            if (p.chave != null) pedidos.remove(p.chave);
        } catch (Exception e) {
            Toast.makeText(this, "Não consegui apagar. Apague pela galeria, na pasta Instagram.",
                    Toast.LENGTH_LONG).show();
        }
    }

    /**
     * Texto curto para colar na conversa quando um download dá erro: o link, onde a página
     * parou, o que o script achou e o que o servidor respondeu. Sem senha e sem cookies
     * (dos endereços de vídeo vai só o tipo, sem os parâmetros assinados).
     */
    void copiarDetalhes(Pedido p) {
        StringBuilder s = new StringBuilder("Baixar Instagram ").append(versao())
                .append(" · Android ").append(Build.VERSION.RELEASE).append(" · ").append(Build.MODEL).append('\n');
        s.append("Link: ").append(semParametros(p.link)).append('\n');
        if (!p.paginaFinal.isEmpty()) s.append("Página parou em: ").append(semParametros(p.paginaFinal)).append('\n');
        s.append("Logado no Instagram: ").append(logadoNoInstagram() ? "sim" : "não").append('\n');
        if (p.procurouMs >= 0) s.append("Tempo procurando: ").append(p.procurouMs / 1000).append(" s\n");
        s.append("Erro: ").append(p.erroMsg.isEmpty() ? String.valueOf(p.meta.getText()) : p.erroMsg).append('\n');
        s.append("Script: ").append(p.diag == null ? "não devolveu nada" : p.diag.toString()).append('\n');
        synchronized (p.rede) {
            {
                Map<String, Integer> tipos = new HashMap<>();
                for (String u : p.rede) {
                    String t = Instagram.tipoDaRede(u) + (u.contains("bytestart=") ? "(pedaço)" : "");
                    tipos.put(t, tipos.containsKey(t) ? tipos.get(t) + 1 : 1);
                }
                s.append("Rede (.mp4 vistos): ").append(p.rede.size()).append(' ').append(tipos).append('\n');
                for (int i = 0; i < Math.min(3, p.rede.size()); i++) {
                    String tag = Instagram.vencodeTag(p.rede.get(i));
                    if (!tag.isEmpty()) s.append("  vencode_tag: ").append(tag).append('\n');
                }
            }
        }
        synchronized (p.respostas) {
            if (!p.respostas.isEmpty()) s.append("Download: ").append(TextUtils.join("; ", p.respostas)).append('\n');
        }
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm == null) return;
        String texto = s.toString().trim();
        lembrarClipe(texto); // o app não tenta baixar o link que está dentro do texto
        cm.setPrimaryClip(ClipData.newPlainText("detalhes do erro", texto));
        Toast.makeText(this, "Detalhes copiados. Cole na conversa com o Claude.", Toast.LENGTH_LONG).show();
    }

    static String semParametros(String url) {
        return url == null ? "" : url.split("[?#]", 2)[0];
    }

    String versao() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "?";
        }
    }

    // ------------------------------------------------------------------ login no Instagram

    void abrirMenuTopo(View ancora) {
        PopupMenu menu = new PopupMenu(this, ancora);
        final boolean logado = logadoNoInstagram();
        menu.getMenu().add(0, 1, 0, logado ? "Entrar no Instagram (você já entrou)" : "Entrar no Instagram");
        if (logado) menu.getMenu().add(0, 2, 1, "Sair do Instagram");
        menu.setOnMenuItemClickListener(new PopupMenu.OnMenuItemClickListener() {
            public boolean onMenuItemClick(MenuItem item) {
                if (item.getItemId() == 1) entrarNoInstagram();
                else confirmarSair();
                return true;
            }
        });
        menu.show();
    }

    /** O Instagram guarda o login no cookie "sessionid". */
    static boolean logadoNoInstagram() {
        try {
            String c = CookieManager.getInstance().getCookie("https://www.instagram.com/");
            return c != null && Pattern.compile("(^|;\\s*)sessionid=[^;\\s]+").matcher(c).find();
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Abre a página oficial de login do Instagram, em tela cheia, num WebView do app. A senha
     * vai para o Instagram; o app só fica com os cookies (que o WebView guarda), e eles valem
     * para a página que procura o vídeo. Fecha sozinho quando o login dá certo.
     */
    void entrarNoInstagram() {
        final Dialog d = new Dialog(this, escuro ? android.R.style.Theme_DeviceDefault_NoActionBar
                : android.R.style.Theme_DeviceDefault_Light_NoActionBar);
        LinearLayout raiz = new LinearLayout(this);
        raiz.setOrientation(LinearLayout.VERTICAL);
        raiz.setBackgroundColor(FUNDO);

        LinearLayout topo = new LinearLayout(this);
        topo.setGravity(Gravity.CENTER_VERTICAL);
        topo.setPadding(dp(16), dp(10), dp(8), dp(6));
        TextView titulo = texto("Entrar no Instagram", 18, TEXTO);
        titulo.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        topo.addView(titulo, new LinearLayout.LayoutParams(0, WRAP, 1));
        TextView fechar = texto("Fechar", 15, TEXTO);
        fechar.setPadding(dp(12), dp(8), dp(12), dp(8));
        fechar.setBackground(new RippleDrawable(ColorStateList.valueOf(TOQUE), null, null));
        topo.addView(fechar);
        raiz.addView(topo);
        TextView aviso = texto("Esta é a página oficial do Instagram: a senha vai direto para ele. "
                + "O app só guarda o login para baixar fotos e vídeos. Pode pedir uma confirmação de "
                + "segurança no primeiro acesso.", 12, CINZA);
        aviso.setPadding(dp(16), 0, dp(16), dp(8));
        raiz.addView(aviso);

        final WebView w = new WebView(this);
        WebSettings s = w.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(w, true);
        w.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest pedido) {
                String esquema = pedido.getUrl().getScheme();
                return !"http".equals(esquema) && !"https".equals(esquema);
            }
        });
        raiz.addView(w, new LinearLayout.LayoutParams(MATCH, 0, 1));
        d.setContentView(raiz);

        // Olha de segundo em segundo: o Instagram troca de tela sem recarregar a página.
        final Runnable conferir = new Runnable() {
            public void run() {
                if (!d.isShowing()) return;
                String u = w.getUrl() == null ? "" : w.getUrl();
                boolean emLogin = u.contains("/accounts/login") || u.contains("/challenge")
                        || u.contains("/two_factor") || u.contains("/auth_platform");
                if (logadoNoInstagram() && u.contains("instagram.com") && !emLogin) d.dismiss();
                else h.postDelayed(this, 1000);
            }
        };
        fechar.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { d.dismiss(); }
        });
        d.setOnDismissListener(new android.content.DialogInterface.OnDismissListener() {
            public void onDismiss(android.content.DialogInterface x) {
                h.removeCallbacks(conferir);
                CookieManager.getInstance().flush();
                w.stopLoading();
                w.destroy();
                Toast.makeText(MainActivity.this, logadoNoInstagram()
                        ? "Pronto: você está no Instagram. Já dá para baixar os posts."
                        : "Você não entrou no Instagram.", Toast.LENGTH_LONG).show();
            }
        });
        d.show();
        w.loadUrl(Instagram.LOGIN);
        h.postDelayed(conferir, 1500);
    }

    void confirmarSair() {
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Sair do Instagram?")
                .setMessage("O app esquece o login. O que já foi baixado continua na galeria.")
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Sair", new android.content.DialogInterface.OnClickListener() {
                    public void onClick(android.content.DialogInterface d, int w) { sairDoInstagram(); }
                })
                .show();
    }

    /** Apaga os cookies do Instagram. */
    void sairDoInstagram() {
        final CookieManager cm = CookieManager.getInstance();
        String[] enderecos = {"https://www.instagram.com/", "https://instagram.com/", "https://i.instagram.com/"};
        String vencido = "=; Max-Age=0; Expires=Thu, 01 Jan 1970 00:00:00 GMT; Path=/; Secure; HttpOnly";
        for (String base : enderecos) {
            String c = cm.getCookie(base);
            if (c == null) continue;
            for (String par : c.split(";")) {
                String nome = par.split("=", 2)[0].trim();
                if (nome.isEmpty()) continue;
                cm.setCookie(base, nome + vencido + "; Domain=.instagram.com");
                cm.setCookie(base, nome + vencido);
            }
        }
        cm.flush();
        WebStorage.getInstance().deleteOrigin("https://www.instagram.com");
        if (logadoNoInstagram()) {
            // Não deu para apagar um a um: apaga todos os cookies do app.
            cm.removeAllCookies(new ValueCallback<Boolean>() {
                public void onReceiveValue(Boolean ok) {
                    cm.flush();
                    avisarSaida();
                }
            });
        } else {
            avisarSaida();
        }
    }

    void avisarSaida() {
        Toast.makeText(this, logadoNoInstagram() ? "Não consegui sair do Instagram." : "Você saiu do Instagram.",
                Toast.LENGTH_SHORT).show();
    }

    // ------------------------------------------------------------------ utilidades

    String lerAsset(String nome) {
        try (InputStream in = getAssets().open(nome)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return out.toString("UTF-8");
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    TextView texto(String s, int sp, int cor) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(cor);
        return t;
    }

    GradientDrawable forma(int tipo, int cor, int raio) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(tipo);
        g.setColor(cor);
        if (tipo == GradientDrawable.RECTANGLE) g.setCornerRadius(dp(raio));
        return g;
    }

    int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    @Override
    protected void onDestroy() {
        h.removeCallbacksAndMessages(null);
        web.destroy();
        super.onDestroy();
    }
}
