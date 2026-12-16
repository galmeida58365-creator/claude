package br.baixartiktok.app;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * O que muda de um site para o outro (TikTok e Instagram): reconhecer o link, a "chave"
 * que evita baixar o mesmo vídeo duas vezes, a pasta na galeria, o nome do arquivo e o
 * script que acha o vídeo na página. Só Java puro, para dar para testar fora do Android.
 * As regras dos links são as mesmas do programa do computador (baixar_tiktok.py).
 */
final class Site {
    static final String TIKTOK = "tiktok";
    static final String INSTAGRAM = "instagram";

    /** Qualquer endereço do TikTok ou do Instagram dentro de um texto. */
    static final Pattern LINK_QUALQUER = Pattern.compile(
            "https?://(?:[\\w-]+\\.)*(?:tiktok\\.com|instagram\\.com|instagr\\.am)/[^\\s\"'<>]+",
            Pattern.CASE_INSENSITIVE);

    /** TikTok: só links de vídeo (perfis, hashtags e músicas ficam de fora). */
    static final Pattern LINK_TIKTOK = Pattern.compile(
            "https?://(?:(?:www\\.|m\\.)?tiktok\\.com/(?:@[\\w.-]*/)?video/\\d+"
                    + "|m\\.tiktok\\.com/v/\\d+"
                    + "|(?:vm|vt)\\.tiktok\\.com/\\w+"
                    + "|(?:www\\.)?tiktok\\.com/t/\\w+)",
            Pattern.CASE_INSENSITIVE);

    /**
     * Instagram: Reels e posts (/reel/, /reels/, /p/, /tv/), com ou sem o perfil antes
     * (instagram.com/fulano/reel/...), e o encurtador instagr.am. Perfis, stories e páginas
     * de áudio ficam de fora. Grupo 1 ou 2: o tipo; grupo 3: o código do post.
     */
    static final Pattern LINK_INSTAGRAM = Pattern.compile(
            "https?://(?:(?:www\\.|m\\.)?instagram\\.com/(?:[\\w.]+/)?(reels?|p|tv)/(?!audio/)"
                    + "|(?:www\\.)?instagr\\.am/(reels?|p|tv)/)([\\w-]+)",
            Pattern.CASE_INSENSITIVE);

    private static final Pattern DOMINIO_INSTAGRAM = Pattern.compile(
            "^https?://(?:[\\w-]+\\.)*(?:instagram\\.com|instagr\\.am)/", Pattern.CASE_INSENSITIVE);

    private Site() {}

    static String doLink(String link) {
        return link != null && DOMINIO_INSTAGRAM.matcher(link).find() ? INSTAGRAM : TIKTOK;
    }

    static boolean ehInstagram(String site) {
        return INSTAGRAM.equals(site);
    }

    static boolean ehLinkDeVideo(String link) {
        return link != null
                && (LINK_TIKTOK.matcher(link).lookingAt() || LINK_INSTAGRAM.matcher(link).lookingAt());
    }

    /** Código do post do Instagram ("" se não for um link de post). */
    static String codigo(String link) {
        Matcher m = link == null ? null : LINK_INSTAGRAM.matcher(link);
        return m != null && m.lookingAt() ? m.group(3) : "";
    }

    /**
     * Mesmo vídeo com ?is_from_webapp=1, ?igsh=... etc. conta uma vez só. No Instagram vale
     * só o código do post (/reel/X, /p/X e /fulano/reel/X são o mesmo vídeo); o código
     * diferencia maiúsculas de minúsculas.
     */
    static String chave(String link) {
        String codigo = codigo(link);
        if (!codigo.isEmpty()) return "instagram:" + codigo;
        String s = link.split("[?#]", 2)[0];
        while (s.endsWith("/")) s = s.substring(0, s.length() - 1);
        return s.toLowerCase(Locale.ROOT);
    }

    /** A página que o WebView abre: no Instagram, o endereço limpo, sem ?igsh=. */
    static String paginaParaAbrir(String link) {
        Matcher m = LINK_INSTAGRAM.matcher(link);
        if (!m.lookingAt()) return link;
        String tipo = (m.group(1) != null ? m.group(1) : m.group(2)).toLowerCase(Locale.ROOT);
        if (tipo.equals("reels")) tipo = "reel";
        return "https://www.instagram.com/" + tipo + "/" + m.group(3) + "/";
    }

    /** Link para voltar ao vídeo a partir do nome do arquivo salvo. */
    static String linkDoArquivo(String site, String autor, String id) {
        if (ehInstagram(site)) return "https://www.instagram.com/reel/" + id + "/";
        return "https://www.tiktok.com/@" + (autor.isEmpty() ? "_" : autor) + "/video/" + id;
    }

    static String nome(String site) {
        return ehInstagram(site) ? "Instagram" : "TikTok";
    }

    static String pasta(String site) {
        return ehInstagram(site) ? "Movies/Instagram" : "Movies/TikTok";
    }

    static String script(String site) {
        return ehInstagram(site) ? "extrair-instagram.js" : "extrair.js";
    }

    static String referer(String site) {
        return ehInstagram(site) ? "https://www.instagram.com/" : "https://www.tiktok.com/";
    }

    /** "autor - legenda [id].mp4", o padrão que a lista sabe ler de volta. */
    static String nomeDoArquivo(String site, String autor, String titulo, String id) {
        String t = titulo.replaceAll("[\\\\/:*?\"<>|\\r\\n\\t]+", " ").replaceAll("\\s+", " ").trim();
        if (t.length() > 60) t = t.substring(0, 60).trim();
        String a = autor.replaceAll("[^\\w.-]+", "").trim();
        StringBuilder s = new StringBuilder(a.isEmpty() ? site : a);
        if (!t.isEmpty()) s.append(" - ").append(t);
        String codigo = id.replaceAll("[^\\w-]+", "");
        s.append(" [").append(codigo.isEmpty() ? String.valueOf(System.currentTimeMillis()) : codigo).append("].mp4");
        return s.toString();
    }

    // ------------------------------------------------------------------ plano C: a rede

    /** Endereço de vídeo dos servidores do Instagram que a página pediu. */
    static boolean ehVideoDaRede(String url) {
        if (url == null || !url.startsWith("https://")) return false;
        String semQuery = url.split("[?#]", 2)[0].toLowerCase(Locale.ROOT);
        String host = semQuery.substring(8).split("/", 2)[0];
        return (host.endsWith(".cdninstagram.com") || host.endsWith(".fbcdn.net")) && semQuery.endsWith(".mp4");
    }

    /** Tira bytestart e byteend: assim o endereço baixa o arquivo inteiro. */
    static String semPedaco(String url) {
        String[] partes = url.split("\\?", 2);
        if (partes.length < 2) return url;
        StringBuilder q = new StringBuilder();
        for (String par : partes[1].split("&")) {
            String nome = par.split("=", 2)[0];
            if (nome.equals("bytestart") || nome.equals("byteend")) continue;
            if (q.length() > 0) q.append('&');
            q.append(par);
        }
        return q.length() == 0 ? partes[0] : partes[0] + "?" + q;
    }

    /**
     * O que é esse endereço: "inteiro" (vídeo com som), "video" ou "som" (pedaços do DASH,
     * que vêm separados) ou "dash" (pedaço que não deu para saber). Usa o parâmetro efg,
     * um JSON em base64 que diz como o arquivo foi gerado (vencode_tag).
     */
    static String tipoDaRede(String url) {
        String tag = vencodeTag(url).toLowerCase(Locale.ROOT);
        if (tag.contains("audio")) return "som";
        if (tag.contains("progressive")) return "inteiro";
        if (tag.contains("dash")) return "video";
        return url.matches(".*[?&]byte(start|end)=.*") ? "dash" : "inteiro";
    }

    static String vencodeTag(String url) {
        Matcher m = Pattern.compile("[?&]efg=([^&#]+)").matcher(url);
        if (!m.find()) return "";
        try {
            String b64 = URLDecoder.decode(m.group(1), "UTF-8").trim();
            byte[] bytes;
            try {
                bytes = Base64.getDecoder().decode(b64);
            } catch (IllegalArgumentException e) {
                bytes = Base64.getUrlDecoder().decode(b64);
            }
            Matcher t = Pattern.compile("\"vencode_tag\"\\s*:\\s*\"([^\"]*)\"")
                    .matcher(new String(bytes, StandardCharsets.UTF_8));
            return t.find() ? t.group(1) : "";
        } catch (Exception e) {
            return "";
        }
    }
}
