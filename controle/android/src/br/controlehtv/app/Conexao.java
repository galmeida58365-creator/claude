package br.controlehtv.app;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.InterfaceAddress;
import java.net.NetworkInterface;
import java.nio.ByteBuffer;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Fala com o HTV pelo mesmo protocolo UDP do app original (com.mobile.hcontrol).
 *
 * Pacote: 1024 bytes; inteiros de 4 bytes, big-endian:
 *   [origem: 0 = celular, 1 = aparelho] [IP de quem enviou] [comando] [tecla] [meta]
 * O IP vai "ao contrário" (a | b<<8 | c<<16 | d<<24), e é para esse IP, porta 5555, que o
 * aparelho responde: por isso o celular precisa escutar na 5555 e mandar o IP certo.
 *
 * Comandos: 100 procurar (broadcast) -> 104 achei; 101 você está aí? -> 105 estou;
 * 102 apertar tecla (código Android KeyEvent; meta 1048576 = maiúscula).
 *
 * Diferente do app original, aqui uma resposta atrasada não "derruba" nada: as teclas
 * sempre são enviadas ao último aparelho conhecido, e se ele sumir (troca de IP, por
 * exemplo) a busca acontece sozinha, sem pedir nada ao usuário.
 *
 * Só usa java.*, sem lambdas (o dx do build não as aceita com minSdk 24).
 */
public final class Conexao {

    public interface Ouvinte {
        /** Chamado a cada mudança e a cada pulso (2 s). ip pode ser null. */
        void estado(boolean online, String ip, String meuIp, boolean procurando, String problema);

        void encontrada(String ip);

        void buscaTerminou(List<String> aparelhos);

        /** IP do Wi-Fi segundo o Android, usado se a lista de interfaces não ajudar. Pode devolver null. */
        Inet4Address ipDoWifi();
    }

    static final int PORTA_APARELHO = 6666;
    static final int PORTA_CELULAR = 5555;
    static final int TAMANHO = 1024;

    static final int CMD_PROCURAR = 100;
    static final int CMD_PULSO = 101;
    static final int CMD_TECLA = 102;
    static final int RESP_ACHEI = 104;
    static final int RESP_ESTOU = 105;

    public static final int META_MAIUSCULA = 1048576;
    public static final int TECLA_APAGAR = 67;

    static final long PULSO_MS = 2000;
    /** Sem resposta por este tempo: mostra "reconectando" (o app antigo desistia com 5 s). */
    static final long OFFLINE_MS = 7000;
    /** Sem resposta por este tempo: procura de novo, porque o aparelho pode ter trocado de IP. */
    static final long REBUSCA_MS = 15000;
    static final long DURACAO_BUSCA_MS = 3500;

    private final Ouvinte ouvinte;
    private final Set<String> achados = Collections.synchronizedSet(new LinkedHashSet<String>());

    private ScheduledExecutorService envio; // uma linha só: as teclas saem na ordem em que foram tocadas
    private DatagramSocket socket;
    private Thread leitor;

    private volatile String alvo;
    private volatile long ultimaResposta;
    private volatile long ultimaBusca;
    private volatile boolean procurando;
    private volatile String problema;
    private volatile Inet4Address meuIp;
    private volatile short prefixo = 24;
    private volatile InetAddress broadcastDaRede;

    public Conexao(Ouvinte ouvinte, String alvoSalvo) {
        this.ouvinte = ouvinte;
        this.alvo = vazio(alvoSalvo) ? null : alvoSalvo;
    }

    // ---------------------------------------------------------------- ciclo de vida

    public synchronized void iniciar() {
        if (envio != null) return;
        envio = Executors.newSingleThreadScheduledExecutor();
        ultimaResposta = 0;
        envio.execute(new Runnable() {
            public void run() { abrirSocket(); }
        });
        envio.scheduleWithFixedDelay(new Runnable() {
            public void run() { pulso(); }
        }, 0, PULSO_MS, TimeUnit.MILLISECONDS);
    }

    public synchronized void parar() {
        if (envio != null) {
            envio.shutdownNow();
            envio = null;
        }
        fecharSocket();
        procurando = false;
    }

    // ---------------------------------------------------------------- comandos

    public String alvo() { return alvo; }

    public boolean online() {
        return alvo != null && System.currentTimeMillis() - ultimaResposta < OFFLINE_MS;
    }

    public void conectar(final String ip) {
        if (vazio(ip)) return;
        if (!ip.equals(alvo)) ultimaResposta = 0;
        alvo = ip;
        executar(new Runnable() {
            public void run() {
                enviar(CMD_PULSO, ip, null, null);
                avisarEstado();
            }
        });
    }

    public void esquecer() {
        alvo = null;
        ultimaResposta = 0;
        avisarEstado();
    }

    /** Envia uma tecla. Devolve false se ainda não há aparelho. */
    public boolean tecla(final int codigo, final int meta) {
        final String ip = alvo;
        if (ip == null) return false;
        executar(new Runnable() {
            public void run() { enviar(CMD_TECLA, ip, codigo, meta == 0 ? null : meta); }
        });
        return true;
    }

    /** Digita um texto, letra por letra. Devolve quantos caracteres não têm tecla e foram pulados. */
    public int texto(String s) {
        final String ip = alvo;
        if (ip == null || s == null) return 0;
        final List<int[]> teclas = new ArrayList<int[]>();
        int pulados = 0;
        String simples = Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
        for (int i = 0; i < simples.length(); i++) {
            int[] t = teclaDoCaractere(simples.charAt(i));
            if (t == null) pulados++;
            else teclas.add(t);
        }
        if (!teclas.isEmpty()) {
            executar(new Runnable() {
                public void run() {
                    for (int[] t : teclas) {
                        enviar(CMD_TECLA, ip, t[0], t[1] == 0 ? null : t[1]);
                        dormir(35); // dá tempo ao aparelho de processar, sem embaralhar letras
                    }
                }
            });
        }
        return pulados;
    }

    public void apagar(final int vezes) {
        final String ip = alvo;
        if (ip == null || vezes <= 0) return;
        executar(new Runnable() {
            public void run() {
                for (int i = 0; i < vezes; i++) {
                    enviar(CMD_TECLA, ip, TECLA_APAGAR, null);
                    dormir(30);
                }
            }
        });
    }

    /** Procura aparelhos na rede: broadcast e, se ninguém responder, pergunta a cada IP da rede. */
    public void buscar() {
        if (procurando) return;
        procurando = true;
        ultimaBusca = System.currentTimeMillis();
        achados.clear();
        avisarEstado();
        executar(new Runnable() {
            public void run() {
                atualizarIpLocal();
                gritar();
            }
        });
        agendar(new Runnable() {
            public void run() { gritar(); }
        }, 400);
        agendar(new Runnable() {
            public void run() {
                if (achados.isEmpty()) varrerRede();
            }
        }, 900);
        agendar(new Runnable() {
            public void run() {
                procurando = false;
                List<String> lista;
                synchronized (achados) { lista = new ArrayList<String>(achados); }
                ouvinte.buscaTerminou(lista);
                avisarEstado();
            }
        }, DURACAO_BUSCA_MS);
    }

    // ---------------------------------------------------------------- por dentro

    private void pulso() {
        atualizarIpLocal();
        long agora = System.currentTimeMillis();
        if (socket == null || socket.isClosed()) abrirSocket();
        String ip = alvo;
        if (ip != null) enviar(CMD_PULSO, ip, null, null);

        boolean semAparelho = ip == null && agora - ultimaBusca > REBUSCA_MS;
        boolean sumiu = ip != null && agora - ultimaResposta > REBUSCA_MS && agora - ultimaBusca > REBUSCA_MS;
        if (!procurando && meuIp != null && (semAparelho || sumiu)) buscar();
        avisarEstado();
    }

    private void gritar() {
        enviar(CMD_PROCURAR, "255.255.255.255", null, null);
        InetAddress b = broadcastDaRede;
        if (b != null) enviar(CMD_PROCURAR, b.getHostAddress(), null, null);
    }

    /** Alguns roteadores bloqueiam broadcast: então manda "você está aí?" para cada IP da rede. */
    private void varrerRede() {
        Inet4Address eu = meuIp;
        if (eu == null) return;
        int p = prefixo < 22 || prefixo > 30 ? 24 : prefixo;
        int ip = paraInt(eu.getAddress());
        int mascara = p == 0 ? 0 : -1 << (32 - p);
        int rede = ip & mascara;
        int total = (1 << (32 - p)) - 2;
        for (int i = 1; i <= total && procurando; i++) {
            int host = rede + i;
            if (host == ip) continue;
            enviar(CMD_PULSO, textoIp(host), null, null);
            if (i % 32 == 0) dormir(2);
        }
    }

    private synchronized void abrirSocket() {
        if (socket != null && !socket.isClosed()) return;
        DatagramSocket s = null;
        try {
            s = new DatagramSocket(null);
            s.setReuseAddress(true);
            s.setBroadcast(true);
            s.bind(new InetSocketAddress(PORTA_CELULAR));
            problema = null;
        } catch (IOException e) {
            // Outra coisa já usa a 5555 (o app antigo aberto, por exemplo). As teclas ainda saem,
            // mas as respostas do aparelho não chegam.
            if (s != null) s.close();
            try {
                s = new DatagramSocket();
                s.setBroadcast(true);
            } catch (IOException e2) {
                s = null;
            }
            problema = "porta";
        }
        socket = s;
        if (s == null) return;
        final DatagramSocket meu = s;
        leitor = new Thread(new Runnable() {
            public void run() { ler(meu); }
        }, "htv-leitor");
        leitor.setDaemon(true);
        leitor.start();
    }

    private synchronized void fecharSocket() {
        if (socket != null) socket.close();
        socket = null;
        leitor = null;
    }

    private void ler(DatagramSocket s) {
        byte[] buf = new byte[TAMANHO];
        DatagramPacket p = new DatagramPacket(buf, buf.length);
        while (!s.isClosed()) {
            try {
                p.setLength(buf.length);
                s.receive(p);
            } catch (IOException e) {
                return;
            }
            if (p.getLength() < 12) continue;
            ByteBuffer b = ByteBuffer.wrap(buf, 0, p.getLength());
            int origem = b.getInt();
            int ipNoPacote = b.getInt();
            int cmd = b.getInt();
            if (origem != 1 || (cmd != RESP_ACHEI && cmd != RESP_ESTOU)) continue;

            String ip = p.getAddress() instanceof Inet4Address
                    ? p.getAddress().getHostAddress() : textoIpInvertido(ipNoPacote);

            if (ip.equals(alvo)) {
                boolean estavaOffline = !online();
                ultimaResposta = System.currentTimeMillis();
                if (estavaOffline) avisarEstado();
            }
            if (procurando && achados.add(ip)) {
                ouvinte.encontrada(ip);
                // Sem aparelho, ou o atual sumiu (trocou de IP): fica com o que respondeu.
                if (alvo == null || !online()) conectar(ip);
            }
        }
    }

    private void enviar(int cmd, String ip, Integer tecla, Integer meta) {
        DatagramSocket s = socket;
        if (s == null || s.isClosed()) {
            abrirSocket();
            s = socket;
            if (s == null) return;
        }
        ByteBuffer b = ByteBuffer.allocate(TAMANHO); // o resto fica zerado, como no app original
        b.putInt(0);
        Inet4Address eu = meuIp;
        b.putInt(eu == null ? -1 : paraIntInvertido(eu.getAddress()));
        b.putInt(cmd);
        if (tecla != null) b.putInt(tecla);
        if (meta != null) b.putInt(meta);
        try {
            s.send(new DatagramPacket(b.array(), TAMANHO, new InetSocketAddress(InetAddress.getByName(ip), PORTA_APARELHO)));
        } catch (IOException e) {
            // Rede caiu ou mudou: o próximo pulso tenta de novo.
        }
    }

    /** Descobre o IP do celular na rede local (Wi-Fi, cabo ou roteador do próprio celular). */
    private void atualizarIpLocal() {
        Inet4Address melhor = null;
        InterfaceAddress melhorInfo = null;
        int nota = -1;
        try {
            Enumeration<NetworkInterface> lista = NetworkInterface.getNetworkInterfaces();
            while (lista != null && lista.hasMoreElements()) {
                NetworkInterface ni = lista.nextElement();
                if (!ni.isUp() || ni.isLoopback() || ni.isVirtual() || ni.isPointToPoint()) continue;
                String nome = ni.getName() == null ? "" : ni.getName().toLowerCase();
                int n;
                if (nome.startsWith("wlan")) n = 3;
                else if (nome.startsWith("eth") || nome.startsWith("ap") || nome.startsWith("swlan")
                        || nome.startsWith("softap") || nome.startsWith("en")) n = 2;
                else if (nome.startsWith("rmnet") || nome.startsWith("ccmni") || nome.startsWith("tun")
                        || nome.startsWith("dummy") || nome.startsWith("p2p")) continue;
                else n = 1;
                for (InterfaceAddress ia : ni.getInterfaceAddresses()) {
                    InetAddress a = ia.getAddress();
                    if (!(a instanceof Inet4Address) || !a.isSiteLocalAddress()) continue;
                    if (n > nota) {
                        nota = n;
                        melhor = (Inet4Address) a;
                        melhorInfo = ia;
                    }
                }
            }
        } catch (Exception e) {
            // segue para o plano B
        }
        if (melhor == null) {
            Inet4Address wifi = ouvinte.ipDoWifi();
            if (wifi != null) {
                meuIp = wifi;
                prefixo = 24;
                broadcastDaRede = null;
            } else {
                meuIp = null;
            }
            return;
        }
        meuIp = melhor;
        prefixo = melhorInfo.getNetworkPrefixLength();
        broadcastDaRede = melhorInfo.getBroadcast();
    }

    private void avisarEstado() {
        Inet4Address eu = meuIp;
        String prob = problema;
        if (prob == null && eu == null) prob = "sem-wifi";
        ouvinte.estado(online(), alvo, eu == null ? null : eu.getHostAddress(), procurando, prob);
    }

    private void executar(Runnable r) {
        ScheduledExecutorService e = envio;
        if (e == null) return;
        try {
            e.execute(r);
        } catch (Exception ignorado) {
            // app indo para segundo plano
        }
    }

    private void agendar(Runnable r, long ms) {
        ScheduledExecutorService e = envio;
        if (e == null) return;
        try {
            e.schedule(r, ms, TimeUnit.MILLISECONDS);
        } catch (Exception ignorado) {
            // app indo para segundo plano
        }
    }

    // ---------------------------------------------------------------- teclas e IPs

    /** {código, meta} da tecla que produz o caractere, ou null se o controle não tem como digitá-lo. */
    static int[] teclaDoCaractere(char c) {
        if (c >= 'a' && c <= 'z') return new int[] {29 + (c - 'a'), 0};
        if (c >= 'A' && c <= 'Z') return new int[] {29 + (c - 'A'), META_MAIUSCULA};
        if (c >= '0' && c <= '9') return new int[] {7 + (c - '0'), 0};
        switch (c) {
            case ' ': return new int[] {62, 0};
            case '\n': return new int[] {66, 0};
            case '\t': return new int[] {61, 0};
            case ',': return new int[] {55, 0};
            case '.': return new int[] {56, 0};
            case '/': return new int[] {76, 0};
            case '@': return new int[] {77, 0};
            case '-': return new int[] {69, 0};
            case '=': return new int[] {70, 0};
            case ';': return new int[] {74, 0};
            case '\'': return new int[] {75, 0};
            case '`': return new int[] {68, 0};
            case '[': return new int[] {71, 0};
            case ']': return new int[] {72, 0};
            case '\\': return new int[] {73, 0};
            case '+': return new int[] {81, 0};
            case '*': return new int[] {17, 0};
            case '#': return new int[] {18, 0};
            default: return null;
        }
    }

    static int paraInt(byte[] a) {
        return ((a[0] & 0xff) << 24) | ((a[1] & 0xff) << 16) | ((a[2] & 0xff) << 8) | (a[3] & 0xff);
    }

    /** Do jeito que o app original grava o IP no pacote. */
    static int paraIntInvertido(byte[] a) {
        return (a[0] & 0xff) | ((a[1] & 0xff) << 8) | ((a[2] & 0xff) << 16) | ((a[3] & 0xff) << 24);
    }

    static String textoIp(int ip) {
        return ((ip >>> 24) & 0xff) + "." + ((ip >>> 16) & 0xff) + "." + ((ip >>> 8) & 0xff) + "." + (ip & 0xff);
    }

    static String textoIpInvertido(int ip) {
        return (ip & 0xff) + "." + ((ip >>> 8) & 0xff) + "." + ((ip >>> 16) & 0xff) + "." + ((ip >>> 24) & 0xff);
    }

    public static boolean ipValido(String s) {
        if (s == null) return false;
        String[] p = s.trim().split("\\.");
        if (p.length != 4) return false;
        for (String x : p) {
            if (x.isEmpty() || x.length() > 3) return false;
            for (int i = 0; i < x.length(); i++) if (!Character.isDigit(x.charAt(i))) return false;
            if (Integer.parseInt(x) > 255) return false;
        }
        return true;
    }

    private static boolean vazio(String s) { return s == null || s.trim().isEmpty(); }

    private static void dormir(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
