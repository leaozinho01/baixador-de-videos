package br.lucas.baixador;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Resolução de um item da fila (1.4.0): dado o endereço de um vídeo
 * (página do vídeo ou arquivo direto), acha o arquivo para baixar
 * respeitando a qualidade escolhida. YouTube usa a API interna do
 * próprio YouTube (formatos progressivos com áudio+vídeo); se o vídeo
 * pedir login, for privado ou tiver proteção, devolve erro honesto e
 * a fila continua nos próximos.
 */
class Extrator {
    static final String UA_CELULAR = "Mozilla/5.0 (Linux; Android 15; Redmi Note 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Mobile Safari/537.36";
    static final String UA_COMPUTADOR = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Safari/537.36";

    static class Resolvido {
        String url; String qualidade; boolean hls;
        Resolvido(String u, String q) {
            url = u; qualidade = q;
            hls = ehHls(u);
        }
    }

    static boolean ehArquivoVideo(String u) {
        if (u == null) return false;
        String s = u.toLowerCase(Locale.ROOT).split("[?#]")[0];
        // .mp4.m3u8 é playlist HLS, não MP4: a extensão final manda.
        return s.endsWith(".mp4") || s.endsWith(".webm") || s.endsWith(".mov")
            || s.endsWith(".m3u8") || s.endsWith(".mkv") || s.endsWith(".ts")
            || s.contains(".m3u8/") || s.contains(".mp4/") || s.contains(".webm/");
    }

    static boolean ehHls(String u) {
        if (u == null) return false;
        String s = u.toLowerCase(Locale.ROOT).split("[?#]")[0];
        return s.endsWith(".m3u8") || s.contains(".m3u8/");
    }

    static int qualidadeNumero(String url) {
        String s = url.toLowerCase(Locale.ROOT);
        for (String cand : new String[]{"2160","1440","1080","720","540","480","360","240","144"}) {
            if (s.contains(cand + "p") || s.contains(cand + "x")
                    || s.contains("_" + cand) || s.contains("-" + cand)
                    || s.contains("/" + cand + "/"))
                return Integer.parseInt(cand);
        }
        return 0;
    }

    /**
     * Escolhe entre arquivos candidatos: qualidade -1 = melhor,
     * 720/480 = até essa altura, 1 = menor arquivo/qualidade.
     */
    static Resolvido escolher(List<String> urls, int qualidade) {
        if (urls == null || urls.isEmpty()) return null;
        String melhor = null;
        int melhorQ = -1;
        for (String u : urls) {
            int q = qualidadeNumero(u);
            boolean hls = ehHls(u);
            if (qualidade == 1) {
                // Menor: prefere menor qualidade conhecida; HLS por último.
                int chave = (q == 0 ? 9999 : q) + (hls ? 100000 : 0);
                if (melhor == null || chave < melhorQ) { melhor = u; melhorQ = chave; }
            } else if (qualidade > 1 && q > qualidade) {
                continue;
            } else {
                int chave = q + (hls ? 0 : 1);
                if (melhor == null || chave > melhorQ) { melhor = u; melhorQ = chave; }
            }
        }
        if (melhor == null) return escolher(urls, -1); // nada até o teto: melhor que houver
        int q = qualidadeNumero(melhor);
        return new Resolvido(melhor, q > 0 ? q + "p" : null);
    }

    /**
     * Extrai endereços de mídia inteiros. Correção 1.4.1: a regex
     * antiga parava na primeira extensão e cortava ".m3u8" de
     * endereços como "1080p.av1.mp4.m3u8", virando "...av1.mp4";
     * o site devolvia a playlist e ela era salva como .mp4
     * corrompido. Agora o endereço vai até o fim (aspas/espaço),
     * incluindo extensão dupla e consulta.
     */
    static List<String> extrairMidias(String html, String base) {
        Map<String, String> mapa = new LinkedHashMap<>();
        String limpo = html.replace("\\/", "/").replace("&amp;", "&")
            .replace("\\u0026", "&");
        Matcher m = Pattern.compile("https?://[^\\s\"'<>\\\\]+",
            Pattern.CASE_INSENSITIVE).matcher(limpo);
        while (m.find()) {
            String u = limparEndereco(m.group());
            if (ehArquivoVideo(u) && !ehPrevia(u)) adicionar(mapa, u);
        }
        Matcher mr = Pattern.compile("[\"'](/[^\"'<>]+)[\"']").matcher(limpo);
        try {
            URL b = new URL(base);
            while (mr.find()) {
                String rel = limparEndereco(mr.group(1));
                if (ehArquivoVideo(rel) && !ehPrevia(rel)) adicionar(mapa, new URL(b, rel).toString());
            }
        } catch (Exception ignored) {}
        return new ArrayList<>(mapa.values());
    }

    static String limparEndereco(String u) {
        if (u == null) return null;
        u = u.replace("\\/", "/").replace("&amp;", "&")
            .replace("\\u0026", "&").trim();
        while (!u.isEmpty() && ")]}>,;".indexOf(u.charAt(u.length() - 1)) >= 0)
            u = u.substring(0, u.length() - 1);
        return u;
    }

    private static void adicionar(Map<String, String> mapa, String u) {
        u = limparEndereco(u);
        if (u == null) return;
        if (u.startsWith("//")) u = "https:" + u;
        if (!u.startsWith("http")) return;
        String chave = u.split("[?#]")[0].toLowerCase(Locale.ROOT);
        if (!mapa.containsKey(chave)) mapa.put(chave, u);
    }

    static HttpURLConnection abrir(String endereco, String ua, String referer)
            throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(endereco).openConnection();
        c.setRequestProperty("User-Agent", ua);
        // Cabeçalhos de navegador de verdade: sem eles alguns sites
        // (XVideos) devolvem página de verificação/login mesmo para
        // listagem grátis e liberada.
        c.setRequestProperty("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,image/avif,image/webp,*/*;q=0.8");
        c.setRequestProperty("Accept-Language", "pt-BR,pt;q=0.9,en;q=0.8,es;q=0.7");
        c.setRequestProperty("Upgrade-Insecure-Requests", "1");
        c.setRequestProperty("Sec-Fetch-Dest", "document");
        c.setRequestProperty("Sec-Fetch-Mode", "navigate");
        c.setRequestProperty("Sec-Fetch-Site", referer == null ? "none" : "same-origin");
        c.setRequestProperty("Sec-Fetch-User", "?1");
        String host = "";
        try { host = new URL(endereco).getHost().toLowerCase(Locale.ROOT); }
        catch (Exception ignored) {}
        if (host.contains("xvideos."))
            // Confirmação de maioridade/cookies do próprio site,
            // igual ao navegador depois de aceitar o aviso.
            c.setRequestProperty("Cookie",
                "age_verified=1; is_adult=1; cookie_accepted=1");
        if (referer != null) c.setRequestProperty("Referer", referer);
        c.setConnectTimeout(15000);
        c.setReadTimeout(30000);
        c.setInstanceFollowRedirects(true);
        return c;
    }

    static String lerTexto(HttpURLConnection c, int limite) throws Exception {
        StringBuilder sb = new StringBuilder();
        try (BufferedReader r = new BufferedReader(
                new InputStreamReader(c.getInputStream(), StandardCharsets.UTF_8))) {
            char[] buf = new char[8192];
            int n;
            while ((n = r.read(buf)) > 0 && sb.length() < limite)
                sb.append(buf, 0, n);
        }
        return sb.toString();
    }

    /** ID do vídeo se o endereço for do YouTube; senão null. */
    static String idYoutube(String endereco) {
        if (endereco == null) return null;
        Matcher m = Pattern.compile(
            "(?:youtube\\.com/(?:watch\\?[^#]*v=|shorts/|embed/|live/)|youtu\\.be/)([A-Za-z0-9_-]{6,20})")
            .matcher(endereco);
        return m.find() ? m.group(1) : null;
    }

    /**
     * Resolve um item: arquivo direto, YouTube ou página de vídeo.
     * Lança exceção com mensagem curta quando não dá (login/DRM/etc.).
     */
    static Resolvido resolver(String endereco, String pagina, int qualidade)
            throws Exception {
        if (endereco != null && endereco.contains("\n")) {
            // Vários arquivos do mesmo vídeo (qualidades/variantes):
            // escolhe pela qualidade pedida.
            List<String> candidatos = new ArrayList<>();
            for (String parte : endereco.split("\n"))
                if (ehArquivoVideo(parte.trim())) candidatos.add(parte.trim());
            if (!candidatos.isEmpty()) return escolher(candidatos, qualidade);
            endereco = endereco.split("\n")[0].trim();
        }
        if (ehArquivoVideo(endereco))
            return escolher(java.util.Collections.singletonList(endereco), qualidade);
        String id = idYoutube(endereco);
        if (id != null) return resolverYoutube(id, qualidade);
        Exception ultimo = null;
        for (String ua : new String[]{UA_CELULAR, UA_COMPUTADOR}) {
            try {
                HttpURLConnection c = abrir(endereco, ua, pagina);
                int codigo = c.getResponseCode();
                String tipo = c.getContentType() == null ? ""
                    : c.getContentType().toLowerCase(Locale.ROOT);
                String fim = c.getURL().toString();
                if (codigo >= 200 && codigo < 400
                        && (tipo.contains("mpegurl") || tipo.startsWith("video/")
                            || ehArquivoVideo(fim))) {
                    c.disconnect();
                    return escolher(java.util.Collections.singletonList(fim), qualidade);
                }
                if (codigo >= 400) {
                    ultimo = new Exception("HTTP " + codigo);
                    c.disconnect();
                    continue;
                }
                String html = lerTexto(c, 3_000_000);
                c.disconnect();
                List<String> midias = extrairMidias(html, fim);
                // Só arquivos deste vídeo: se a página lista vários
                // vídeos diferentes, não mistura os outros.
                if (!midias.isEmpty()) return escolher(midias, qualidade);
                ultimo = new Exception("sem arquivo");
            } catch (Exception e) { ultimo = e; }
        }
        throw ultimo != null ? ultimo : new Exception("sem arquivo");
    }

    /**
     * YouTube pela API interna (clientes oficiais Android VR/iOS):
     * formatos progressivos MP4 com áudio+vídeo juntos (360p/720p).
     * Vídeo privado, com login, restrição de idade ou proteção pode
     * não entregar formato — aí o erro é honesto e a fila segue.
     */
    static Resolvido resolverYoutube(String id, int qualidade) throws Exception {
        String[][] clientes = {
            {"ANDROID_VR", "1.60.19", "28",
             "com.google.android.apps.youtube.vr.oculus/1.60.19 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip"},
            {"IOS", "19.45.4", "5",
             "com.google.ios.youtube/19.45.4 (iPhone16,2; U; CPU iOS 18_1_0 like Mac OS X;)"},
            {"ANDROID", "19.44.38", "30",
             "com.google.android.youtube/19.44.38 (Linux; U; Android 14) gzip"},
        };
        Exception ultimo = null;
        for (String[] cli : clientes) {
            try {
                String corpo = "{\"context\":{\"client\":{"
                    + "\"clientName\":\"" + cli[0] + "\","
                    + "\"clientVersion\":\"" + cli[1] + "\","
                    + "\"hl\":\"pt\",\"gl\":\"BR\"}},"
                    + "\"videoId\":\"" + id + "\","
                    + "\"playbackContext\":{\"contentPlaybackContext\":"
                    + "{\"html5Preference\":\"HTML5_PREF_WANTS\"}},"
                    + "\"racyCheckOk\":true,\"contentCheckOk\":true}";
                HttpURLConnection c = (HttpURLConnection) new URL(
                    "https://www.youtube.com/youtubei/v1/player?prettyPrint=false")
                    .openConnection();
                c.setRequestMethod("POST");
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type", "application/json");
                c.setRequestProperty("User-Agent", cli[3]);
                c.setRequestProperty("X-YouTube-Client-Name", cli[2]);
                c.setRequestProperty("X-YouTube-Client-Version", cli[1]);
                c.setConnectTimeout(15000);
                c.setReadTimeout(30000);
                try (OutputStream out = c.getOutputStream()) {
                    out.write(corpo.getBytes(StandardCharsets.UTF_8));
                }
                int codigo = c.getResponseCode();
                if (codigo >= 400) {
                    ultimo = new Exception("YouTube HTTP " + codigo);
                    c.disconnect();
                    continue;
                }
                String json = lerTexto(c, 5_000_000);
                c.disconnect();
                Resolvido r = formatoYoutube(json, qualidade);
                if (r != null) return r;
                ultimo = new Exception("YouTube sem formato");
            } catch (Exception e) { ultimo = e; }
        }
        throw ultimo != null ? ultimo : new Exception("YouTube sem formato");
    }

    /** Acha formato progressivo (áudio+vídeo) na resposta do player. */
    static Resolvido formatoYoutube(String json, int qualidade) {
        // Só a seção "formats" (progressivos); adaptiveFormats é só
        // vídeo ou só áudio separado e ficaria sem som.
        int ini = json.indexOf("\"formats\":[");
        if (ini < 0) return null;
        int fim = json.indexOf("\"adaptiveFormats\"", ini);
        String secao = fim > ini ? json.substring(ini, fim)
            : json.substring(ini, Math.min(json.length(), ini + 200_000));
        List<String> urls = new ArrayList<>();
        Map<String, Integer> alturas = new LinkedHashMap<>();
        Matcher m = Pattern.compile(
            "\"url\":\"(https:[^\"]+)\"[^}]*?\"height\":(\\d+)").matcher(secao);
        while (m.find()) {
            String u = m.group(1).replace("\\u0026", "&").replace("\\/", "/");
            urls.add(u);
            alturas.put(u, Integer.parseInt(m.group(2)));
        }
        if (urls.isEmpty()) {
            // Altura antes da URL em alguns clientes.
            Matcher m2 = Pattern.compile(
                "\"height\":(\\d+)[^}]*?\"url\":\"(https:[^\"]+)\"").matcher(secao);
            while (m2.find()) {
                String u = m2.group(2).replace("\\u0026", "&").replace("\\/", "/");
                if (!alturas.containsKey(u)) {
                    urls.add(u);
                    alturas.put(u, Integer.parseInt(m2.group(1)));
                }
            }
        }
        if (urls.isEmpty()) return null;
        String melhor = null;
        int melhorAltura = -1;
        for (String u : urls) {
            int altura = alturas.get(u);
            if (qualidade == 1) {
                if (melhor == null || altura < melhorAltura) {
                    melhor = u; melhorAltura = altura;
                }
            } else if (qualidade > 1 && altura > qualidade) {
                continue;
            } else if (altura > melhorAltura) {
                melhor = u; melhorAltura = altura;
            }
        }
        if (melhor == null) return formatoYoutube(json, -1);
        return new Resolvido(melhor, melhorAltura + "p");
    }


    // ---------- Listagem/paginação (1.4.3) ----------
    static class ItemPagina { String url,titulo,miniatura; ItemPagina(String u,String t,String m){url=u;titulo=t;miniatura=m;} }
    static boolean ehPrevia(String u){ if(u==null)return false; String s=u.toLowerCase(Locale.ROOT); return s.contains("/preview")||s.contains("preview.")||s.contains("-preview")||s.contains("_preview")||s.contains("/trailer")||s.contains("/sample"); }
    static boolean ehPaginacao(String link){ if(link==null)return false; String s=link.toLowerCase(Locale.ROOT); return s.matches(".*[?&](page|p|pagina|offset)=\\d+.*")||s.matches(".*/(page|pagina)/\\d+/?([?#].*)?$")||s.matches(".*/\\d+/?([?#].*)?$")&& (s.contains("xhamster")||s.contains("/categories/")||s.contains("/category/")||s.contains("/search")||s.contains("/tags/")||s.contains("/users/")||s.contains("/channels/")||s.contains("/videos/")); }
    static boolean ehLinkVideoPagina(String e){ String s=e.toLowerCase(Locale.ROOT); if(ehPaginacao(e))return false; if(idYoutube(e)!=null)return true; if(ehArquivoVideo(e)&&!ehPrevia(e))return true; return s.contains("tiktok.com/@")&&s.contains("/video/")||s.contains("instagram.com/reel/")||s.matches(".*vimeo\\.com/\\d+.*")||s.contains("dailymotion.com/video/")||s.contains("/videos/")&&!s.matches(".*/videos/\\d+/?([?#].*)?$")||s.contains("/video/")||s.contains("/watch/")||s.contains("/assistir/")||s.contains("/filme/")||s.contains("watch?v=")||ehVideoXvideos(s); }
    // XVideos: vídeo é /video.<id>/<titulo>, /video-<id>/... ou
    // /video<numero>/... — sem barra depois de "video", por isso a
    // listagem (tags/injection/1) não achava nenhum vídeo e caía na
    // mensagem de login. Listagem /tags/.../1 continua paginação.
    static boolean ehVideoXvideos(String s){ return s.matches(".*xvideos\\.[a-z.]+/video[._\\-]?[a-z0-9]+(/.*)?$")&&!s.matches(".*/video[._\\-]?[a-z0-9]+/\\d+/?([?#].*)?$"); }
    private static String attr(String a,String n){ Matcher m=Pattern.compile("(?i)\\b"+n+"\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)')").matcher(a); return m.find()?(m.group(1)!=null?m.group(1):m.group(2)):null; }
    private static String decHtml(String t){ if(t==null)return null; return t.replace("&amp;","&").replace("&quot;","\"").replace("&#39;","'").replace("&lt;","<").replace("&gt;",">").replace("\\/","/").replace("\\u0026","&"); }
    private static String decJson(String t){ if(t==null)return null; String r=decHtml(t).replace("\\\"","\"").replace("\\n"," "); Matcher m=Pattern.compile("\\\\u([0-9a-fA-F]{4})").matcher(r); StringBuffer sb=new StringBuffer(); while(m.find())m.appendReplacement(sb,Matcher.quoteReplacement(String.valueOf((char)Integer.parseInt(m.group(1),16)))); m.appendTail(sb); return sb.toString(); }
    private static String campoJson(String j,String... nomes){ for(String n:nomes){ Matcher m=Pattern.compile("\""+n+"\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"").matcher(j); if(m.find()&&!m.group(1).trim().isEmpty())return decJson(m.group(1)); } return null; }
    private static String absoluto(String base,String u){ if(u==null)return null; u=decHtml(u).trim(); if(u.isEmpty()||u.startsWith("data:"))return null; try{return new URL(new URL(base),u).toString();}catch(Exception e){return null;} }
    private static void porItem(Map<String,ItemPagina> mapa,String url,String titulo,String mini,String base){ url=absoluto(base,url); if(url==null||!ehLinkVideoPagina(url))return; titulo=titulo==null?"":decHtml(titulo).replaceAll("\\s+"," ").trim(); if(titulo.length()>120)titulo=titulo.substring(0,120); if(titulo.isEmpty()||titulo.equalsIgnoreCase("preview")){ try{String path=new URL(url).getPath(); titulo=path.substring(path.lastIndexOf('/')+1).replaceAll("[-_]+"," ").trim();}catch(Exception ignored){} } mini=absoluto(base,mini); String id=idYoutube(url); if(mini==null&&id!=null)mini="https://i.ytimg.com/vi/"+id+"/hqdefault.jpg"; String chave=id!=null?"yt:"+id:url.split("#")[0].toLowerCase(Locale.ROOT); ItemPagina ex=mapa.get(chave); if(ex==null)mapa.put(chave,new ItemPagina(url,titulo,mini)); else { if((ex.titulo==null||ex.titulo.length()<4)&&titulo.length()>=4)ex.titulo=titulo; if(ex.miniatura==null)ex.miniatura=mini; } }
    static List<ItemPagina> extrairItensPagina(String html,String base){
        Map<String,ItemPagina> mapa=new LinkedHashMap<>();
        // JSON embutido (xHamster initials e similares): pageURL/title/thumbURL em qualquer ordem
        Matcher jm=Pattern.compile("\"(?:pageURL|pageUrl|videoUrl|videoURL|url)\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"").matcher(html);
        while(jm.find()&&mapa.size()<100){ String url=decJson(jm.group(1)); if(!ehLinkVideoPagina(absoluto(base,url)==null?"":absoluto(base,url)))continue; int ini=html.lastIndexOf('{',jm.start()); if(ini<0||jm.start()-ini>2000)ini=Math.max(0,jm.start()-600); int fim=html.indexOf('}',jm.end()); if(fim<0||fim-jm.end()>2000)fim=Math.min(html.length(),jm.end()+600); String jan=html.substring(ini,Math.min(html.length(),fim+1)); porItem(mapa,url,campoJson(jan,"title","name"),campoJson(jan,"thumbURL","thumbUrl","thumbnail","thumbnailUrl","imageURL","imageUrl","poster"),base); }
        // XVideos: cada vídeo vem num bloco thumb-block com a
        // miniatura (data-src) numa âncora e o título noutra.
        Matcher tb=Pattern.compile("(?is)<div\\b[^>]*class=\"[^\"]*thumb-block[^\"]*\"[^>]*>(.*?)(?=<div\\b[^>]*class=\"[^\"]*thumb-block|</body>|$)").matcher(html);
        while(tb.find()&&mapa.size()<100){ String bloco=tb.group(1); String href=null,titulo=null,mini=null; Matcher am=Pattern.compile("(?is)<a\\b([^>]*)>(.*?)</a>").matcher(bloco); while(am.find()){ String h=attr(am.group(1),"href"); if(h==null||!ehLinkVideoPagina(absoluto(base,h)==null?"":absoluto(base,h)))continue; if(href==null)href=h; String t=attr(am.group(1),"title"); if(t==null){ String txt=am.group(2).replaceAll("(?is)<[^>]+>"," ").replaceAll("\\s+"," ").trim(); if(txt.length()>=4)t=txt; } if(titulo==null&&t!=null)titulo=t; } Matcher im=Pattern.compile("(?is)<img\\b([^>]*)>").matcher(bloco); if(im.find()){ String ia=im.group(1); mini=attr(ia,"data-src"); if(mini==null)mini=attr(ia,"data-thumb"); if(mini==null)mini=attr(ia,"data-original"); if(mini==null)mini=attr(ia,"src"); if(titulo==null)titulo=attr(ia,"alt"); } if(href!=null)porItem(mapa,href,titulo,mini,base); }
        Matcher m=Pattern.compile("(?is)<a\\b([^>]*)>(.*?)</a>").matcher(html);
        while(m.find()&&mapa.size()<100){ String attrs=m.group(1),dentro=m.group(2),href=attr(attrs,"href"); if(href==null)continue; String titulo=attr(attrs,"title"); if(titulo==null)titulo=attr(attrs,"aria-label"); String mini=null; Matcher img=Pattern.compile("(?is)<(?:img|video)\\b([^>]*)>").matcher(dentro); if(img.find()){String ia=img.group(1); mini=attr(ia,"data-src"); if(mini==null)mini=attr(ia,"data-thumb"); if(mini==null)mini=attr(ia,"data-original"); if(mini==null||mini.startsWith("data:"))mini=attr(ia,"src"); if(mini==null)mini=attr(ia,"poster"); if(mini==null){String ss=attr(ia,"srcset"); if(ss==null)ss=attr(ia,"data-srcset"); if(ss!=null)mini=ss.split(",")[0].trim().split("\\s+")[0];} if(titulo==null)titulo=attr(ia,"alt");} if(mini==null){Matcher bg=Pattern.compile("(?is)background(?:-image)?\\s*:\\s*url\\(['\"]?([^'\")]+)").matcher(dentro); if(bg.find())mini=bg.group(1);} if(titulo==null||titulo.trim().isEmpty())titulo=dentro.replaceAll("(?is)<[^>]+>"," "); porItem(mapa,href,titulo,mini,base); }
        return new ArrayList<>(mapa.values());
    }

    // ---------- HLS: leitura da playlist (1.4.1) ----------

    static class Variante {
        String url; int altura; long banda; String audio;
    }

    static class Segmento {
        String url; long faixaInicio = -1; long faixaTamanho = -1;
        String chaveUrl; String metodoChave; byte[] iv; long sequencia;
    }

    static class ListaHls {
        boolean master;
        List<Variante> variantes = new ArrayList<>();
        Map<String, String> audios = new LinkedHashMap<>();
        String initUrl; long initFaixaInicio = -1; long initFaixaTamanho = -1;
        List<Segmento> segmentos = new ArrayList<>();
    }

    static boolean ehPlaylist(String texto) {
        if (texto == null) return false;
        String t = texto.replace("\uFEFF", "").trim();
        return t.startsWith("#EXTM3U");
    }

    private static String atributoHls(String linha, String nome) {
        Matcher m = Pattern.compile("(?:^|[,\\s:])" + nome
            + "=(?:\"([^\"]*)\"|([^,\\s]+))").matcher(linha);
        if (!m.find()) return null;
        return m.group(1) != null ? m.group(1) : m.group(2);
    }

    private static String resolverRelativo(String base, String rel) {
        try { return new URL(new URL(base), rel.trim()).toString(); }
        catch (Exception e) { return rel.trim(); }
    }

    static ListaHls lerHls(String texto, String base) {
        ListaHls lista = new ListaHls();
        String[] linhas = texto.split("\\r?\\n");
        Variante pendente = null;
        String chaveUrl = null, metodoChave = null;
        byte[] iv = null;
        long sequencia = 0;
        long faixaInicio = -1, faixaTamanho = -1;
        for (String bruta : linhas) {
            String linha = bruta.trim();
            if (linha.isEmpty()) continue;
            if (linha.startsWith("#EXT-X-STREAM-INF")) {
                lista.master = true;
                pendente = new Variante();
                String res = atributoHls(linha, "RESOLUTION");
                if (res != null && res.contains("x")) {
                    try { pendente.altura = Integer.parseInt(
                        res.substring(res.indexOf('x') + 1)); }
                    catch (Exception ignored) {}
                }
                String banda = atributoHls(linha, "BANDWIDTH");
                if (banda != null) {
                    try { pendente.banda = Long.parseLong(banda); }
                    catch (Exception ignored) {}
                }
                pendente.audio = atributoHls(linha, "AUDIO");
            } else if (linha.startsWith("#EXT-X-MEDIA")) {
                String tipo = atributoHls(linha, "TYPE");
                String grupo = atributoHls(linha, "GROUP-ID");
                String uri = atributoHls(linha, "URI");
                if ("AUDIO".equals(tipo) && grupo != null && uri != null)
                    lista.audios.put(grupo, resolverRelativo(base, uri));
            } else if (linha.startsWith("#EXT-X-MAP")) {
                String uri = atributoHls(linha, "URI");
                if (uri != null) lista.initUrl = resolverRelativo(base, uri);
                String faixa = atributoHls(linha, "BYTERANGE");
                long[] f = lerFaixa(faixa, 0);
                if (f != null) {
                    lista.initFaixaTamanho = f[0];
                    lista.initFaixaInicio = f[1];
                }
            } else if (linha.startsWith("#EXT-X-KEY")) {
                metodoChave = atributoHls(linha, "METHOD");
                String uri = atributoHls(linha, "URI");
                chaveUrl = uri == null ? null : resolverRelativo(base, uri);
                String ivTexto = atributoHls(linha, "IV");
                iv = ivTexto == null ? null : lerIv(ivTexto);
                if ("NONE".equals(metodoChave)) { chaveUrl = null; iv = null; }
            } else if (linha.startsWith("#EXT-X-MEDIA-SEQUENCE")) {
                try { sequencia = Long.parseLong(
                    linha.substring(linha.indexOf(':') + 1).trim()); }
                catch (Exception ignored) {}
            } else if (linha.startsWith("#EXT-X-BYTERANGE")) {
                long[] f = lerFaixa(linha.substring(linha.indexOf(':') + 1), -1);
                if (f != null) { faixaTamanho = f[0]; faixaInicio = f[1]; }
            } else if (!linha.startsWith("#")) {
                String endereco = resolverRelativo(base, linha);
                if (pendente != null) {
                    pendente.url = endereco;
                    lista.variantes.add(pendente);
                    pendente = null;
                } else {
                    Segmento seg = new Segmento();
                    seg.url = endereco;
                    seg.faixaInicio = faixaInicio;
                    seg.faixaTamanho = faixaTamanho;
                    seg.chaveUrl = chaveUrl;
                    seg.metodoChave = metodoChave;
                    seg.iv = iv;
                    seg.sequencia = sequencia++;
                    lista.segmentos.add(seg);
                    faixaInicio = -1; faixaTamanho = -1;
                }
            }
        }
        return lista;
    }

    private static long[] lerFaixa(String texto, long padraoInicio) {
        if (texto == null) return null;
        try {
            String[] partes = texto.trim().split("@");
            long tamanho = Long.parseLong(partes[0]);
            long inicio = partes.length > 1
                ? Long.parseLong(partes[1]) : padraoInicio;
            return new long[]{tamanho, inicio};
        } catch (Exception e) { return null; }
    }

    private static byte[] lerIv(String texto) {
        String hex = texto.trim().toLowerCase(Locale.ROOT);
        if (hex.startsWith("0x")) hex = hex.substring(2);
        if (hex.length() % 2 == 1) hex = "0" + hex;
        byte[] iv = new byte[16];
        try {
            byte[] bruto = new byte[hex.length() / 2];
            for (int i = 0; i < bruto.length; i++)
                bruto[i] = (byte) Integer.parseInt(
                    hex.substring(i * 2, i * 2 + 2), 16);
            System.arraycopy(bruto, 0, iv,
                Math.max(0, 16 - bruto.length),
                Math.min(16, bruto.length));
        } catch (Exception ignored) {}
        return iv;
    }

    /**
     * Escolhe a variante pela qualidade pedida (-1 melhor, 720/480
     * até, 1 menor), preferindo variante com som junto (sem faixa
     * de áudio separada) para o vídeo não ficar mudo.
     */
    static Variante escolherVariante(ListaHls lista, int qualidade) {
        Variante melhor = null;
        for (Variante v : lista.variantes) {
            if (qualidade > 1 && v.altura > qualidade) continue;
            if (melhor == null || compararVariante(v, melhor, qualidade, lista) < 0)
                melhor = v;
        }
        if (melhor == null && qualidade > 1)
            return escolherVariante(lista, -1);
        return melhor;
    }

    private static int compararVariante(Variante a, Variante b,
                                        int qualidade, ListaHls lista) {
        boolean aSeparado = a.audio != null && lista.audios.containsKey(a.audio);
        boolean bSeparado = b.audio != null && lista.audios.containsKey(b.audio);
        if (aSeparado != bSeparado) return aSeparado ? 1 : -1;
        if (qualidade == 1) {
            int c = Integer.compare(a.altura == 0 ? 9999 : a.altura,
                                    b.altura == 0 ? 9999 : b.altura);
            if (c != 0) return c;
            return Long.compare(a.banda, b.banda);
        }
        int c = Integer.compare(b.altura, a.altura);
        if (c != 0) return c;
        return Long.compare(b.banda, a.banda);
    }
}
