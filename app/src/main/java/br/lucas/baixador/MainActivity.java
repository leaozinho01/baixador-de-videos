package br.lucas.baixador;

import android.Manifest;
import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.ActivityManager;
import android.app.AlertDialog;
import android.app.NotificationManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.ActivityNotFoundException;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.PowerManager;
import android.os.StatFs;
import android.provider.MediaStore;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class MainActivity extends Activity {
    private static final int VERDE = 0xFF2EE6A8;
    private static final int FUNDO = 0xFF06231A;
    private static final int CARTAO = 0xFF0B3D2C;
    private static final String VERSAO_NOME = "1.2.0";
    private static final int VERSAO_CODIGO = 3;
    private static final String URL_TIKTOK = "https://www.tiktok.com/@lucasdssoaresrs";
    private static final String URL_INSTAGRAM = "https://www.instagram.com/lucasdssoaresrs";
    // Repositório do projeto no GitHub (ainda não publicado em 31/12/2026):
    // a verificação de atualização e o feedback apontam para ele e dizem
    // honestamente quando ele ainda não existe.
    private static final String GITHUB_REPO = "leaozinho01/baixador-de-videos";
    private static final String UA_CELULAR = "Mozilla/5.0 (Linux; Android 15; Redmi Note 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Mobile Safari/537.36";
    private static final String UA_COMPUTADOR = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Safari/537.36";

    private EditText campoLink;
    private TextView status;
    private ProgressBar barra;
    private LinearLayout listaOpcoes;
    private LinearLayout cartaoPronto;
    private Button botaoCancelar;
    private volatile boolean cancelado;
    private volatile boolean ocupado;
    private Uri ultimoUri;
    private String ultimoNome;
    private Button botaoMuse;
    private TextView textoMuse;
    private Button botaoBaixarMuse;
    private String tituloPagina = "video";
    private String miniaturaUrl;
    private LinearLayout cartaoPrevia;
    private ImageView imagemPrevia;
    private TextView textoTituloVideo;
    private PowerManager.WakeLock trava;

    static class Opcao {
        String url; String rotulo; long tamanho = -1; boolean hls;
        Opcao(String u) { url = u; hls = u.toLowerCase(Locale.ROOT).contains(".m3u8"); }
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        criarCanal();
        SharedPreferences p = getSharedPreferences("baixador", MODE_PRIVATE);
        if (!p.getBoolean("boas_vindas", false)) mostrarBoasVindas(p);
        else { mostrarPrincipal(); mostrarNovidadesSeAtualizou(p); }
        tratarIntent(getIntent());
    }

    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        // Instância única (singleTask no manifesto): se o aplicativo já
        // está aberto, o link compartilhado chega aqui e reaproveita a
        // mesma tela, sem abrir outra cópia na memória.
        setIntent(i);
        tratarIntent(i);
    }

    @Override protected void onResume() {
        super.onResume();
        // Se a pessoa voltou da loja depois de instalar o Muse, o botão
        // de enviar acende sozinho, sem precisar baixar o vídeo de novo.
        if (cartaoPronto != null && cartaoPronto.getVisibility() == View.VISIBLE && ultimoUri != null) {
            atualizarBotaoMuse();
        }
    }

    private void tratarIntent(Intent i) {
        if (i != null && Intent.ACTION_SEND.equals(i.getAction())) {
            String t = i.getStringExtra(Intent.EXTRA_TEXT);
            String link = extrairLink(t);
            if (link != null && campoLink != null) {
                campoLink.setText(link);
                status.setText("Link recebido. Toca em Buscar vídeo.");
            }
        }
    }

    private GradientDrawable vidro(int cor, int raio) {
        GradientDrawable g = new GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            new int[]{cor, 0xFF072A1F});
        g.setCornerRadius(dp(raio));
        g.setStroke(dp(1), 0x552EE6A8);
        return g;
    }
    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    private TextView texto(String s, int tam, int cor, boolean negrito) {
        TextView t = new TextView(this);
        t.setText(s); t.setTextSize(tam); t.setTextColor(cor);
        if (negrito) t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setLineSpacing(0, 1.15f);
        return t;
    }
    private Button botao(String s, boolean destaque) {
        Button bt = new Button(this);
        bt.setText(s); bt.setAllCaps(false); bt.setTextSize(16);
        bt.setTextColor(destaque ? 0xFF04241A : Color.WHITE);
        bt.setBackground(vidro(destaque ? VERDE : 0xFF11543E, 18));
        bt.setPadding(dp(14), dp(12), dp(14), dp(12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(6), 0, dp(6));
        bt.setLayoutParams(lp);
        return bt;
    }
    private LinearLayout coluna() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(dp(20), dp(24), dp(20), dp(24));
        l.setBackgroundColor(FUNDO);
        return l;
    }
    private LinearLayout cartao() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(18), dp(16), dp(18), dp(16));
        c.setBackground(vidro(CARTAO, 24));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(8), 0, dp(8));
        c.setLayoutParams(lp);
        return c;
    }

    private void mostrarBoasVindas(final SharedPreferences p) {
        LinearLayout raiz = coluna();
        raiz.setGravity(Gravity.CENTER_VERTICAL);
        raiz.addView(texto("Baixador de Vídeos", 30, Color.WHITE, true));
        raiz.addView(texto("\nCola o link de um vídeo, eu procuro o arquivo, mostro as qualidades e baixo com progresso para a pasta Downloads do teu celular.\n\nDepois podes assistir, compartilhar ou enviar para o Muse.\n\nSendo honesta: vídeo que pede login ou tem proteção DRM pode não baixar.", 17, 0xFFD8F5E8, false));
        Button comecar = botao("Começar", true);
        comecar.setOnClickListener(v -> {
            p.edit().putBoolean("boas_vindas", true).apply();
            pedirNotificacoes();
            mostrarPrincipal();
        });
        raiz.addView(comecar);
        setContentView(raiz);
    }

    private void pedirNotificacoes() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 7);
        }
    }

    private void mostrarPrincipal() {
        ScrollView rolagem = new ScrollView(this);
        rolagem.setBackgroundColor(FUNDO);
        LinearLayout raiz = coluna();
        rolagem.addView(raiz);

        raiz.addView(texto("Baixador de Vídeos", 28, Color.WHITE, true));
        raiz.addView(texto("Cola o link, busca, escolhe a qualidade e baixa.", 15, 0xFFBFE9D6, false));
        raiz.addView(linhaRedesSociais());

        LinearLayout c = cartao();
        campoLink = new EditText(this);
        campoLink.setHint("Cola aqui o link do vídeo");
        campoLink.setHintTextColor(0xFF8FBFA9);
        campoLink.setTextColor(Color.WHITE);
        campoLink.setTextSize(16);
        campoLink.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        campoLink.setBackground(vidro(0xFF083324, 16));
        campoLink.setPadding(dp(14), dp(14), dp(14), dp(14));
        c.addView(campoLink);

        Button colar = botao("Colar link copiado", false);
        colar.setOnClickListener(v -> colar());
        c.addView(colar);
        Button limpar = botao("Limpar", false);
        limpar.setOnClickListener(v -> { campoLink.setText(""); listaOpcoes.removeAllViews(); cartaoPrevia.setVisibility(View.GONE); status.setText("Pronto."); });
        c.addView(limpar);
        Button buscar = botao("Buscar vídeo", true);
        buscar.setOnClickListener(v -> buscar());
        c.addView(buscar);
        raiz.addView(c);

        LinearLayout c2 = cartao();
        status = texto("Pronto. Cola um link para começar.", 16, Color.WHITE, false);
        c2.addView(status);
        barra = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        barra.setMax(100); barra.setProgress(0);
        barra.setVisibility(View.GONE);
        c2.addView(barra);
        botaoCancelar = botao("Cancelar download", false);
        botaoCancelar.setVisibility(View.GONE);
        botaoCancelar.setOnClickListener(v -> { cancelado = true; status.setText("Cancelando..."); });
        c2.addView(botaoCancelar);
        raiz.addView(c2);

        cartaoPrevia = cartao();
        cartaoPrevia.setVisibility(View.GONE);
        imagemPrevia = new ImageView(this);
        imagemPrevia.setAdjustViewBounds(true);
        imagemPrevia.setScaleType(ImageView.ScaleType.CENTER_CROP);
        imagemPrevia.setBackground(vidro(0xFF083324, 16));
        LinearLayout.LayoutParams lpImg = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(190));
        lpImg.setMargins(0, 0, 0, dp(10));
        imagemPrevia.setLayoutParams(lpImg);
        cartaoPrevia.addView(imagemPrevia);
        textoTituloVideo = texto("", 17, Color.WHITE, true);
        cartaoPrevia.addView(textoTituloVideo);
        raiz.addView(cartaoPrevia);

        listaOpcoes = new LinearLayout(this);
        listaOpcoes.setOrientation(LinearLayout.VERTICAL);
        raiz.addView(listaOpcoes);

        cartaoPronto = cartao();
        cartaoPronto.setVisibility(View.GONE);
        raiz.addView(cartaoPronto);

        LinearLayout c3 = cartao();
        c3.addView(texto("Aplicativo · versão " + VERSAO_NOME, 16, VERDE, true));
        Button atualizacoes = botao("Procurar atualizações", false);
        atualizacoes.setOnClickListener(v -> procurarAtualizacoes());
        c3.addView(atualizacoes);
        Button novidades = botao("O que mudou nesta versão", false);
        novidades.setOnClickListener(v -> mostrarNovidades());
        c3.addView(novidades);
        Button feedback = botao("Enviar feedback ao desenvolvedor", false);
        feedback.setOnClickListener(v -> mostrarFeedback());
        c3.addView(feedback);
        raiz.addView(c3);

        raiz.addView(texto("Limites honestos: vídeo com login ou proteção DRM pode não baixar. Arquivo muito grande demora e usa espaço do celular.", 13, 0xFF9FD8BE, false));
        setContentView(rolagem);
    }

    private LinearLayout linhaRedesSociais() {
        LinearLayout linha = new LinearLayout(this);
        linha.setOrientation(LinearLayout.HORIZONTAL);
        linha.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(10), 0, dp(2));
        linha.setLayoutParams(lp);
        linha.addView(botaoRedeSocial(true));
        linha.addView(botaoRedeSocial(false));
        return linha;
    }

    private LinearLayout botaoRedeSocial(boolean tiktok) {
        LinearLayout bloco = new LinearLayout(this);
        bloco.setOrientation(LinearLayout.VERTICAL);
        bloco.setGravity(Gravity.CENTER_HORIZONTAL);
        bloco.setBackground(vidro(0xFF11543E, 20));
        bloco.setPadding(dp(10), dp(12), dp(10), dp(12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(dp(5), 0, dp(5), 0);
        bloco.setLayoutParams(lp);
        ImageButton icone = new ImageButton(this);
        icone.setImageBitmap(iconeRedeSocial(tiktok));
        icone.setBackgroundColor(Color.TRANSPARENT);
        icone.setContentDescription(tiktok ? "TikTok do Lucas" : "Instagram do Lucas");
        LinearLayout.LayoutParams lpI = new LinearLayout.LayoutParams(dp(56), dp(56));
        icone.setLayoutParams(lpI);
        bloco.addView(icone);
        TextView nome = texto(tiktok ? "TikTok" : "Instagram", 16, Color.WHITE, true);
        nome.setGravity(Gravity.CENTER);
        bloco.addView(nome);
        TextView arroba = texto("@lucasdssoaresrs", 12, 0xFFBFE9D6, false);
        arroba.setGravity(Gravity.CENTER);
        bloco.addView(arroba);
        View.OnClickListener abrir = v -> abrirEndereco(tiktok ? URL_TIKTOK : URL_INSTAGRAM);
        bloco.setOnClickListener(abrir);
        icone.setOnClickListener(abrir);
        return bloco;
    }

    private Bitmap iconeRedeSocial(boolean tiktok) {
        int tam = 168;
        Bitmap b = Bitmap.createBitmap(tam, tam, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        Paint tinta = new Paint(Paint.ANTI_ALIAS_FLAG);
        if (tiktok) {
            tinta.setColor(Color.WHITE);
            tinta.setTextSize(130f);
            tinta.setTypeface(Typeface.DEFAULT_BOLD);
            tinta.setTextAlign(Paint.Align.CENTER);
            cv.drawText("\u266A", tam / 2f, tam / 2f + 46f, tinta);
        } else {
            tinta.setStyle(Paint.Style.STROKE);
            tinta.setStrokeWidth(13f);
            tinta.setColor(Color.WHITE);
            cv.drawRoundRect(new RectF(24, 24, tam - 24, tam - 24), 42, 42, tinta);
            cv.drawCircle(tam / 2f, tam / 2f, 34f, tinta);
            tinta.setStyle(Paint.Style.FILL);
            cv.drawCircle(tam - 48f, 48f, 10f, tinta);
        }
        return b;
    }

    private void abrirEndereco(String endereco) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(endereco)));
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, "Não consegui abrir: " + endereco, Toast.LENGTH_LONG).show();
        }
    }

    private void colar() {
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            ClipData dados = cm.getPrimaryClip();
            if (dados != null && dados.getItemCount() > 0) {
                CharSequence t = dados.getItemAt(0).coerceToText(this);
                String link = extrairLink(t == null ? null : t.toString());
                if (link != null) {
                    campoLink.setText(link);
                    status.setText("Link colado. Buscando...");
                    buscar();
                    return;
                }
            }
        } catch (Exception ignored) {}
        campoLink.requestFocus();
        status.setText("Não consegui ler o que copiaste. Segura o dedo no campo e toca em Colar.");
    }

    static String extrairLink(String t) {
        if (t == null) return null;
        Matcher m = Pattern.compile("https?://[^\\s\"'<>]+").matcher(t);
        return m.find() ? m.group().replaceAll("[),.]+$", "") : null;
    }

    private void ui(Runnable r) { runOnUiThread(r); }
    private void dizer(String s) { ui(() -> status.setText(s)); }

    private HttpURLConnection abrir(String endereco, String ua, String referer) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(endereco).openConnection();
        c.setRequestProperty("User-Agent", ua);
        c.setRequestProperty("Accept", "*/*");
        c.setRequestProperty("Accept-Language", "pt-BR,pt;q=0.9,en;q=0.8");
        if (referer != null) c.setRequestProperty("Referer", referer);
        c.setConnectTimeout(15000);
        c.setReadTimeout(30000);
        c.setInstanceFollowRedirects(true);
        return c;
    }

    private void buscar() {
        if (ocupado) { dizer("Espera a busca ou o download atual terminar."); return; }
        final String link = extrairLink(campoLink.getText().toString());
        if (link == null) { dizer("Cola um link válido primeiro."); return; }
        campoLink.setText(link);
        ocupado = true; cancelado = false;
        ui(() -> { listaOpcoes.removeAllViews(); cartaoPrevia.setVisibility(View.GONE); cartaoPronto.setVisibility(View.GONE);
                   barra.setVisibility(View.VISIBLE); barra.setIndeterminate(true); });
        dizer("Procurando o vídeo...");
        new Thread(() -> {
            try {
                List<Opcao> opcoes = procurar(link);
                if (opcoes.isEmpty()) {
                    dizer("Não achei arquivo de vídeo nessa página. Pode pedir login, ter proteção DRM ou o site bloqueou. Tenta abrir o link no navegador e compartilhar de novo comigo.");
                } else {
                    dizer("Achei " + opcoes.size() + " opção(ões). Toca na qualidade que queres baixar:");
                    ui(() -> { mostrarPrevia(); mostrarOpcoes(opcoes, link); });
                }
            } catch (Exception e) {
                dizer("Não consegui abrir esse link: " + mensagem(e));
            } finally {
                ocupado = false;
                ui(() -> { barra.setIndeterminate(false); barra.setVisibility(View.GONE); });
            }
        }).start();
    }

    private List<Opcao> procurar(String link) throws Exception {
        Map<String, Opcao> mapa = new LinkedHashMap<>();
        String[] agentes = {UA_CELULAR, UA_COMPUTADOR};
        Exception ultimoErro = null;
        for (String ua : agentes) {
            try {
                HttpURLConnection c = abrir(link, ua, null);
                int codigo = c.getResponseCode();
                String tipo = c.getContentType() == null ? "" : c.getContentType().toLowerCase(Locale.ROOT);
                String enderecoFinal = c.getURL().toString();
                if (codigo >= 200 && codigo < 400 && (tipo.startsWith("video/") || ehArquivoVideo(enderecoFinal))) {
                    adicionar(mapa, enderecoFinal);
                    tituloPagina = nomeDoEndereco(enderecoFinal);
                    miniaturaUrl = null;
                    c.disconnect();
                    break;
                }
                if (codigo >= 400) { ultimoErro = new Exception("o site respondeu " + codigo); c.disconnect(); continue; }
                String html = lerTexto(c.getInputStream(), 3_000_000);
                c.disconnect();
                tituloPagina = tituloDoHtml(html);
                miniaturaUrl = miniaturaDoHtml(html, enderecoFinal);
                extrairDoHtml(html, enderecoFinal, mapa);
                if (!mapa.isEmpty()) break;
            } catch (Exception e) { ultimoErro = e; }
        }
        if (mapa.isEmpty() && ultimoErro != null && ehArquivoVideo(link)) adicionar(mapa, link);
        List<Opcao> lista = new ArrayList<>(mapa.values());
        for (Opcao o : lista) { o.rotulo = rotulo(o); o.tamanho = tamanhoRemoto(o.url, link); }
        // Sem opções repetidas: mesmo rótulo e mesmo tamanho é o mesmo
        // arquivo vindo de endereços diferentes; fica só o primeiro.
        Map<String, Opcao> unicas = new LinkedHashMap<>();
        for (Opcao o : lista) {
            String chave = o.tamanho > 0 ? o.rotulo + "|" + o.tamanho : o.url;
            if (!unicas.containsKey(chave)) unicas.put(chave, o);
        }
        lista = new ArrayList<>(unicas.values());
        lista.sort((a, b) -> Long.compare(b.tamanho, a.tamanho));
        if (lista.size() > 12) lista = lista.subList(0, 12);
        return lista;
    }

    private boolean ehArquivoVideo(String u) {
        String s = u.toLowerCase(Locale.ROOT);
        return s.contains(".mp4") || s.contains(".webm") || s.contains(".mov") || s.contains(".m3u8") || s.contains(".mkv");
    }

    private void adicionar(Map<String, Opcao> mapa, String u) {
        if (u == null) return;
        u = u.replace("\\/", "/").replace("&amp;", "&").replace("\\u0026", "&").trim();
        if (u.startsWith("//")) u = "https:" + u;
        if (!u.startsWith("http")) return;
        String chave = u.split("[?#]")[0].toLowerCase(Locale.ROOT);
        if (!mapa.containsKey(chave)) mapa.put(chave, new Opcao(u));
    }

    private void extrairDoHtml(String html, String base, Map<String, Opcao> mapa) {
        String limpo = html.replace("\\/", "/").replace("&amp;", "&").replace("\\u0026", "&");
        Pattern p = Pattern.compile("https?://[^\\s\"'<>\\\\]+?\\.(?:mp4|webm|mov|m3u8|mkv)(?:\\?[^\\s\"'<>\\\\]*)?", Pattern.CASE_INSENSITIVE);
        Matcher m = p.matcher(limpo);
        while (m.find()) adicionar(mapa, m.group());
        Pattern rel = Pattern.compile("[\"'](/[^\"'<>]+?\\.(?:mp4|webm|mov|m3u8)(?:\\?[^\"'<>]*)?)[\"']", Pattern.CASE_INSENSITIVE);
        Matcher mr = rel.matcher(limpo);
        try {
            URL b = new URL(base);
            while (mr.find()) adicionar(mapa, new URL(b, mr.group(1)).toString());
        } catch (Exception ignored) {}
    }

    private String tituloDoHtml(String html) {
        String[] padroes = {
            "(?is)<meta[^>]+property=[\"']og:title[\"'][^>]+content=[\"']([^\"']+)",
            "(?is)<meta[^>]+content=[\"']([^\"']+)[\"'][^>]+property=[\"']og:title[\"']",
            "(?is)<meta[^>]+name=[\"']twitter:title[\"'][^>]+content=[\"']([^\"']+)",
            "(?is)<title[^>]*>([^<]+)</title>"};
        for (String padrao : padroes) {
            Matcher m = Pattern.compile(padrao).matcher(html);
            if (m.find()) {
                String t = decodificarHtml(m.group(1)).replaceAll("\\s+", " ").trim();
                if (!t.isEmpty()) return t.length() > 120 ? t.substring(0, 120) : t;
            }
        }
        return "video";
    }

    private String miniaturaDoHtml(String html, String base) {
        String[] padroes = {
            "(?is)<meta[^>]+property=[\"']og:image(?::url)?[\"'][^>]+content=[\"']([^\"']+)",
            "(?is)<meta[^>]+content=[\"']([^\"']+)[\"'][^>]+property=[\"']og:image[\"']",
            "(?is)<meta[^>]+name=[\"']twitter:image[\"'][^>]+content=[\"']([^\"']+)",
            "(?is)<video[^>]+poster=[\"']([^\"']+)"};
        for (String padrao : padroes) {
            Matcher m = Pattern.compile(padrao).matcher(html);
            if (m.find()) {
                String u = decodificarHtml(m.group(1)).trim();
                try { return new URL(new URL(base), u).toString(); }
                catch (Exception ignored) { if (u.startsWith("http")) return u; }
            }
        }
        return null;
    }

    static String decodificarHtml(String t) {
        if (t == null) return "";
        String r = t.replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'")
            .replace("&apos;", "'").replace("&lt;", "<").replace("&gt;", ">")
            .replace("&nbsp;", " ");
        Matcher m = Pattern.compile("&#(\\d+);").matcher(r);
        StringBuffer sb = new StringBuffer();
        while (m.find()) {
            int codigo = Integer.parseInt(m.group(1));
            m.appendReplacement(sb, Matcher.quoteReplacement(
                codigo > 0 && codigo < 0x110000 ? String.valueOf((char) codigo) : ""));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    private void mostrarPrevia() {
        cartaoPrevia.setVisibility(View.VISIBLE);
        textoTituloVideo.setText(tituloPagina);
        imagemPrevia.setImageBitmap(null);
        imagemPrevia.setVisibility(miniaturaUrl == null ? View.GONE : View.VISIBLE);
        if (miniaturaUrl == null) return;
        final String endereco = miniaturaUrl;
        new Thread(() -> {
            try {
                HttpURLConnection c = abrir(endereco, UA_CELULAR, null);
                c.setConnectTimeout(8000); c.setReadTimeout(8000);
                if (c.getResponseCode() >= 400) { c.disconnect(); return; }
                Bitmap bmp;
                try (InputStream in = c.getInputStream()) {
                    bmp = BitmapFactory.decodeStream(in);
                } finally { c.disconnect(); }
                if (bmp != null) ui(() -> {
                    if (endereco.equals(miniaturaUrl)) imagemPrevia.setImageBitmap(bmp);
                });
            } catch (Exception ignored) {
                ui(() -> imagemPrevia.setVisibility(View.GONE));
            }
        }).start();
    }

    private String lerTexto(InputStream in, int limite) throws Exception {
        StringBuilder sb = new StringBuilder();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            char[] buf = new char[8192]; int n;
            while ((n = r.read(buf)) > 0 && sb.length() < limite) sb.append(buf, 0, n);
        }
        return sb.toString();
    }

    private long tamanhoRemoto(String endereco, String referer) {
        try {
            HttpURLConnection c = abrir(endereco, UA_CELULAR, referer);
            c.setRequestMethod("HEAD");
            c.setConnectTimeout(6000); c.setReadTimeout(6000);
            long t = c.getContentLengthLong();
            c.disconnect();
            return t;
        } catch (Exception e) { return -1; }
    }

    private String rotulo(Opcao o) {
        String s = o.url.toLowerCase(Locale.ROOT);
        String q = null;
        for (String cand : new String[]{"2160","1440","1080","720","540","480","360","240"}) {
            if (s.contains(cand + "p") || s.contains(cand + "x") || s.contains("_" + cand) || s.contains("-" + cand)) { q = cand + "p"; break; }
        }
        String formato = o.hls ? "transmissão (HLS)" : (s.contains(".webm") ? "WebM" : "MP4");
        return (q != null ? q + " · " : "") + formato;
    }

    private void mostrarOpcoes(List<Opcao> opcoes, String pagina) {
        listaOpcoes.removeAllViews();
        for (Opcao o : opcoes) {
            String tam = o.tamanho > 0 ? " · " + formatarBytes(o.tamanho) : " · tamanho desconhecido";
            Button bt = botao("Baixar " + o.rotulo + tam, false);
            bt.setOnClickListener(v -> baixar(o, pagina));
            listaOpcoes.addView(bt);
        }
    }

    private String formatarBytes(long b) {
        if (b < 1024) return b + " B";
        if (b < 1024 * 1024) return String.format(Locale.ROOT, "%.0f KB", b / 1024.0);
        if (b < 1024L * 1024 * 1024) return String.format(Locale.ROOT, "%.1f MB", b / 1048576.0);
        return String.format(Locale.ROOT, "%.2f GB", b / 1073741824.0);
    }

    private String nomeSeguro(String nome, String extensao) {
        String n = nome.replaceAll("[\\\\/:*?\"<>|]", " ").replaceAll("\\s+", " ").trim();
        if (n.isEmpty()) n = "video";
        if (n.length() > 100) n = n.substring(0, 100).trim();
        return n + extensao;
    }
    private String nomeDoEndereco(String endereco) {
        try {
            String caminho = new URL(endereco).getPath();
            String ultimo = caminho.substring(caminho.lastIndexOf('/') + 1);
            ultimo = URLDecoder.decode(ultimo, "UTF-8").replaceAll("\\.(mp4|webm|mov|m3u8|mkv)$", "");
            return ultimo.isEmpty() ? "video" : ultimo;
        } catch (Exception e) { return "video"; }
    }

    private void baixar(Opcao opcao, String pagina) {
        if (ocupado) { dizer("Espera o download atual terminar."); return; }
        ocupado = true; cancelado = false;
        pedirNotificacoes();
        ui(() -> { barra.setVisibility(View.VISIBLE); barra.setIndeterminate(false); barra.setProgress(0);
                   botaoCancelar.setVisibility(View.VISIBLE); cartaoPronto.setVisibility(View.GONE); });
        dizer("Baixando...");
        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        trava = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "baixador:download");
        trava.acquire(60 * 60 * 1000L);
        new Thread(() -> {
            Uri destino = null;
            try {
                String ext = opcao.hls ? ".ts" : (opcao.url.toLowerCase(Locale.ROOT).contains(".webm") ? ".webm" : ".mp4");
                String qualidade = opcao.rotulo == null ? "" : opcao.rotulo.split(" ")[0];
                String baseNome = tituloPagina + (qualidade.matches("\\d+p") ? " (" + qualidade + ")" : "");
                String nome = nomeSeguro(baseNome, ext);
                destino = criarDestino(nome, ext);
                long total = opcao.hls ? baixarHls(opcao.url, pagina, destino) : baixarDireto(opcao.url, pagina, destino);
                if (cancelado) throw new Exception("cancelado por ti");
                concluirDestino(destino);
                ultimoUri = destino; ultimoNome = nome;
                notificar("Download pronto", nome, 100, false);
                dizer("Pronto, baixou! " + nome + " · " + formatarBytes(total) + " · guardado em Downloads.");
                ui(this::mostrarPronto);
            } catch (Exception e) {
                if (destino != null) { try { getContentResolver().delete(destino, null, null); } catch (Exception ignored) {} }
                notificar("Download não terminou", mensagem(e), 0, false);
                dizer(cancelado ? "Download cancelado. Nada ficou guardado." :
                    "Não consegui baixar: " + mensagem(e) + ". Pode pedir login ou ter proteção DRM.");
            } finally {
                ocupado = false;
                if (trava != null && trava.isHeld()) trava.release();
                ui(() -> { barra.setVisibility(View.GONE); botaoCancelar.setVisibility(View.GONE); });
            }
        }).start();
    }

    private Uri criarDestino(String nome, String ext) throws Exception {
        ContentValues v = new ContentValues();
        v.put(MediaStore.Downloads.DISPLAY_NAME, nome);
        v.put(MediaStore.Downloads.MIME_TYPE, ext.equals(".webm") ? "video/webm" : ext.equals(".ts") ? "video/mp2t" : "video/mp4");
        v.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
        v.put(MediaStore.Downloads.IS_PENDING, 1);
        Uri uri = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
        if (uri == null) throw new Exception("o celular não deixou criar o arquivo em Downloads");
        return uri;
    }
    private void concluirDestino(Uri uri) {
        ContentValues v = new ContentValues();
        v.put(MediaStore.Downloads.IS_PENDING, 0);
        getContentResolver().update(uri, v, null, null);
    }

    private long baixarDireto(String endereco, String pagina, Uri destino) throws Exception {
        HttpURLConnection c = abrir(endereco, UA_CELULAR, pagina);
        int codigo = c.getResponseCode();
        if (codigo >= 400) throw new Exception("o site respondeu " + codigo);
        long total = c.getContentLengthLong();
        long feito = 0; long inicio = System.currentTimeMillis(); long ultimoAviso = 0;
        try (InputStream in = c.getInputStream(); OutputStream out = getContentResolver().openOutputStream(destino)) {
            if (out == null) throw new Exception("não consegui abrir o arquivo de destino");
            byte[] buf = new byte[65536]; int n;
            while ((n = in.read(buf)) > 0) {
                if (cancelado) throw new Exception("cancelado");
                out.write(buf, 0, n); feito += n;
                long agora = System.currentTimeMillis();
                if (agora - ultimoAviso > 400) {
                    ultimoAviso = agora;
                    int pct = total > 0 ? (int) (feito * 100 / total) : 0;
                    double seg = Math.max(0.1, (agora - inicio) / 1000.0);
                    String vel = formatarBytes((long) (feito / seg)) + "/s";
                    String txt = total > 0
                        ? "Baixando... " + pct + "% · " + formatarBytes(feito) + " de " + formatarBytes(total) + " · " + vel
                        : "Baixando... " + formatarBytes(feito) + " · " + vel;
                    ui(() -> { status.setText(txt); barra.setIndeterminate(total <= 0); barra.setProgress(pct); });
                    notificar("Baixando vídeo", txt, pct, true);
                }
            }
        } finally { c.disconnect(); }
        if (feito == 0) throw new Exception("o site mandou um arquivo vazio");
        return feito;
    }

    private long baixarHls(String endereco, String pagina, Uri destino) throws Exception {
        String lista = lerUrl(endereco, pagina);
        if (lista.contains("#EXT-X-STREAM-INF")) {
            String melhor = null; long maiorBanda = -1; String[] linhas = lista.split("\n");
            for (int i = 0; i < linhas.length; i++) {
                if (linhas[i].contains("#EXT-X-STREAM-INF")) {
                    long banda = 0;
                    Matcher m = Pattern.compile("BANDWIDTH=(\\d+)").matcher(linhas[i]);
                    if (m.find()) banda = Long.parseLong(m.group(1));
                    for (int j = i + 1; j < linhas.length; j++) {
                        String l = linhas[j].trim();
                        if (!l.isEmpty() && !l.startsWith("#")) {
                            if (banda > maiorBanda) { maiorBanda = banda; melhor = resolver(endereco, l); }
                            break;
                        }
                    }
                }
            }
            if (melhor == null) throw new Exception("não achei a transmissão dentro da lista");
            endereco = melhor;
            lista = lerUrl(endereco, pagina);
        }
        List<String> partes = new ArrayList<>();
        for (String linha : lista.split("\n")) {
            String l = linha.trim();
            if (!l.isEmpty() && !l.startsWith("#")) partes.add(resolver(endereco, l));
        }
        if (partes.isEmpty()) throw new Exception("a transmissão veio vazia");
        long feito = 0;
        try (OutputStream out = getContentResolver().openOutputStream(destino)) {
            if (out == null) throw new Exception("não consegui abrir o arquivo de destino");
            for (int i = 0; i < partes.size(); i++) {
                if (cancelado) throw new Exception("cancelado");
                HttpURLConnection c = abrir(partes.get(i), UA_CELULAR, pagina);
                if (c.getResponseCode() >= 400) throw new Exception("uma parte do vídeo respondeu " + c.getResponseCode());
                try (InputStream in = c.getInputStream()) {
                    byte[] buf = new byte[65536]; int n;
                    while ((n = in.read(buf)) > 0) { out.write(buf, 0, n); feito += n; }
                } finally { c.disconnect(); }
                int pct = (i + 1) * 100 / partes.size();
                String txt = "Baixando... " + pct + "% · parte " + (i + 1) + " de " + partes.size() + " · " + formatarBytes(feito);
                ui(() -> { status.setText(txt); barra.setProgress(pct); });
                notificar("Baixando vídeo", txt, pct, true);
            }
        }
        if (feito == 0) throw new Exception("a transmissão mandou arquivo vazio");
        return feito;
    }

    private String lerUrl(String endereco, String pagina) throws Exception {
        HttpURLConnection c = abrir(endereco, UA_CELULAR, pagina);
        if (c.getResponseCode() >= 400) throw new Exception("o site respondeu " + c.getResponseCode());
        try { return lerTexto(c.getInputStream(), 5_000_000); } finally { c.disconnect(); }
    }
    private String resolver(String base, String relativo) throws Exception {
        return new URL(new URL(base), relativo).toString();
    }

    private void mostrarPronto() {
        cartaoPronto.removeAllViews();
        cartaoPronto.setVisibility(View.VISIBLE);
        cartaoPronto.addView(texto("Vídeo guardado em Downloads", 18, VERDE, true));
        cartaoPronto.addView(texto(ultimoNome, 15, Color.WHITE, false));
        Button assistir = botao("Assistir agora", true);
        assistir.setOnClickListener(v -> abrirVideo());
        cartaoPronto.addView(assistir);
        botaoMuse = botao("Enviar para o Muse", false);
        botaoMuse.setOnClickListener(v -> enviarParaMuse());
        cartaoPronto.addView(botaoMuse);
        textoMuse = texto("", 14, 0xFFD8F5E8, false);
        textoMuse.setVisibility(View.GONE);
        cartaoPronto.addView(textoMuse);
        botaoBaixarMuse = botao("Baixar o Muse", true);
        botaoBaixarMuse.setVisibility(View.GONE);
        botaoBaixarMuse.setOnClickListener(v -> abrirLojaMuse());
        cartaoPronto.addView(botaoBaixarMuse);
        atualizarBotaoMuse();
        Button partilhar = botao("Compartilhar arquivo", false);
        partilhar.setOnClickListener(v -> compartilhar("Compartilhar vídeo"));
        cartaoPronto.addView(partilhar);
    }

    private LojaMuse.Sistema sistemaDoAparelho() {
        // Este APK só roda em Android; a identificação confirma o sistema
        // para abrir a loja certa (Play Store). A regra do iPhone/iPad
        // (App Store) está em LojaMuse para a versão iOS.
        return LojaMuse.identificarSistema(
            System.getProperty("os.name", "") + " Android " + Build.VERSION.RELEASE);
    }

    private boolean museInstalado() {
        try {
            getPackageManager().getPackageInfo(LojaMuse.PACOTE_ANDROID, 0);
            return true;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    private Intent intentEnviarMuse() {
        Intent i = new Intent(Intent.ACTION_SEND);
        i.setType("video/*");
        i.setPackage(LojaMuse.PACOTE_ANDROID);
        i.putExtra(Intent.EXTRA_STREAM, ultimoUri);
        i.putExtra(Intent.EXTRA_TEXT, ultimoNome);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
            | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        return i;
    }

    private void atualizarBotaoMuse() {
        if (botaoMuse == null) return;
        if (!museInstalado()) {
            // Sem o Muse: enviar fica desativado e aparece o convite
            // para baixar na loja do sistema deste aparelho.
            botaoMuse.setText("Enviar para o Muse (não instalado)");
            botaoMuse.setEnabled(false);
            botaoMuse.setAlpha(0.45f);
            LojaMuse.Sistema sistema = sistemaDoAparelho();
            textoMuse.setText("Não tens o aplicativo da Muse neste aparelho. Baixa para poderes enviar o vídeo direto para ele:");
            textoMuse.setVisibility(View.VISIBLE);
            botaoBaixarMuse.setText("Baixar o Muse na " + LojaMuse.nomeDaLoja(sistema));
            botaoBaixarMuse.setVisibility(View.VISIBLE);
            return;
        }
        boolean aceitaVideo = ultimoUri != null &&
            getPackageManager().resolveActivity(intentEnviarMuse(), PackageManager.MATCH_DEFAULT_ONLY) != null;
        textoMuse.setVisibility(View.GONE);
        botaoBaixarMuse.setVisibility(View.GONE);
        if (aceitaVideo) {
            botaoMuse.setText("Enviar para o Muse");
            botaoMuse.setEnabled(true);
            botaoMuse.setAlpha(1f);
        } else {
            botaoMuse.setText("Enviar para o Muse (indisponível)");
            botaoMuse.setEnabled(false);
            botaoMuse.setAlpha(0.45f);
            textoMuse.setText("O Muse está instalado, mas não aceitou receber este vídeo por aqui. Usa o botão Compartilhar arquivo.");
            textoMuse.setVisibility(View.VISIBLE);
        }
    }

    private void enviarParaMuse() {
        if (ultimoUri == null) return;
        if (!museInstalado()) { atualizarBotaoMuse(); return; }
        try {
            startActivity(intentEnviarMuse());
        } catch (ActivityNotFoundException e) {
            atualizarBotaoMuse();
            Toast.makeText(this, "Não consegui abrir o Muse. Usa o botão Compartilhar arquivo.", Toast.LENGTH_LONG).show();
        }
    }

    private void abrirLojaMuse() {
        LojaMuse.Sistema sistema = sistemaDoAparelho();
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(LojaMuse.linkPrincipal(sistema))));
        } catch (ActivityNotFoundException e) {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(LojaMuse.linkReserva(sistema))));
            } catch (ActivityNotFoundException e2) {
                Toast.makeText(this, "Não consegui abrir a " + LojaMuse.nomeDaLoja(sistema) + " neste aparelho.", Toast.LENGTH_LONG).show();
            }
        }
    }

    private void abrirVideo() {
        if (ultimoUri == null) return;
        Intent i = new Intent(Intent.ACTION_VIEW);
        i.setDataAndType(ultimoUri, "video/*");
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try { startActivity(i); }
        catch (Exception e) { Toast.makeText(this, "Nenhum tocador de vídeo encontrado.", Toast.LENGTH_LONG).show(); }
    }
    private void compartilhar(String titulo) {
        if (ultimoUri == null) return;
        Intent i = new Intent(Intent.ACTION_SEND);
        i.setType("video/*");
        i.putExtra(Intent.EXTRA_STREAM, ultimoUri);
        i.putExtra(Intent.EXTRA_TEXT, ultimoNome);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try { startActivity(Intent.createChooser(i, titulo)); }
        catch (Exception e) { Toast.makeText(this, "Não consegui abrir o compartilhamento.", Toast.LENGTH_LONG).show(); }
    }

    private void mostrarNovidadesSeAtualizou(SharedPreferences p) {
        int vista = p.getInt("versao_vista", 0);
        if (vista < VERSAO_CODIGO) {
            p.edit().putInt("versao_vista", VERSAO_CODIGO).apply();
            if (vista > 0) mostrarNovidades();
        }
    }

    private void mostrarNovidades() {
        String texto = "O QUE MUDOU\n"
            + "• Ao buscar, agora aparece a prévia do vídeo: miniatura e nome do vídeo antes das qualidades.\n"
            + "• O arquivo baixa já com o nome do vídeo (e a qualidade, quando o site mostra).\n"
            + "• Ícones do TikTok e do Instagram em destaque na tela inicial, abrindo direto os perfis @lucasdssoaresrs.\n"
            + "• Botão Procurar atualizações.\n"
            + "• Botão Enviar feedback ao desenvolvedor, com as informações do aparelho mostradas antes de enviar.\n"
            + "• Esta mensagem de novidades aparece quando o aplicativo é atualizado.\n\n"
            + "CORRIGIDO\n"
            + "• Opções repetidas com o mesmo tamanho não aparecem mais duplicadas.\n"
            + "• Compartilhar com o aplicativo já aberto reaproveita a mesma tela, sem abrir várias cópias na memória.\n\n"
            + "O QUE NÃO MUDOU\n"
            + "• Colar link, limpar, buscar, qualidades, progresso com velocidade e cancelar, guardar em Downloads, assistir, compartilhar e Enviar para o Muse continuam iguais.\n"
            + "• Boas-vindas, permissão de notificações e visual de vidro verde continuam iguais.\n\n"
            + "AINDA NÃO CORRIGIDO / LIMITES\n"
            + "• Vídeo que pede login ou tem proteção DRM ainda pode não baixar.\n"
            + "• Site que esconde o arquivo atrás de JavaScript pesado ainda pode não entregar opção nem miniatura.\n"
            + "• O servidor de atualizações no GitHub ainda não foi publicado; até lá, o botão de atualizações avisa honestamente e esta continua sendo a versão mais recente instalada.";
        new AlertDialog.Builder(this)
            .setTitle("Novidades da versão " + VERSAO_NOME)
            .setMessage(texto)
            .setPositiveButton("Entendi", null)
            .show();
    }

    private void procurarAtualizacoes() {
        dizer("Procurando atualizações...");
        new Thread(() -> {
            String resultado;
            String enderecoNova = null;
            try {
                HttpURLConnection c = abrir(
                    "https://api.github.com/repos/" + GITHUB_REPO + "/releases/latest",
                    UA_CELULAR, null);
                c.setRequestProperty("Accept", "application/vnd.github+json");
                int codigo = c.getResponseCode();
                if (codigo == 404) {
                    resultado = "Ainda não há servidor de atualizações publicado para este aplicativo. "
                        + "A versão instalada, " + VERSAO_NOME + ", é a mais recente que tens. "
                        + "Quando o projeto for publicado no GitHub, este botão passa a encontrar as versões novas.";
                } else if (codigo >= 400) {
                    resultado = "Não consegui verificar agora (o GitHub respondeu " + codigo + "). "
                        + "A versão instalada é a " + VERSAO_NOME + ". Tenta de novo com internet.";
                } else {
                    String json = lerTexto(c.getInputStream(), 200_000);
                    Matcher m = Pattern.compile("\"tag_name\"\\s*:\\s*\"v?([0-9]+(?:\\.[0-9]+)*)\"").matcher(json);
                    String maisNova = m.find() ? m.group(1) : null;
                    if (maisNova != null && compararVersoes(maisNova, VERSAO_NOME) > 0) {
                        resultado = "Tem versão nova: " + maisNova + " (a tua é a " + VERSAO_NOME + "). "
                            + "Toca em Abrir no GitHub para baixar. Nada é instalado sem tu confirmares.";
                        enderecoNova = "https://github.com/" + GITHUB_REPO + "/releases/latest";
                    } else {
                        resultado = "Estás na versão mais recente: " + VERSAO_NOME + ".";
                    }
                }
                c.disconnect();
            } catch (Exception e) {
                resultado = "Não consegui verificar agora: " + mensagem(e)
                    + ". A versão instalada é a " + VERSAO_NOME + ".";
            }
            final String msg = resultado;
            final String destino = enderecoNova;
            ui(() -> {
                status.setText(msg);
                AlertDialog.Builder d = new AlertDialog.Builder(this)
                    .setTitle("Atualizações")
                    .setMessage(msg)
                    .setNegativeButton("Fechar", null);
                if (destino != null) d.setPositiveButton("Abrir no GitHub",
                    (dialogo, qual) -> abrirEndereco(destino));
                d.show();
            });
        }).start();
    }

    static int compararVersoes(String a, String b) {
        String[] pa = a.split("\\."), pb = b.split("\\.");
        int n = Math.max(pa.length, pb.length);
        for (int i = 0; i < n; i++) {
            int va = i < pa.length ? Integer.parseInt(pa[i]) : 0;
            int vb = i < pb.length ? Integer.parseInt(pb[i]) : 0;
            if (va != vb) return Integer.compare(va, vb);
        }
        return 0;
    }

    private String informacoesDoAparelho() {
        StringBuilder sb = new StringBuilder();
        sb.append("Aplicativo: Baixador de Vídeos ").append(VERSAO_NOME)
          .append(" (").append(VERSAO_CODIGO).append(")\n");
        sb.append("Aparelho: ").append(Build.MANUFACTURER).append(" ").append(Build.MODEL)
          .append(" (").append(Build.DEVICE).append(")\n");
        sb.append("Sistema: Android ").append(Build.VERSION.RELEASE)
          .append(" (API ").append(Build.VERSION.SDK_INT).append(")\n");
        sb.append("Idioma: ").append(Locale.getDefault().toLanguageTag()).append("\n");
        android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
        sb.append("Tela: ").append(dm.widthPixels).append("x").append(dm.heightPixels)
          .append(", densidade ").append(dm.densityDpi).append(" dpi\n");
        try {
            ActivityManager am = (ActivityManager) getSystemService(ACTIVITY_SERVICE);
            ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
            am.getMemoryInfo(mi);
            sb.append("Memória RAM total: ").append(formatarBytes(mi.totalMem)).append("\n");
        } catch (Exception ignored) {}
        try {
            StatFs fs = new StatFs(Environment.getDataDirectory().getPath());
            sb.append("Espaço livre: ").append(formatarBytes(fs.getAvailableBytes()))
              .append(" de ").append(formatarBytes(fs.getTotalBytes())).append("\n");
        } catch (Exception ignored) {}
        return sb.toString();
    }

    private void mostrarFeedback() {
        final String info = informacoesDoAparelho();
        LinearLayout caixa = new LinearLayout(this);
        caixa.setOrientation(LinearLayout.VERTICAL);
        caixa.setPadding(dp(20), dp(8), dp(20), 0);
        TextView explicacao = texto(
            "Conta o que aconteceu. Ao tocar em Enviar para o GitHub, abre a página de "
            + "feedback do projeto já preenchida com a tua mensagem e com estas informações "
            + "do aparelho, para o desenvolvedor conseguir corrigir o erro:\n\n" + info
            + "\nNão vai nome, conta, localização nem nenhum dado pessoal. "
            + "Nada é enviado sem tu confirmares na página que abrir "
            + "(é preciso estar logado no GitHub; se o projeto ainda não estiver "
            + "publicado, usa Copiar feedback e manda a mensagem por onde quiseres).",
            14, Color.BLACK, false);
        caixa.addView(explicacao);
        final EditText campo = new EditText(this);
        campo.setHint("Escreve aqui o feedback ou o erro que deu");
        campo.setMinLines(3);
        campo.setGravity(Gravity.TOP);
        caixa.addView(campo);
        new AlertDialog.Builder(this)
            .setTitle("Enviar feedback ao desenvolvedor")
            .setView(caixa)
            .setNegativeButton("Cancelar", null)
            .setNeutralButton("Copiar feedback", (d, q) -> {
                String corpo = corpoFeedback(campo.getText().toString(), info);
                ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                cm.setPrimaryClip(ClipData.newPlainText("feedback", corpo));
                Toast.makeText(this, "Feedback copiado.", Toast.LENGTH_LONG).show();
            })
            .setPositiveButton("Enviar para o GitHub", (d, q) -> {
                try {
                    String titulo = URLEncoder.encode(
                        "Feedback Baixador de Vídeos " + VERSAO_NOME, "UTF-8");
                    String corpo = URLEncoder.encode(
                        corpoFeedback(campo.getText().toString(), info), "UTF-8");
                    abrirEndereco("https://github.com/" + GITHUB_REPO
                        + "/issues/new?title=" + titulo + "&body=" + corpo);
                } catch (Exception e) {
                    Toast.makeText(this, "Não consegui preparar o feedback.", Toast.LENGTH_LONG).show();
                }
            })
            .show();
    }

    private String corpoFeedback(String mensagemUsuario, String info) {
        String m = mensagemUsuario == null ? "" : mensagemUsuario.trim();
        return (m.isEmpty() ? "(sem mensagem escrita)" : m)
            + "\n\n--- Informações do aparelho (enviadas com consentimento) ---\n" + info;
    }

    private void criarCanal() {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        nm.createNotificationChannel(new NotificationChannel("download", "Downloads", NotificationManager.IMPORTANCE_LOW));
    }
    private void notificar(String titulo, String texto, int pct, boolean progresso) {
        try {
            Notification.Builder b = new Notification.Builder(this, "download")
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setContentTitle(titulo).setContentText(texto)
                .setOnlyAlertOnce(true);
            if (progresso) b.setProgress(100, pct, pct <= 0);
            ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).notify(42, b.build());
        } catch (Exception ignored) {}
    }

    private String mensagem(Exception e) {
        String m = e.getMessage();
        return m == null || m.isEmpty() ? e.getClass().getSimpleName() : m;
    }
}
