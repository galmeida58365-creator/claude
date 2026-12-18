package br.baixarinstagram.app;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Regras do Instagram: reconhecer o link, a "chave" que evita baixar o mesmo post duas
 * vezes, o nome e a pasta dos arquivos (vídeos e fotos) e o plano C (os .mp4 que a página
 * baixa). Só Java puro, para dar
 * para testar fora do Android. Os links seguem as mesmas regras do programa do computador
 * (baixar_instagram.py).
 */
final class Instagram {
    static final String PASTA_VIDEOS = "Movies/Instagram";
    static final String PASTA_FOTOS = "Pictures/Instagram";

    /**
     * "usuario - legenda [codigo].mp4", ou, num carrossel, "usuario - legenda [codigo] 2.jpg"
     * (o número é a posição no post). Grupos: 1 usuário, 2 legenda, 3 código, 4 posição.
     */
    static final Pattern NOME_SALVO = Pattern.compile(
            "^(.*?)(?: - (.*))? \\[([\\w-]+)\\](?: (\\d+))?\\.(\\w+)$");
    static final String REFERER = "https://www.instagram.com/";
    static final String LOGIN = "https://www.instagram.com/accounts/login/";

    /** Qualquer endereço do Instagram dentro de um texto. */
    static final Pattern LINK_QUALQUER = Pattern.compile(
            "https?://(?:[\\w-]+\\.)*(?:instagram\\.com|instagr\\.am)/[^\\s\"'<>]+", Pattern.CASE_INSENSITIVE);

    /**
     * Reels e posts (/reel/, /reels/, /p/, /tv/), com ou sem o perfil antes
     * (instagram.com/fulano/reel/...), e o encurtador instagr.am. Perfis, stories e páginas
     * de áudio ficam de fora. Grupo 1 ou 2: o tipo; grupo 3: o código do post.
     */
    static final Pattern LINK_VIDEO = Pattern.compile(
            "https?://(?:(?:www\\.|m\\.)?instagram\\.com/(?:[\\w.]+/)?(reels?|p|tv)/(?!audio/)"
                    + "|(?:www\\.)?instagr\\.am/(reels?|p|tv)/)([\\w-]+)",
            Pattern.CASE_INSENSITIVE);

    private Instagram() {}

    static boolean ehLinkDeVideo(String link) {
        return link != null && LINK_VIDEO.matcher(link).lookingAt();
    }

    /** Código do post ("" se não for um link de post). */
    static String codigo(String link) {
        Matcher m = link == null ? null : LINK_VIDEO.matcher(link);
        return m != null && m.lookingAt() ? m.group(3) : "";
    }

    /**
     * Mesmo vídeo com ?igsh=... etc. conta uma vez só: vale só o código do post (/reel/X,
     * /p/X e /fulano/reel/X são o mesmo vídeo). O código diferencia maiúsculas de minúsculas.
     */
    static String chave(String link) {
        String codigo = codigo(link);
        return codigo.isEmpty() ? link.split("[?#]", 2)[0] : codigo;
    }

    /** A página que o WebView abre: o endereço limpo, sem ?igsh=. */
    static String paginaParaAbrir(String link) {
        Matcher m = LINK_VIDEO.matcher(link);
        if (!m.lookingAt()) return link;
        String tipo = (m.group(1) != null ? m.group(1) : m.group(2)).toLowerCase(Locale.ROOT);
        if (tipo.equals("reels")) tipo = "reel";
        return "https://www.instagram.com/" + tipo + "/" + m.group(3) + "/";
    }

    /** Link para voltar ao vídeo a partir do código no nome do arquivo salvo. */
    static String linkDoCodigo(String codigo) {
        return "https://www.instagram.com/reel/" + codigo + "/";
    }

    /** O nome que a lista sabe ler de volta (veja NOME_SALVO). numero 0 = post de um item só. */
    static String nomeDoArquivo(String autor, String titulo, String id, int numero, String ext) {
        String t = titulo.replaceAll("[\\\\/:*?\"<>|\\r\\n\\t]+", " ").replaceAll("\\s+", " ").trim();
        if (t.length() > 60) t = t.substring(0, 60).trim();
        String a = autor.replaceAll("[^\\w.-]+", "").trim();
        StringBuilder s = new StringBuilder(a.isEmpty() ? "instagram" : a);
        if (!t.isEmpty()) s.append(" - ").append(t);
        String codigo = id.replaceAll("[^\\w-]+", "");
        s.append(" [").append(codigo.isEmpty() ? String.valueOf(System.currentTimeMillis()) : codigo).append(']');
        if (numero > 0) s.append(' ').append(numero);
        return s.append('.').append(ext).toString();
    }

    /** Extensão do arquivo pelo tipo que o servidor mandou (ou pelo endereço). */
    static String extensao(String tipoHttp, String url, boolean foto) {
        String t = tipoHttp == null ? "" : tipoHttp.toLowerCase(Locale.ROOT);
        if (t.startsWith("image/jpeg") || t.startsWith("image/jpg")) return "jpg";
        if (t.startsWith("image/png")) return "png";
        if (t.startsWith("image/webp")) return "webp";
        if (t.startsWith("image/heic")) return "heic";
        if (t.startsWith("image/heif")) return "heif";
        if (t.startsWith("video/")) return "mp4";
        Matcher m = Pattern.compile("\\.(jpe?g|png|webp|heic|mp4)(?:[?#]|$)").matcher(url == null ? "" : url.toLowerCase(Locale.ROOT));
        if (m.find()) return m.group(1).equals("jpeg") ? "jpg" : m.group(1);
        return foto ? "jpg" : "mp4";
    }

    static String mime(String ext) {
        switch (ext) {
            case "mp4": return "video/mp4";
            case "png": return "image/png";
            case "webp": return "image/webp";
            case "heic": return "image/heic";
            case "heif": return "image/heif";
            default: return "image/jpeg";
        }
    }

    /** Conta os tipos: "3 fotos e 2 vídeos", "1 foto", "Vídeo"... */
    static String resumo(int fotos, int videos) {
        if (fotos + videos <= 1) return fotos == 1 ? "Foto" : "Vídeo";
        String f = fotos == 0 ? "" : fotos == 1 ? "1 foto" : fotos + " fotos";
        String v = videos == 0 ? "" : videos == 1 ? "1 vídeo" : videos + " vídeos";
        return f.isEmpty() ? v : v.isEmpty() ? f : f + " e " + v;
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
