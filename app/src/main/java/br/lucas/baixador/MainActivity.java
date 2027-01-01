package br.lucas.baixador;

import android.Manifest;
import android.app.Activity;
import android.app.ActivityManager;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.BroadcastReceiver;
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
import android.os.StatFs;
import android.provider.Settings;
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
import android.widget.Switch;
import android.widget.CheckBox;
import android.widget.Toast;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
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
    private static final String VERSAO_NOME = "1.5.0";
    private static final int VERSAO_CODIGO = 11;
    // Paleta calculada em onCreate: claro/escuro (automático ou manual)
    // e cores dinâmicas do aparelho quando ligadas (Android 12+).
    private int destaque, fundo, cartao, cartao2, textoPrincipal, textoSecundario, sobreDestaque, borda;
    private boolean escuro;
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
    private volatile boolean ocupado;
    private Uri ultimoUri;
    private String ultimoNome;
    // Vídeos baixados da última fila (1.4.2) e quais estão marcados
    // para enviar ao Muse de uma vez. Começam todos marcados.
    private List<Uri> videosProntos;
    private List<String> nomesProntos;
    private boolean[] prontosSelecionados;
    private long ultimoLoteVisto;
    private Button botaoPartilhar;
    private Button botaoMuse;
    private TextView textoMuse;
    private Button botaoBaixarMuse;
    private String tituloPagina = "video";
    private String miniaturaUrl;
    private LinearLayout cartaoPrevia;
    private ImageView imagemPrevia;
    private TextView textoTituloVideo;
    private List<Opcao> opcoesAtuais;
    private String paginaAtual;
    private Opcao opcaoPendente;
    private String paginaPendente;
    private BroadcastReceiver ouvinteEstado;
    private boolean baixandoNaTela;
    private String atualizacaoVersao;
    private String atualizacaoUrl;
    private boolean aguardandoAutorizacaoInstalar;
    // Página com vários vídeos (1.4.0)
    private List<Item> itensAtuais;
    private boolean[] itensSelecionados;
    private int qualidadeLote = -1; // -1 melhor, 720, 480, 1 menor
    private boolean listaTruncada;
    private String[] loteUrlsPendente;
    private String[] loteTitulosPendente;
    private Button botaoBaixarTodos;
    // Submenu inferior e histórico (1.5.0): Início, Histórico e
    // Configurações (engrenagem). O Muse recebe até 10 vídeos por
    // vez; os enviados saem do histórico, lote a lote, até zerar.
    private static final int LIMITE_ENVIO_MUSE = 10;
    private LinearLayout paginaInicio;
    private LinearLayout paginaHistorico;
    private LinearLayout paginaConfig;
    private LinearLayout[] abasInferiores;
    private ImageView[] iconesAbas;
    private TextView[] rotulosAbas;
    private int abaAtual;
    private final java.util.Set<String> historicoDesmarcados =
        new java.util.HashSet<>();

    static class Item {
        String url; String titulo; String miniatura;
        Item(String u, String t, String m) { url = u; titulo = t; miniatura = m; }
    }

    static class Opcao {
        String url; String qualidade; long tamanho = -1; boolean hls;
        Opcao(String u) { url = u; hls = Extrator.ehHls(u); }
    }

    @Override protected void attachBaseContext(Context base) {
        super.attachBaseContext(Preferencias.aplicarIdioma(base));
    }

    @Override protected void onCreate(Bundle b) {
        escuro = Preferencias.escuro(this);
        setTheme(escuro ? R.style.TemaBaixadorEscuro : R.style.TemaBaixadorClaro);
        super.onCreate(b);
        calcularPaleta();
        SharedPreferences p = Preferencias.prefs(this);
        if (!p.getBoolean("boas_vindas", false)) mostrarBoasVindas(p);
        else { mostrarPrincipal(); mostrarNovidadesSeAtualizou(p); }
        if (b != null) restaurarEstado(b);
        tratarIntent(getIntent());
        registarOuvinte();
        sincronizarDownload();
    }

    /**
     * Paleta 1.3.1: claro/escuro vem SÓ do modo escolhido/sistema.
     * Cores dinâmicas são apenas acento/efeito bonito (destaque e borda);
     * nunca decidem fundo, cartão ou texto, senão o escuro só ficava
     * escuro com dinâmicas ligadas e o claro ficava feio dos dois jeitos.
     * Combinações conferidas: claro/escuro x dinâmicas ligadas/desligadas.
     */
    private void calcularPaleta() {
        boolean dinamicas = Preferencias.coresDinamicas(this)
            && Build.VERSION.SDK_INT >= 31;
        if (escuro) {
            // Escuro simples e bem escuro, sem verde forte.
            fundo = 0xFF0A0E11; cartao = 0xFF141A1F; cartao2 = 0xFF1D252C;
            destaque = 0xFF35D0A5;
            textoPrincipal = 0xFFF4F8F9; textoSecundario = 0xFFA9B8BF;
            borda = 0x2EFFFFFF;
            if (dinamicas) destaque = getColor(android.R.color.system_accent1_200);
        } else {
            // Claro fosco elegante: branco azulado suave, sem irritar o olho.
            fundo = 0xFFE9EFF2; cartao = 0xFFF7FAFB; cartao2 = 0xFFDFE9ED;
            destaque = 0xFF0B7A55;
            textoPrincipal = 0xFF15242D; textoSecundario = 0xFF4E626D;
            borda = 0x2E15242D;
            if (dinamicas) destaque = getColor(android.R.color.system_accent1_600);
        }
        if (dinamicas) borda = (destaque & 0x00FFFFFF) | 0x40000000;
        sobreDestaque = corLegivelSobre(destaque);
        getWindow().setStatusBarColor(fundo);
        getWindow().setNavigationBarColor(fundo);
        if (Build.VERSION.SDK_INT >= 23) {
            int flags = getWindow().getDecorView().getSystemUiVisibility();
            if (escuro) flags &= ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            else flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            getWindow().getDecorView().setSystemUiVisibility(flags);
        }
    }

    /** Texto legível sobre o destaque, qualquer que seja a cor dinâmica. */
    private static int corLegivelSobre(int cor) {
        double r = Color.red(cor) / 255.0, g = Color.green(cor) / 255.0,
               b = Color.blue(cor) / 255.0;
        double lum = 0.2126 * r + 0.7152 * g + 0.0722 * b;
        return lum > 0.55 ? 0xFF0A1418 : Color.WHITE;
    }

    private static int misturar(int cor, int outra, float pesoOutra) {
        int r = Math.round(Color.red(cor) * (1 - pesoOutra) + Color.red(outra) * pesoOutra);
        int g = Math.round(Color.green(cor) * (1 - pesoOutra) + Color.green(outra) * pesoOutra);
        int b = Math.round(Color.blue(cor) * (1 - pesoOutra) + Color.blue(outra) * pesoOutra);
        return Color.rgb(r, g, b);
    }

    @Override protected void onSaveInstanceState(Bundle b) {
        super.onSaveInstanceState(b);
        // Trocar idioma/tema recria a tela sem perder o trabalho.
        if (campoLink != null) b.putString("link", campoLink.getText().toString());
        if (status != null) b.putString("status", status.getText().toString());
        b.putString("titulo", tituloPagina);
        b.putString("miniatura", miniaturaUrl);
        b.putString("pagina", paginaAtual);
        if (ultimoUri != null) b.putString("ultimoUri", ultimoUri.toString());
        b.putString("ultimoNome", ultimoNome);
        if (videosProntos != null && !videosProntos.isEmpty()) {
            String[] vu = new String[videosProntos.size()];
            for (int i = 0; i < vu.length; i++)
                vu[i] = videosProntos.get(i).toString();
            b.putStringArray("prontoUris", vu);
            b.putStringArray("prontoNomes",
                nomesProntos.toArray(new String[0]));
            b.putBooleanArray("prontoSelecionados", prontosSelecionados);
            b.putLong("ultimoLoteVisto", ultimoLoteVisto);
        }
        b.putInt("qualidadeLote", qualidadeLote);
        b.putInt("abaAtual", abaAtual);
        if (itensAtuais != null && !itensAtuais.isEmpty()) {
            String[] iu = new String[itensAtuais.size()];
            String[] it = new String[itensAtuais.size()];
            String[] im = new String[itensAtuais.size()];
            for (int i = 0; i < itensAtuais.size(); i++) {
                iu[i] = itensAtuais.get(i).url;
                it[i] = itensAtuais.get(i).titulo;
                im[i] = itensAtuais.get(i).miniatura;
            }
            b.putStringArray("itemUrls", iu);
            b.putStringArray("itemTitulos", it);
            b.putStringArray("itemMiniaturas", im);
            b.putBooleanArray("itemSelecionados", itensSelecionados);
            b.putBoolean("listaTruncada", listaTruncada);
        }
        if (opcoesAtuais != null && !opcoesAtuais.isEmpty()) {
            String[] urls = new String[opcoesAtuais.size()];
            String[] quals = new String[opcoesAtuais.size()];
            long[] tams = new long[opcoesAtuais.size()];
            for (int i = 0; i < opcoesAtuais.size(); i++) {
                urls[i] = opcoesAtuais.get(i).url;
                quals[i] = opcoesAtuais.get(i).qualidade;
                tams[i] = opcoesAtuais.get(i).tamanho;
            }
            b.putStringArray("opUrls", urls);
            b.putStringArray("opQuals", quals);
            b.putLongArray("opTams", tams);
        }
    }

    private void restaurarEstado(Bundle b) {
        if (campoLink == null) return;
        String link = b.getString("link");
        if (link != null) campoLink.setText(link);
        String st = b.getString("status");
        if (st != null && status != null) status.setText(st);
        tituloPagina = b.getString("titulo", "video");
        miniaturaUrl = b.getString("miniatura");
        paginaAtual = b.getString("pagina");
        String uri = b.getString("ultimoUri");
        ultimoNome = b.getString("ultimoNome");
        String[] prontoUris = b.getStringArray("prontoUris");
        if (prontoUris != null && prontoUris.length > 0) {
            String[] prontoNomes = b.getStringArray("prontoNomes");
            videosProntos = new ArrayList<>();
            nomesProntos = new ArrayList<>();
            for (int i = 0; i < prontoUris.length; i++) {
                videosProntos.add(Uri.parse(prontoUris[i]));
                nomesProntos.add(prontoNomes != null
                    && i < prontoNomes.length && prontoNomes[i] != null
                    ? prontoNomes[i] : "video");
            }
            prontosSelecionados = b.getBooleanArray("prontoSelecionados");
            if (prontosSelecionados == null
                    || prontosSelecionados.length != prontoUris.length) {
                prontosSelecionados = new boolean[prontoUris.length];
                java.util.Arrays.fill(prontosSelecionados, true);
            }
            ultimoUri = videosProntos.get(videosProntos.size() - 1);
            ultimoNome = nomesProntos.get(nomesProntos.size() - 1);
            ultimoLoteVisto = b.getLong("ultimoLoteVisto", 0);
            mostrarPronto();
        } else if (uri != null) {
            ultimoUri = Uri.parse(uri);
            videosProntos = new ArrayList<>();
            videosProntos.add(ultimoUri);
            nomesProntos = new ArrayList<>();
            nomesProntos.add(ultimoNome == null ? "video" : ultimoNome);
            prontosSelecionados = new boolean[]{true};
            mostrarPronto();
        }
        qualidadeLote = b.getInt("qualidadeLote", -1);
        mostrarAba(b.getInt("abaAtual", 0));
        String[] iu = b.getStringArray("itemUrls");
        if (iu != null && iu.length > 0) {
            String[] it = b.getStringArray("itemTitulos");
            String[] im = b.getStringArray("itemMiniaturas");
            itensAtuais = new ArrayList<>();
            for (int i = 0; i < iu.length; i++)
                itensAtuais.add(new Item(iu[i],
                    it == null ? "video" : it[i], im == null ? null : im[i]));
            itensSelecionados = b.getBooleanArray("itemSelecionados");
            if (itensSelecionados == null
                    || itensSelecionados.length != iu.length) {
                itensSelecionados = new boolean[iu.length];
                java.util.Arrays.fill(itensSelecionados, true);
            }
            listaTruncada = b.getBoolean("listaTruncada", false);
            mostrarItens();
        }
        String[] urls = b.getStringArray("opUrls");
        if (urls != null && urls.length > 0) {
            String[] quals = b.getStringArray("opQuals");
            long[] tams = b.getLongArray("opTams");
            opcoesAtuais = new ArrayList<>();
            for (int i = 0; i < urls.length; i++) {
                Opcao o = new Opcao(urls[i]);
                o.qualidade = quals == null ? null : quals[i];
                o.tamanho = tams == null ? -1 : tams[i];
                opcoesAtuais.add(o);
            }
            mostrarPrevia();
            mostrarOpcoes(opcoesAtuais, paginaAtual);
        }
    }

    private void registarOuvinte() {
        ouvinteEstado = new BroadcastReceiver() {
            @Override public void onReceive(Context c, Intent i) { sincronizarDownload(); }
        };
        android.content.IntentFilter filtro =
            new android.content.IntentFilter(DownloadService.ACAO_ESTADO);
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(ouvinteEstado, filtro, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(ouvinteEstado, filtro);
        }
    }

    @Override protected void onDestroy() {
        if (ouvinteEstado != null) {
            try { unregisterReceiver(ouvinteEstado); } catch (Exception ignored) {}
        }
        super.onDestroy();
    }

    private boolean mesmaListaPronta(String[] uris) {
        if (videosProntos == null || videosProntos.size() != uris.length)
            return false;
        for (int i = 0; i < uris.length; i++)
            if (!uris[i].equals(videosProntos.get(i).toString()))
                return false;
        return true;
    }

    private int prontosMarcadosCount() {
        int n = 0;
        if (prontosSelecionados != null)
            for (boolean b : prontosSelecionados) if (b) n++;
        return n;
    }

    private List<Uri> videosMarcados() {
        List<Uri> marcados = new ArrayList<>();
        if (videosProntos != null && prontosSelecionados != null)
            for (int i = 0; i < videosProntos.size(); i++)
                if (i < prontosSelecionados.length
                        && prontosSelecionados[i])
                    marcados.add(videosProntos.get(i));
        if (marcados.isEmpty() && videosProntos == null
                && ultimoUri != null)
            marcados.add(ultimoUri);
        return marcados;
    }

    /** Reflete na tela o download em segundo plano (serviço). */
    private void sincronizarDownload() {
        if (status == null || barra == null) return;
        if (DownloadService.ativo) {
            ocupado = true;
            baixandoNaTela = true;
            barra.setVisibility(View.VISIBLE);
            barra.setIndeterminate(DownloadService.percentagem <= 0);
            barra.setProgress(DownloadService.percentagem);
            botaoCancelar.setVisibility(View.VISIBLE);
            if (!DownloadService.textoEstado.isEmpty())
                status.setText(DownloadService.textoEstado);
        } else if (DownloadService.urisProntos != null
                && DownloadService.urisProntos.length > 0
                && (DownloadService.loteId != ultimoLoteVisto
                    || !mesmaListaPronta(DownloadService.urisProntos))) {
            ultimoLoteVisto = DownloadService.loteId;
            ocupado = false;
            baixandoNaTela = false;
            videosProntos = new ArrayList<>();
            nomesProntos = new ArrayList<>();
            for (int i = 0; i < DownloadService.urisProntos.length; i++) {
                videosProntos.add(Uri.parse(
                    DownloadService.urisProntos[i]));
                nomesProntos.add(DownloadService.nomesProntos != null
                    && i < DownloadService.nomesProntos.length
                    && DownloadService.nomesProntos[i] != null
                    ? DownloadService.nomesProntos[i] : "video");
            }
            // Todos marcados por padrão: o botão do Muse manda
            // todos de uma vez; desmarcar tira só aquele.
            prontosSelecionados = new boolean[videosProntos.size()];
            java.util.Arrays.fill(prontosSelecionados, true);
            ultimoUri = videosProntos.get(videosProntos.size() - 1);
            ultimoNome = nomesProntos.get(nomesProntos.size() - 1);
            barra.setVisibility(View.GONE);
            botaoCancelar.setVisibility(View.GONE);
            status.setText(DownloadService.textoEstado);
            adicionarAoHistorico(videosProntos, nomesProntos);
            mostrarPronto();
        } else if (baixandoNaTela && !DownloadService.ativo
                && DownloadService.uriPronto == null
                && !DownloadService.textoEstado.isEmpty()) {
            ocupado = false;
            baixandoNaTela = false;
            barra.setVisibility(View.GONE);
            botaoCancelar.setVisibility(View.GONE);
            status.setText(DownloadService.textoEstado);
        }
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
        sincronizarDownload();
        if (aguardandoAutorizacaoInstalar) {
            aguardandoAutorizacaoInstalar = false;
            if (getPackageManager().canRequestPackageInstalls()) {
                baixarEInstalarAtualizacao();
            } else if (status != null) {
                status.setText(getString(R.string.autorizacao_instalar_negada));
            }
        }
        if (cartaoPronto != null && cartaoPronto.getVisibility() == View.VISIBLE && ultimoUri != null) {
            atualizarBotaoMuse();
        }
    }

    private void tratarIntent(Intent i) {
        if (i != null && Intent.ACTION_SEND.equals(i.getAction())) {
            String t = i.getStringExtra(Intent.EXTRA_TEXT);
            String link = extrairLink(t);
            if (link != null && campoLink != null) {
                mostrarAba(0);
                campoLink.setText(link);
                status.setText(getString(R.string.link_recebido));
            }
        }
    }

    /** Vidro transparente: fundo translúcido com brilho em cima e
     *  borda clara, como os botões do navegador Dinâmico (1.5.0). */
    private GradientDrawable vidroTransparente(int cor, int raio,
            int alfa) {
        int meio = (cor & 0x00FFFFFF) | (alfa << 24);
        int topo = (misturar(cor, Color.WHITE, escuro ? 0.35f : 0.65f)
            & 0x00FFFFFF) | (Math.min(255, alfa + 40) << 24);
        int base = (misturar(cor, Color.BLACK, escuro ? 0.25f : 0.05f)
            & 0x00FFFFFF) | (alfa << 24);
        GradientDrawable g = new GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            new int[]{topo, meio, base});
        g.setCornerRadius(dp(raio));
        g.setStroke(dp(1), escuro ? 0x59FFFFFF : 0x66FFFFFF);
        return g;
    }
    private android.graphics.drawable.StateListDrawable botaoVidro(
            int cor, int alfa) {
        android.graphics.drawable.StateListDrawable estados =
            new android.graphics.drawable.StateListDrawable();
        estados.addState(new int[]{android.R.attr.state_pressed},
            vidroTransparente(misturar(cor, destaque, 0.35f), 18,
                Math.min(255, alfa + 70)));
        estados.addState(new int[]{},
            vidroTransparente(cor, 18, alfa));
        return estados;
    }
    private GradientDrawable vidro(int cor, int raio) {
        // Vidro fosco: brilho suave em cima, cor cheia embaixo.
        int topo = misturar(cor, Color.WHITE, escuro ? 0.10f : 0.55f);
        int base = misturar(cor, Color.BLACK, escuro ? 0.12f : 0.03f);
        GradientDrawable g = new GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            new int[]{topo, cor, base});
        g.setCornerRadius(dp(raio));
        g.setStroke(dp(1), borda);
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
    private Button botao(String s, boolean principal) {
        Button bt = new Button(this);
        bt.setText(s); bt.setAllCaps(false); bt.setTextSize(16);
        bt.setTextColor(principal ? sobreDestaque : textoPrincipal);
        // Botões de vidro transparente (1.5.0): o principal mantém a
        // cor de destaque translúcida; os outros deixam o fundo
        // aparecer através do vidro, como no Dinâmico.
        bt.setBackground(botaoVidro(
            principal ? this.destaque : cartao2,
            principal ? 0xC8 : (escuro ? 0x59 : 0x8C)));
        bt.setPadding(dp(14), dp(12), dp(14), dp(12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(6), 0, dp(6));
        bt.setLayoutParams(lp);
        bt.setElevation(dp(2));
        return bt;
    }
    private LinearLayout coluna() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(dp(20), dp(24), dp(20), dp(24));
        l.setBackgroundColor(fundo);
        return l;
    }
    private LinearLayout cartao() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(18), dp(16), dp(18), dp(16));
        c.setBackground(vidro(cartao, 24));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(8), 0, dp(8));
        c.setLayoutParams(lp);
        c.setElevation(dp(3));
        return c;
    }

    private void mostrarBoasVindas(final SharedPreferences p) {
        ScrollView rolagem = new ScrollView(this);
        rolagem.setBackgroundColor(fundo);
        LinearLayout raiz = coluna();
        rolagem.addView(raiz);
        raiz.addView(texto(getString(R.string.app_name), 30, textoPrincipal, true));
        raiz.addView(texto(getString(R.string.boas_vindas_texto), 17, textoSecundario, false));
        raiz.addView(texto(getString(R.string.aviso_titulo), 18, destaque, true));
        raiz.addView(texto(getString(R.string.aviso_texto), 14, textoSecundario, false));
        Button comecar = botao(getString(R.string.aceitar_continuar), true);
        comecar.setOnClickListener(v -> {
            p.edit().putBoolean("boas_vindas", true)
                .putInt("aviso_aceito_versao", VERSAO_CODIGO).apply();
            pedirNotificacoes();
            mostrarPrincipal();
        });
        raiz.addView(comecar);
        setContentView(rolagem);
    }

    private void pedirNotificacoes() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 7);
        }
    }

    private void mostrarPrincipal() {
        LinearLayout tela = new LinearLayout(this);
        tela.setOrientation(LinearLayout.VERTICAL);
        tela.setBackgroundColor(fundo);
        ScrollView rolagem = new ScrollView(this);
        rolagem.setBackgroundColor(fundo);
        rolagem.setLayoutParams(new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        LinearLayout raiz = coluna();
        rolagem.addView(raiz);
        tela.addView(rolagem);
        paginaInicio = new LinearLayout(this);
        paginaInicio.setOrientation(LinearLayout.VERTICAL);
        paginaHistorico = new LinearLayout(this);
        paginaHistorico.setOrientation(LinearLayout.VERTICAL);
        paginaHistorico.setVisibility(View.GONE);
        paginaConfig = new LinearLayout(this);
        paginaConfig.setOrientation(LinearLayout.VERTICAL);
        paginaConfig.setVisibility(View.GONE);
        raiz.addView(paginaInicio);
        raiz.addView(paginaHistorico);
        raiz.addView(paginaConfig);
        LinearLayout raizInicio = paginaInicio;

        raizInicio.addView(texto(getString(R.string.app_name), 28, textoPrincipal, true));
        raizInicio.addView(texto(getString(R.string.subtitulo), 15, textoSecundario, false));
        raizInicio.addView(linhaRedesSociais());

        LinearLayout c = cartao();
        campoLink = new EditText(this);
        campoLink.setHint(getString(R.string.hint_link));
        campoLink.setHintTextColor(textoSecundario);
        campoLink.setTextColor(textoPrincipal);
        campoLink.setTextSize(16);
        campoLink.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        campoLink.setBackground(vidro(cartao2, 16));
        campoLink.setPadding(dp(14), dp(14), dp(14), dp(14));
        c.addView(campoLink);

        Button colar = botao(getString(R.string.colar_link), false);
        colar.setOnClickListener(v -> colar());
        c.addView(colar);
        Button limpar = botao(getString(R.string.limpar), false);
        limpar.setOnClickListener(v -> { campoLink.setText(""); listaOpcoes.removeAllViews(); opcoesAtuais = null; itensAtuais = null; cartaoPrevia.setVisibility(View.GONE); status.setText(getString(R.string.pronto)); });
        c.addView(limpar);
        Button buscar = botao(getString(R.string.buscar_video), true);
        buscar.setOnClickListener(v -> buscar());
        c.addView(buscar);
        raizInicio.addView(c);

        LinearLayout c2 = cartao();
        status = texto(getString(R.string.pronto_cola), 16, textoPrincipal, false);
        c2.addView(status);
        barra = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        barra.setMax(100); barra.setProgress(0);
        barra.setVisibility(View.GONE);
        c2.addView(barra);
        botaoCancelar = botao(getString(R.string.cancelar_download), false);
        botaoCancelar.setVisibility(View.GONE);
        botaoCancelar.setOnClickListener(v -> { cancelarDownload(); });
        c2.addView(botaoCancelar);
        raizInicio.addView(c2);

        cartaoPrevia = cartao();
        cartaoPrevia.setVisibility(View.GONE);
        imagemPrevia = new ImageView(this);
        imagemPrevia.setAdjustViewBounds(true);
        imagemPrevia.setScaleType(ImageView.ScaleType.CENTER_CROP);
        imagemPrevia.setBackground(vidro(cartao2, 16));
        LinearLayout.LayoutParams lpImg = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(190));
        lpImg.setMargins(0, 0, 0, dp(10));
        imagemPrevia.setLayoutParams(lpImg);
        cartaoPrevia.addView(imagemPrevia);
        textoTituloVideo = texto("", 17, textoPrincipal, true);
        cartaoPrevia.addView(textoTituloVideo);
        raizInicio.addView(cartaoPrevia);

        listaOpcoes = new LinearLayout(this);
        listaOpcoes.setOrientation(LinearLayout.VERTICAL);
        raizInicio.addView(listaOpcoes);

        cartaoPronto = cartao();
        cartaoPronto.setVisibility(View.GONE);
        raizInicio.addView(cartaoPronto);

        paginaConfig.addView(texto(getString(R.string.configuracoes),
            24, textoPrincipal, true));
        paginaConfig.addView(cartaoConfiguracoes());

        LinearLayout c3 = cartao();
        c3.addView(texto(getString(R.string.aplicativo_versao, VERSAO_NOME), 16, destaque, true));
        Button atualizacoes = botao(getString(R.string.procurar_atualizacoes), false);
        atualizacoes.setOnClickListener(v -> procurarAtualizacoes());
        c3.addView(atualizacoes);
        Button novidades = botao(getString(R.string.o_que_mudou), false);
        novidades.setOnClickListener(v -> mostrarNovidades());
        c3.addView(novidades);
        Button feedback = botao(getString(R.string.enviar_feedback), false);
        feedback.setOnClickListener(v -> mostrarFeedback());
        c3.addView(feedback);
        paginaConfig.addView(c3);
        paginaConfig.addView(texto(getString(R.string.limites), 13,
            textoSecundario, false));
        tela.addView(barraInferior());
        setContentView(tela);
        mostrarAba(abaAtual);
    }

    /** Submenu inferior de vidro transparente (1.5.0): casinha
     *  (Início), relógio com seta (Histórico) e engrenagem
     *  (Configurações), como o Dinâmico. */
    private LinearLayout barraInferior() {
        LinearLayout barra = new LinearLayout(this);
        barra.setOrientation(LinearLayout.HORIZONTAL);
        barra.setGravity(Gravity.CENTER);
        barra.setPadding(dp(8), dp(6), dp(8), dp(6));
        barra.setBackground(vidroTransparente(cartao,
            28, escuro ? 0x8C : 0xB3));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(14), dp(4), dp(14), dp(12));
        barra.setLayoutParams(lp);
        barra.setElevation(dp(6));
        String[] nomes = {getString(R.string.aba_inicio),
            getString(R.string.aba_historico),
            getString(R.string.configuracoes)};
        abasInferiores = new LinearLayout[3];
        iconesAbas = new ImageView[3];
        rotulosAbas = new TextView[3];
        for (int i = 0; i < 3; i++) {
            final int aba = i;
            LinearLayout item = new LinearLayout(this);
            item.setOrientation(LinearLayout.VERTICAL);
            item.setGravity(Gravity.CENTER);
            item.setPadding(dp(6), dp(6), dp(6), dp(6));
            item.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            item.setClickable(true);
            item.setFocusable(true);
            ImageView icone = new ImageView(this);
            icone.setLayoutParams(new LinearLayout.LayoutParams(
                dp(28), dp(28)));
            item.addView(icone);
            TextView rotulo = texto(nomes[i], 13, textoSecundario, true);
            rotulo.setGravity(Gravity.CENTER);
            item.addView(rotulo);
            item.setOnClickListener(v -> mostrarAba(aba));
            abasInferiores[i] = item;
            iconesAbas[i] = icone;
            rotulosAbas[i] = rotulo;
            barra.addView(item);
        }
        return barra;
    }

    private void mostrarAba(int aba) {
        abaAtual = aba;
        if (paginaInicio == null) return;
        paginaInicio.setVisibility(aba == 0 ? View.VISIBLE : View.GONE);
        paginaHistorico.setVisibility(
            aba == 1 ? View.VISIBLE : View.GONE);
        paginaConfig.setVisibility(aba == 2 ? View.VISIBLE : View.GONE);
        if (aba == 1) atualizarPaginaHistorico();
        if (abasInferiores == null) return;
        for (int i = 0; i < 3; i++) {
            boolean ativa = i == aba;
            abasInferiores[i].setBackground(ativa
                ? vidroTransparente(destaque, 22, escuro ? 0x73 : 0x59)
                : null);
            iconesAbas[i].setImageBitmap(desenharIconeAba(i,
                ativa ? destaque : textoSecundario));
            rotulosAbas[i].setTextColor(
                ativa ? destaque : textoSecundario);
        }
    }

    /** Ícones desenhados: casinha, histórico (relógio com seta de
     *  voltar) e engrenagem. */
    private Bitmap desenharIconeAba(int tipo, int cor) {
        int tam = dp(28);
        Bitmap bmp = Bitmap.createBitmap(tam, tam,
            Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(bmp);
        Paint pincel = new Paint(Paint.ANTI_ALIAS_FLAG);
        pincel.setColor(cor);
        pincel.setStyle(Paint.Style.STROKE);
        pincel.setStrokeWidth(dp(2));
        pincel.setStrokeCap(Paint.Cap.ROUND);
        pincel.setStrokeJoin(Paint.Join.ROUND);
        float u = tam / 24f;
        android.graphics.Path caminho = new android.graphics.Path();
        if (tipo == 0) {
            caminho.moveTo(4 * u, 11 * u);
            caminho.lineTo(12 * u, 4 * u);
            caminho.lineTo(20 * u, 11 * u);
            caminho.moveTo(6 * u, 9.5f * u);
            caminho.lineTo(6 * u, 20 * u);
            caminho.lineTo(18 * u, 20 * u);
            caminho.lineTo(18 * u, 9.5f * u);
            caminho.moveTo(10 * u, 20 * u);
            caminho.lineTo(10 * u, 14.5f * u);
            caminho.lineTo(14 * u, 14.5f * u);
            caminho.lineTo(14 * u, 20 * u);
            cv.drawPath(caminho, pincel);
        } else if (tipo == 1) {
            RectF arco = new RectF(4.5f * u, 4.5f * u,
                19.5f * u, 19.5f * u);
            cv.drawArc(arco, 120, 300, false, pincel);
            caminho.moveTo(3.2f * u, 12 * u);
            caminho.lineTo(6.8f * u, 8.6f * u);
            caminho.lineTo(8.6f * u, 12.4f * u);
            caminho.moveTo(12 * u, 8 * u);
            caminho.lineTo(12 * u, 12.5f * u);
            caminho.lineTo(15.5f * u, 14.5f * u);
            cv.drawPath(caminho, pincel);
        } else {
            for (int i = 0; i < 8; i++) {
                double ang = Math.PI * i / 4;
                float x1 = (float) (12 + 6.2 * Math.cos(ang)) * u;
                float y1 = (float) (12 + 6.2 * Math.sin(ang)) * u;
                float x2 = (float) (12 + 9.2 * Math.cos(ang)) * u;
                float y2 = (float) (12 + 9.2 * Math.sin(ang)) * u;
                cv.drawLine(x1, y1, x2, y2, pincel);
            }
            cv.drawCircle(12 * u, 12 * u, 6.4f * u, pincel);
            cv.drawCircle(12 * u, 12 * u, 2.6f * u, pincel);
        }
        return bmp;
    }

    // ---------- Histórico de baixados (1.5.0) ----------
    // Guardado nas preferências: uri, nome e hora de cada vídeo
    // baixado. Ao enviar ao Muse (lotes de até 10), os enviados
    // saem do histórico; os restantes ficam para o próximo lote,
    // até zerar. Sair do histórico NÃO apaga o arquivo baixado.

    private List<String[]> carregarHistorico() {
        List<String[]> lista = new ArrayList<>();
        String bruto = Preferencias.prefs(this)
            .getString("historico_videos", "");
        if (bruto == null || bruto.isEmpty()) return lista;
        for (String linha : bruto.split("\n")) {
            String[] partes = linha.split("\t", -1);
            if (partes.length >= 2 && !partes[0].isEmpty())
                lista.add(partes);
        }
        return lista;
    }

    private void guardarHistorico(List<String[]> lista) {
        StringBuilder sb = new StringBuilder();
        for (String[] e : lista) {
            if (sb.length() > 0) sb.append('\n');
            sb.append(e[0]).append('\t')
              .append(e[1].replace('\t', ' ').replace('\n', ' '))
              .append('\t')
              .append(e.length > 2 ? e[2] : "0");
        }
        Preferencias.prefs(this).edit()
            .putString("historico_videos", sb.toString()).apply();
    }

    private void adicionarAoHistorico(List<Uri> uris,
            List<String> nomes) {
        if (uris == null || uris.isEmpty()) return;
        List<String[]> lista = carregarHistorico();
        java.util.Set<String> existentes = new java.util.HashSet<>();
        for (String[] e : lista) existentes.add(e[0]);
        boolean mudou = false;
        for (int i = 0; i < uris.size(); i++) {
            String uri = uris.get(i).toString();
            if (existentes.contains(uri)) continue;
            String nome = nomes != null && i < nomes.size()
                && nomes.get(i) != null ? nomes.get(i) : "video";
            lista.add(new String[]{uri, nome,
                String.valueOf(System.currentTimeMillis())});
            existentes.add(uri);
            mudou = true;
        }
        if (mudou) guardarHistorico(lista);
        if (abaAtual == 1) atualizarPaginaHistorico();
    }

    private void removerDoHistorico(List<Uri> uris) {
        if (uris == null || uris.isEmpty()) return;
        java.util.Set<String> sair = new java.util.HashSet<>();
        for (Uri u : uris) sair.add(u.toString());
        List<String[]> lista = carregarHistorico();
        List<String[]> ficam = new ArrayList<>();
        for (String[] e : lista)
            if (!sair.contains(e[0])) ficam.add(e);
        guardarHistorico(ficam);
        historicoDesmarcados.removeAll(sair);
        // Também desmarca no cartão de prontos, para não reenviar.
        if (videosProntos != null && prontosSelecionados != null) {
            boolean mexeu = false;
            for (int i = 0; i < videosProntos.size(); i++)
                if (sair.contains(videosProntos.get(i).toString())
                        && prontosSelecionados[i]) {
                    prontosSelecionados[i] = false;
                    mexeu = true;
                }
            if (mexeu && cartaoPronto != null
                    && cartaoPronto.getVisibility() == View.VISIBLE)
                mostrarPronto();
        }
        if (abaAtual == 1) atualizarPaginaHistorico();
    }

    private void atualizarPaginaHistorico() {
        if (paginaHistorico == null) return;
        paginaHistorico.removeAllViews();
        final List<String[]> lista = carregarHistorico();
        paginaHistorico.addView(texto(getString(R.string.aba_historico),
            24, textoPrincipal, true));
        paginaHistorico.addView(texto(
            getString(R.string.historico_desc), 14,
            textoSecundario, false));
        LinearLayout c = cartao();
        if (lista.isEmpty()) {
            c.addView(texto(getString(R.string.historico_vazio), 16,
                textoPrincipal, false));
            paginaHistorico.addView(c);
            return;
        }
        int marcados = 0;
        for (String[] e : lista)
            if (!historicoDesmarcados.contains(e[0])) marcados++;
        c.addView(texto(getString(R.string.historico_total,
            lista.size()), 16, destaque, true));
        Button todos = botao(getString(R.string.selecionar_todos), false);
        todos.setOnClickListener(v -> {
            historicoDesmarcados.clear();
            atualizarPaginaHistorico();
        });
        c.addView(todos);
        Button nenhum = botao(getString(R.string.selecionar_nenhum),
            false);
        nenhum.setOnClickListener(v -> {
            for (String[] e : carregarHistorico())
                historicoDesmarcados.add(e[0]);
            atualizarPaginaHistorico();
        });
        c.addView(nenhum);
        for (int i = 0; i < lista.size(); i++) {
            final String[] entrada = lista.get(i);
            CheckBox caixa = new CheckBox(this);
            caixa.setText((i + 1) + ". " + entrada[1]);
            caixa.setTextSize(15);
            caixa.setTextColor(textoPrincipal);
            caixa.setChecked(!historicoDesmarcados.contains(entrada[0]));
            caixa.setOnCheckedChangeListener((v, marcado) -> {
                if (marcado) historicoDesmarcados.remove(entrada[0]);
                else historicoDesmarcados.add(entrada[0]);
                atualizarPaginaHistorico();
            });
            c.addView(caixa);
        }
        int lote = Math.min(marcados, LIMITE_ENVIO_MUSE);
        Button enviar = botao(lote > 0
            ? getString(R.string.historico_enviar_lote, lote)
            : getString(R.string.enviar_muse_nenhum), true);
        enviar.setEnabled(lote > 0 && museInstalado());
        enviar.setAlpha(enviar.isEnabled() ? 1f : 0.45f);
        enviar.setOnClickListener(v -> enviarHistoricoParaMuse());
        c.addView(enviar);
        if (!museInstalado())
            c.addView(texto(getString(R.string.sem_muse), 14,
                textoSecundario, false));
        else if (marcados > LIMITE_ENVIO_MUSE)
            c.addView(texto(getString(R.string.historico_lotes_aviso,
                marcados - LIMITE_ENVIO_MUSE), 14,
                textoSecundario, false));
        Button limpar = botao(getString(R.string.historico_limpar),
            false);
        limpar.setOnClickListener(v -> new AlertDialog.Builder(this)
            .setTitle(getString(R.string.aba_historico))
            .setMessage(getString(R.string.historico_limpar_confirma))
            .setPositiveButton(getString(R.string.historico_limpar),
                (d, q) -> {
                    guardarHistorico(new ArrayList<String[]>());
                    historicoDesmarcados.clear();
                    atualizarPaginaHistorico();
                })
            .setNegativeButton(getString(R.string.cancelar), null)
            .show());
        c.addView(limpar);
        paginaHistorico.addView(c);
    }

    /** Envia ao Muse o próximo lote: até 10 marcados, na ordem do
     *  histórico. Os enviados saem do histórico; o resto fica para
     *  o próximo lote, até zerar. */
    private void enviarHistoricoParaMuse() {
        List<Uri> lote = new ArrayList<>();
        for (String[] e : carregarHistorico()) {
            if (historicoDesmarcados.contains(e[0])) continue;
            if (lote.isEmpty()) ultimoNome = e[1];
            lote.add(Uri.parse(e[0]));
            if (lote.size() >= LIMITE_ENVIO_MUSE) break;
        }
        if (lote.isEmpty() || !museInstalado()) return;
        try {
            for (Uri uri : lote)
                grantUriPermission(LojaMuse.PACOTE_ANDROID, uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(intentEnviar(lote, true));
            removerDoHistorico(lote);
            int restam = carregarHistorico().size();
            Toast.makeText(this, restam > 0
                ? getString(R.string.historico_enviados_restam,
                    lote.size(), restam)
                : getString(R.string.historico_enviados_zero,
                    lote.size()), Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            Toast.makeText(this, getString(R.string.limite_envio_muse,
                lote.size()), Toast.LENGTH_LONG).show();
        }
    }

    private LinearLayout cartaoConfiguracoes() {
        LinearLayout c = cartao();
        c.addView(texto(getString(R.string.configuracoes), 16, destaque, true));
        Button idioma = botao(getString(R.string.idioma) + ": " + nomeIdiomaAtual(), false);
        idioma.setOnClickListener(v -> escolherIdioma());
        c.addView(idioma);
        Button tema = botao(getString(R.string.tema) + ": " + nomeTemaAtual(), false);
        tema.setOnClickListener(v -> escolherTema());
        c.addView(tema);
        LinearLayout linha = new LinearLayout(this);
        linha.setOrientation(LinearLayout.HORIZONTAL);
        linha.setGravity(Gravity.CENTER_VERTICAL);
        TextView rotulo = texto(getString(R.string.cores_dinamicas), 16, textoPrincipal, false);
        rotulo.setLayoutParams(new LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        linha.addView(rotulo);
        Switch interruptor = new Switch(this);
        interruptor.setChecked(Preferencias.coresDinamicas(this));
        interruptor.setOnCheckedChangeListener((v, ligado) -> {
            Preferencias.prefs(this).edit().putBoolean("cores_dinamicas", ligado).apply();
            recreate();
        });
        linha.addView(interruptor);
        c.addView(linha);
        c.addView(texto(getString(R.string.cores_dinamicas_desc), 13, textoSecundario, false));
        Button aviso = botao(getString(R.string.aviso_configuracoes), false);
        aviso.setOnClickListener(v -> mostrarAviso(false));
        c.addView(aviso);
        return c;
    }

    private String nomeIdiomaAtual() {
        String i = Preferencias.idioma(this);
        if ("pt".equals(i)) return "Português";
        if ("en".equals(i)) return "English";
        if ("es".equals(i)) return "Español";
        return getString(R.string.idioma_sistema);
    }

    private void escolherIdioma() {
        final String[] valores = {Preferencias.IDIOMA_SISTEMA, "pt", "en", "es"};
        String[] nomes = {getString(R.string.idioma_sistema),
            "Português", "English", "Español"};
        int atual = 0;
        for (int i = 0; i < valores.length; i++)
            if (valores[i].equals(Preferencias.idioma(this))) atual = i;
        new AlertDialog.Builder(this)
            .setTitle(getString(R.string.idioma))
            .setSingleChoiceItems(nomes, atual, (d, qual) -> {
                Preferencias.prefs(this).edit()
                    .putString("idioma", valores[qual]).apply();
                d.dismiss();
                recreate();
            })
            .setNegativeButton(getString(R.string.cancelar), null)
            .show();
    }

    private String nomeTemaAtual() {
        String t = Preferencias.tema(this);
        if (Preferencias.TEMA_CLARO.equals(t)) return getString(R.string.tema_claro);
        if (Preferencias.TEMA_ESCURO.equals(t)) return getString(R.string.tema_escuro);
        return getString(R.string.tema_automatico);
    }

    private void escolherTema() {
        final String[] valores = {Preferencias.TEMA_AUTOMATICO,
            Preferencias.TEMA_CLARO, Preferencias.TEMA_ESCURO};
        String[] nomes = {getString(R.string.tema_automatico),
            getString(R.string.tema_claro), getString(R.string.tema_escuro)};
        int atual = 0;
        for (int i = 0; i < valores.length; i++)
            if (valores[i].equals(Preferencias.tema(this))) atual = i;
        new AlertDialog.Builder(this)
            .setTitle(getString(R.string.tema))
            .setSingleChoiceItems(nomes, atual, (d, qual) -> {
                Preferencias.prefs(this).edit()
                    .putString("tema", valores[qual]).apply();
                d.dismiss();
                recreate();
            })
            .setNegativeButton(getString(R.string.cancelar), null)
            .show();
    }

    private void cancelarDownload() {
        status.setText(getString(R.string.cancelando));
        Intent i = new Intent(this, DownloadService.class);
        i.setAction(DownloadService.ACAO_CANCELAR);
        startService(i);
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
        bloco.setBackground(vidro(cartao2, 20));
        bloco.setPadding(dp(10), dp(12), dp(10), dp(12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(dp(5), 0, dp(5), 0);
        bloco.setLayoutParams(lp);
        ImageButton icone = new ImageButton(this);
        icone.setImageBitmap(iconeRedeSocial(tiktok));
        icone.setBackgroundColor(Color.TRANSPARENT);
        icone.setContentDescription(getString(tiktok ? R.string.tiktok_lucas : R.string.instagram_lucas));
        LinearLayout.LayoutParams lpI = new LinearLayout.LayoutParams(dp(56), dp(56));
        icone.setLayoutParams(lpI);
        bloco.addView(icone);
        TextView nome = texto(tiktok ? "TikTok" : "Instagram", 16, textoPrincipal, true);
        nome.setGravity(Gravity.CENTER);
        bloco.addView(nome);
        TextView arroba = texto("@lucasdssoaresrs", 12, textoSecundario, false);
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
            tinta.setColor(textoPrincipal);
            tinta.setTextSize(130f);
            tinta.setTypeface(Typeface.DEFAULT_BOLD);
            tinta.setTextAlign(Paint.Align.CENTER);
            cv.drawText("\u266A", tam / 2f, tam / 2f + 46f, tinta);
        } else {
            tinta.setStyle(Paint.Style.STROKE);
            tinta.setStrokeWidth(13f);
            tinta.setColor(textoPrincipal);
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
            Toast.makeText(this, getString(R.string.nao_consegui_abrir, endereco), Toast.LENGTH_LONG).show();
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
                    status.setText(getString(R.string.link_colado));
                    buscar();
                    return;
                }
            }
        } catch (Exception ignored) {}
        campoLink.requestFocus();
        status.setText(getString(R.string.nao_achei_copiado));
    }

    static String extrairLink(String t) {
        if (t == null) return null;
        Matcher m = Pattern.compile("https?://[^\\s\"'<>]+").matcher(t);
        return m.find() ? m.group().replaceAll("[),.]+$", "") : null;
    }

    private void ui(Runnable r) { runOnUiThread(r); }
    private void dizer(String s) { ui(() -> status.setText(s)); }

    private HttpURLConnection abrir(String endereco, String ua, String referer) throws Exception {
        return Extrator.abrir(endereco, ua, referer);
    }

    private void buscar() {
        if (ocupado) { dizer(getString(R.string.espera_busca)); return; }
        final String link = extrairLink(campoLink.getText().toString());
        if (link == null) { dizer(getString(R.string.cola_link_valido)); return; }
        campoLink.setText(link);
        ocupado = true;
        ui(() -> { listaOpcoes.removeAllViews(); cartaoPrevia.setVisibility(View.GONE); cartaoPronto.setVisibility(View.GONE);
                   barra.setVisibility(View.VISIBLE); barra.setIndeterminate(true); });
        dizer(getString(R.string.procurando_video));
        new Thread(() -> {
            try {
                ResultadoBusca r = procurar(link);
                if (r.itens != null && !r.itens.isEmpty()) {
                    // Página principal/listagem: todos os vídeos dela.
                    itensAtuais = r.itens;
                    itensSelecionados = new boolean[r.itens.size()];
                    java.util.Arrays.fill(itensSelecionados, true);
                    listaTruncada = r.truncada;
                    opcoesAtuais = null;
                    paginaAtual = link;
                    dizer(getString(R.string.achei_videos_pagina, r.itens.size()));
                    ui(this::mostrarItens);
                } else if (r.opcoes.isEmpty()) {
                    dizer(getString(R.string.nao_achei_arquivo));
                } else {
                    itensAtuais = null;
                    dizer(getString(R.string.achei_opcoes, r.opcoes.size()));
                    opcoesAtuais = r.opcoes; paginaAtual = link;
                    ui(() -> { mostrarPrevia(); mostrarOpcoes(r.opcoes, link); });
                }
            } catch (Exception e) {
                dizer(getString(R.string.nao_consegui_abrir_link, mensagem(e)));
            } finally {
                if (!DownloadService.ativo) {
                    ocupado = false;
                    ui(() -> { barra.setIndeterminate(false); barra.setVisibility(View.GONE); });
                }
            }
        }).start();
    }

    static class ResultadoBusca {
        List<Opcao> opcoes = new ArrayList<>();
        List<Item> itens;
        boolean truncada;
    }

    private ResultadoBusca procurar(String link) throws Exception {
        ResultadoBusca resultado = new ResultadoBusca();
        Map<String, Opcao> mapa = new LinkedHashMap<>();
        boolean especifico = ehPaginaVideoEspecifico(link);
        String idYt = Extrator.idYoutube(link);
        Exception ultimoErro = null;
        for (String ua : new String[]{UA_CELULAR, UA_COMPUTADOR}) {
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
                if (codigo >= 400) { ultimoErro = new Exception(getString(R.string.site_respondeu, codigo)); c.disconnect(); continue; }
                String html = lerTexto(c.getInputStream(), 4_000_000);
                c.disconnect();
                tituloPagina = tituloDoHtml(html);
                miniaturaUrl = miniaturaDoHtml(html, enderecoFinal);
                if (!especifico) {
                    List<Item> itens = extrairItens(html, enderecoFinal);
                    if (itens.size() >= 2) {
                        resultado.itens = itens;
                        resultado.truncada = itens.size() >= 100;
                        return resultado;
                    }
                    Map<String, Opcao> midias = new LinkedHashMap<>();
                    extrairDoHtml(html, enderecoFinal, midias);
                    List<Item> diretos = itensDiretos(midias);
                    if (diretos.size() >= 2) {
                        resultado.itens = diretos;
                        return resultado;
                    }
                    if (itens.size() == 1 && midias.isEmpty()) {
                        resultado.itens = itens;
                        return resultado;
                    }
                    mapa.putAll(midias);
                } else {
                    extrairDoHtml(html, enderecoFinal, mapa);
                }
                if (!mapa.isEmpty()) break;
            } catch (Exception e) { ultimoErro = e; }
        }
        if (idYt != null && mapa.isEmpty()) {
            // YouTube não entrega arquivo na página: as qualidades
            // progressivas são resolvidas na hora de baixar.
            for (String q : new String[]{"720p", "360p"}) {
                Opcao o = new Opcao(link);
                o.qualidade = q;
                resultado.opcoes.add(o);
            }
            return resultado;
        }
        if (mapa.isEmpty() && ultimoErro != null && ehArquivoVideo(link)) adicionar(mapa, link);
        List<Opcao> lista = new ArrayList<>(mapa.values());
        for (Opcao o : lista) { o.qualidade = qualidadeDe(o); o.tamanho = tamanhoRemoto(o.url, link); }
        Map<String, Opcao> unicas = new LinkedHashMap<>();
        for (Opcao o : lista) {
            String chave = o.tamanho > 0 ? rotulo(o) + "|" + o.tamanho : o.url;
            if (!unicas.containsKey(chave)) unicas.put(chave, o);
        }
        lista = new ArrayList<>(unicas.values());
        lista.sort((a, b) -> Long.compare(b.tamanho, a.tamanho));
        if (lista.size() > 12) lista = lista.subList(0, 12);
        resultado.opcoes = lista;
        return resultado;
    }

    /** Link de UM vídeo (não listagem): relacionados não viram fila. */
    private boolean ehPaginaVideoEspecifico(String link) {
        if (Extrator.ehPaginacao(link)) return false;
        String s = link.toLowerCase(Locale.ROOT);
        if (s.contains("youtube.com/playlist")) return false;
        if (Extrator.idYoutube(link) != null) return true;
        if (Extrator.ehVideoXvideos(s)) return true;
        return s.contains("tiktok.com/@") && s.contains("/video/")
            || s.contains("instagram.com/reel/") || s.contains("instagram.com/p/")
            || s.matches(".*vimeo\\.com/\\d+.*")
            || s.contains("dailymotion.com/video/")
            || s.contains("facebook.com/watch") || (s.contains("/videos/") && !s.matches(".*/videos/\\d+/?([?#].*)?$"));
    }

    /**
     * Agrupa arquivos diretos por vídeo (qualidades/variantes do
     * mesmo vídeo juntas, incluindo master e variantes HLS como
     * "144p.av1.mp4.m3u8" ... "1080p.av1.mp4.m3u8"). O item guarda
     * todos os endereços candidatos; na hora de baixar, a qualidade
     * escolhida decide qual usar.
     */
    private List<Item> itensDiretos(Map<String, Opcao> midias) {
        Map<String, Item> grupos = new LinkedHashMap<>();
        for (Opcao o : midias.values()) {
            if (Extrator.ehPrevia(o.url)) continue;
            String nome = nomeDoEndereco(o.url);
            String pasta = "";
            try {
                String caminho = new URL(o.url).getPath();
                pasta = caminho.substring(0, caminho.lastIndexOf('/') + 1);
            } catch (Exception ignored) {}
            String chave = pasta.toLowerCase(Locale.ROOT) + "|"
                + nome.toLowerCase(Locale.ROOT)
                    .replaceAll("(2160|1440|1080|720|540|480|360|240|144)p?", "")
                    .replaceAll("av1|h264|h265|hevc|vp9|mp4|webm|m3u8|mov|mkv", "")
                    .replaceAll("master|playlist|index|main", "")
                    .replaceAll("[^a-z0-9]", "");
            Item existente = grupos.get(chave);
            if (existente == null) {
                String titulo = nome
                    .replaceAll("(?i)(2160|1440|1080|720|540|480|360|240|144)p", "")
                    .replaceAll("(?i)\\.(av1|h264|h265|hevc|vp9|mp4|webm|m3u8|mov|mkv)", "")
                    .replaceAll("[._-]+", " ").replaceAll("\\s+", " ").trim();
                if (titulo.isEmpty()) titulo = nome;
                grupos.put(chave, new Item(o.url, titulo, null));
            } else if (!existente.url.contains(o.url)) {
                existente.url = existente.url + "\n" + o.url;
            }
        }
        return new ArrayList<>(grupos.values());
    }

    /**
     * Todos os vídeos da página colada (só ela, sem seguir para
     * outras páginas): dados do YouTube na página e links de vídeo
     * com título/miniatura dos outros sites.
     */
    private List<Item> extrairItens(String html, String base) {
        List<Item> itens = new ArrayList<>();
        for (Extrator.ItemPagina i : Extrator.extrairItensPagina(html, base))
            itens.add(new Item(i.url, i.titulo, i.miniatura));
        if (itens.size() < 2) {
            Map<String, Item> mapa = new LinkedHashMap<>();
            extrairItensYoutube(html, mapa);
            for (Item i : mapa.values()) {
                boolean existe = false;
                for (Item e : itens) if (e.url.equals(i.url)) existe = true;
                if (!existe) itens.add(i);
            }
        }
        return itens;
    }

    private void extrairItensYoutube(String html, Map<String, Item> mapa) {
        // Página móvel do YouTube escapa as aspas como \x22 etc.
        Matcher hex = Pattern.compile("\\\\x([0-9a-fA-F]{2})").matcher(html);
        StringBuffer sb = new StringBuffer();
        while (hex.find()) {
            hex.appendReplacement(sb, Matcher.quoteReplacement(
                String.valueOf((char) Integer.parseInt(hex.group(1), 16))));
        }
        hex.appendTail(sb);
        html = sb.toString();
        Matcher m = Pattern.compile("\"videoId\":\"([A-Za-z0-9_-]{6,20})\"")
            .matcher(html);
        while (m.find() && mapa.size() < 100) {
            String id = m.group(1);
            String chave = "yt:" + id;
            if (mapa.containsKey(chave)) continue;
            int ini = Math.max(0, m.start() - 200);
            int fim = Math.min(html.length(), m.end() + 2500);
            String janela = html.substring(ini, fim);
            String titulo = null;
            Matcher t = Pattern.compile(
                "\"title\":\\{(?:\"runs\":\\[\\{\"text\":\"((?:[^\"\\\\]|\\\\.)*)\"|\"simpleText\":\"((?:[^\"\\\\]|\\\\.)*)\")")
                .matcher(janela);
            if (t.find()) titulo = decodificarJson(
                t.group(1) != null ? t.group(1) : t.group(2));
            if (titulo == null || titulo.trim().isEmpty()) continue;
            titulo = titulo.replaceAll("\\s+", " ").trim();
            if (titulo.length() > 120) titulo = titulo.substring(0, 120);
            mapa.put(chave, new Item(
                "https://www.youtube.com/watch?v=" + id, titulo,
                "https://i.ytimg.com/vi/" + id + "/hqdefault.jpg"));
        }
    }

    private boolean ehLinkDeVideo(String endereco) {
        String s = endereco.toLowerCase(Locale.ROOT);
        if (Extrator.idYoutube(endereco) != null) return true;
        if (ehArquivoVideo(endereco)) return true;
        return s.contains("tiktok.com/@") && s.contains("/video/")
            || s.contains("instagram.com/reel/")
            || s.matches(".*vimeo\\.com/\\d+.*")
            || s.contains("dailymotion.com/video/")
            || s.contains("/video/") || s.contains("/videos/")
            || s.contains("/watch/") || s.contains("/assistir/")
            || s.contains("/filme/") || s.contains("watch?v=");
    }

    private String atributo(String attrs, String nome) {
        Matcher m = Pattern.compile(
            "(?i)\\b" + nome + "\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)')").matcher(attrs);
        if (!m.find()) return null;
        return m.group(1) != null ? m.group(1) : m.group(2);
    }

    private String primeiroNaoVazio(String... valores) {
        for (String v : valores)
            if (v != null && !v.trim().isEmpty() && !v.startsWith("data:")) return v;
        return null;
    }

    static String decodificarJson(String t) {
        if (t == null) return null;
        String r = t.replace("\\\"", "\"").replace("\\/", "/")
            .replace("\\n", " ").replace("\\u0026", "&");
        Matcher m = Pattern.compile("\\\\u([0-9a-fA-F]{4})").matcher(r);
        StringBuffer sb = new StringBuffer();
        while (m.find()) {
            m.appendReplacement(sb, Matcher.quoteReplacement(
                String.valueOf((char) Integer.parseInt(m.group(1), 16))));
        }
        m.appendTail(sb);
        return sb.toString().replace("\\\\", "\\");
    }

    private boolean ehArquivoVideo(String u) {
        return Extrator.ehArquivoVideo(u);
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
        // Endereço inteiro, sem cortar extensão dupla (.mp4.m3u8):
        // cortar virava playlist salva como .mp4 corrompido (1.4.1).
        for (String u : Extrator.extrairMidias(html, base)) adicionar(mapa, u);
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

    private String qualidadeDe(Opcao o) {
        String s = o.url.toLowerCase(Locale.ROOT);
        for (String cand : new String[]{"2160","1440","1080","720","540","480","360","240"}) {
            if (s.contains(cand + "p") || s.contains(cand + "x") || s.contains("_" + cand) || s.contains("-" + cand)) return cand + "p";
        }
        return null;
    }

    private String rotulo(Opcao o) {
        String s = o.url.toLowerCase(Locale.ROOT);
        String formato = o.hls ? getString(R.string.transmissao_hls)
            : (s.contains(".webm") ? "WebM" : "MP4");
        return (o.qualidade != null ? o.qualidade + " · " : "") + formato;
    }


    private String nomeQualidadeLote() {
        if (qualidadeLote == 720) return getString(R.string.qualidade_720);
        if (qualidadeLote == 480) return getString(R.string.qualidade_480);
        if (qualidadeLote == 1) return getString(R.string.qualidade_menor);
        return getString(R.string.qualidade_melhor);
    }

    private int selecionadosCount() {
        int n = 0;
        if (itensSelecionados != null)
            for (boolean b : itensSelecionados) if (b) n++;
        return n;
    }

    /** Lista de todos os vídeos da página, com prévia e nome. */
    private void mostrarItens() {
        if (itensAtuais == null || listaOpcoes == null) return;
        listaOpcoes.removeAllViews();
        cartaoPrevia.setVisibility(View.GONE);
        LinearLayout cab = cartao();
        cab.addView(texto(getString(R.string.videos_desta_pagina,
            itensAtuais.size()), 18, destaque, true));
        cab.addView(texto(getString(listaTruncada
            ? R.string.pagina_truncada : R.string.pagina_so_esta),
            13, textoSecundario, false));
        cab.addView(texto(getString(R.string.qualidade_lote), 15,
            textoPrincipal, true));
        int[] valores = {-1, 720, 480, 1};
        String[] nomes = {getString(R.string.qualidade_melhor),
            getString(R.string.qualidade_720),
            getString(R.string.qualidade_480),
            getString(R.string.qualidade_menor)};
        for (int i = 0; i < valores.length; i++) {
            final int valor = valores[i];
            Button bt = botao((qualidadeLote == valor ? "● " : "○ ") + nomes[i],
                qualidadeLote == valor);
            bt.setOnClickListener(v -> { qualidadeLote = valor; mostrarItens(); });
            cab.addView(bt);
        }
        Button todos = botao(getString(R.string.selecionar_todos), false);
        todos.setOnClickListener(v -> {
            java.util.Arrays.fill(itensSelecionados, true); mostrarItens();
        });
        cab.addView(todos);
        Button nenhum = botao(getString(R.string.selecionar_nenhum), false);
        nenhum.setOnClickListener(v -> {
            java.util.Arrays.fill(itensSelecionados, false); mostrarItens();
        });
        cab.addView(nenhum);
        botaoBaixarTodos = botao(getString(R.string.baixar_todos,
            selecionadosCount()), true);
        botaoBaixarTodos.setEnabled(selecionadosCount() > 0);
        botaoBaixarTodos.setAlpha(selecionadosCount() > 0 ? 1f : 0.45f);
        botaoBaixarTodos.setOnClickListener(v -> confirmarLote(null));
        cab.addView(botaoBaixarTodos);
        listaOpcoes.addView(cab);

        for (int i = 0; i < itensAtuais.size(); i++) {
            final int indice = i;
            final Item item = itensAtuais.get(i);
            LinearLayout c = cartao();
            LinearLayout linha = new LinearLayout(this);
            linha.setOrientation(LinearLayout.HORIZONTAL);
            CheckBox caixa = new CheckBox(this);
            caixa.setChecked(itensSelecionados[i]);
            caixa.setOnCheckedChangeListener((v, marcado) -> {
                itensSelecionados[indice] = marcado;
                if (botaoBaixarTodos != null) {
                    botaoBaixarTodos.setText(getString(
                        R.string.baixar_todos, selecionadosCount()));
                    botaoBaixarTodos.setEnabled(selecionadosCount() > 0);
                    botaoBaixarTodos.setAlpha(
                        selecionadosCount() > 0 ? 1f : 0.45f);
                }
            });
            linha.addView(caixa);
            ImageView img = new ImageView(this);
            img.setScaleType(ImageView.ScaleType.CENTER_CROP);
            img.setBackground(vidro(cartao2, 12));
            LinearLayout.LayoutParams lpImg =
                new LinearLayout.LayoutParams(dp(120), dp(68));
            lpImg.setMargins(dp(6), 0, dp(10), 0);
            img.setLayoutParams(lpImg);
            linha.addView(img);
            TextView titulo = texto((i + 1) + ". " + item.titulo, 15,
                textoPrincipal, true);
            titulo.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            linha.addView(titulo);
            c.addView(linha);
            Button um = botao(getString(R.string.baixar_este), false);
            um.setOnClickListener(v -> confirmarLote(item));
            c.addView(um);
            listaOpcoes.addView(c);
            carregarMiniatura(img, item.miniatura);
        }
    }

    private void carregarMiniatura(ImageView img, String endereco) {
        if (endereco == null) return;
        new Thread(() -> {
            try {
                HttpURLConnection c = abrir(endereco, UA_CELULAR, null);
                c.setConnectTimeout(8000); c.setReadTimeout(8000);
                if (c.getResponseCode() >= 400) { c.disconnect(); return; }
                Bitmap bmp;
                try (InputStream in = c.getInputStream()) {
                    bmp = BitmapFactory.decodeStream(in);
                } finally { c.disconnect(); }
                if (bmp != null) ui(() -> img.setImageBitmap(bmp));
            } catch (Exception ignored) {}
        }).start();
    }

    /** Confirmação antes de baixar todos (ou um só da lista). */
    private void confirmarLote(Item unico) {
        if (ocupado || DownloadService.ativo) {
            dizer(getString(R.string.espera_download)); return;
        }
        java.util.List<Item> escolhidos = new ArrayList<>();
        if (unico != null) escolhidos.add(unico);
        else for (int i = 0; i < itensAtuais.size(); i++)
            if (itensSelecionados[i]) escolhidos.add(itensAtuais.get(i));
        if (escolhidos.isEmpty()) return;
        loteUrlsPendente = new String[escolhidos.size()];
        loteTitulosPendente = new String[escolhidos.size()];
        for (int i = 0; i < escolhidos.size(); i++) {
            loteUrlsPendente[i] = escolhidos.get(i).url;
            loteTitulosPendente[i] = escolhidos.get(i).titulo;
        }
        new AlertDialog.Builder(this)
            .setTitle(getString(R.string.confirmar_lote_titulo,
                escolhidos.size()))
            .setMessage(getString(R.string.confirmar_lote_mensagem,
                escolhidos.size(), nomeQualidadeLote()))
            .setNegativeButton(getString(R.string.cancelar),
                (d, q) -> { loteUrlsPendente = null; loteTitulosPendente = null; })
            .setPositiveButton(getString(R.string.baixar_e_salvar), (d, q) -> {
                if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(
                        Manifest.permission.POST_NOTIFICATIONS)
                        != PackageManager.PERMISSION_GRANTED) {
                    requestPermissions(new String[]{
                        Manifest.permission.POST_NOTIFICATIONS}, 9);
                } else {
                    iniciarDownloadLote();
                }
            })
            .show();
    }

    private void iniciarDownloadLote() {
        if (loteUrlsPendente == null) return;
        Intent i = new Intent(this, DownloadService.class);
        i.setAction(DownloadService.ACAO_INICIAR);
        i.putExtra("urls", loteUrlsPendente);
        i.putExtra("titulos", loteTitulosPendente);
        i.putExtra("pagina", paginaAtual);
        i.putExtra("qualidadeLote", qualidadeLote);
        loteUrlsPendente = null;
        loteTitulosPendente = null;
        comecarServico(i);
    }

    private void comecarServico(Intent i) {
        ocupado = true;
        baixandoNaTela = true;
        DownloadService.uriPronto = null;
        DownloadService.urisProntos = null;
        DownloadService.nomesProntos = null;
        videosProntos = null;
        nomesProntos = null;
        prontosSelecionados = null;
        DownloadService.textoEstado = getString(R.string.baixando);
        barra.setVisibility(View.VISIBLE);
        barra.setIndeterminate(true);
        barra.setProgress(0);
        botaoCancelar.setVisibility(View.VISIBLE);
        cartaoPronto.setVisibility(View.GONE);
        status.setText(getString(R.string.baixando));
        startForegroundService(i);
    }

    private void mostrarOpcoes(List<Opcao> opcoes, String pagina) {
        listaOpcoes.removeAllViews();
        for (Opcao o : opcoes) {
            String tam = o.tamanho > 0 ? " · " + formatarBytes(o.tamanho)
                : getString(R.string.tamanho_desconhecido);
            Button bt = botao(getString(R.string.baixar_opcao, rotulo(o), tam), false);
            bt.setOnClickListener(v -> baixar(o, pagina));
            listaOpcoes.addView(bt);
        }
    }

    private String formatarBytes(long b) { return DownloadService.formatarBytes(b); }

    private String nomeDoEndereco(String endereco) {
        try {
            String caminho = new URL(endereco).getPath();
            String ultimo = caminho.substring(caminho.lastIndexOf('/') + 1);
            ultimo = URLDecoder.decode(ultimo, "UTF-8").replaceAll("(?i)(\\.(mp4|webm|mov|m3u8|mkv|ts))+$", "");
            return ultimo.isEmpty() ? "video" : ultimo;
        } catch (Exception e) { return "video"; }
    }

    /** Pede confirmação/autorização antes de baixar e salvar. */
    private void baixar(Opcao opcao, String pagina) {
        if (ocupado || DownloadService.ativo) {
            dizer(getString(R.string.espera_download)); return;
        }
        String tam = opcao.tamanho > 0 ? " · " + formatarBytes(opcao.tamanho)
            : getString(R.string.tamanho_desconhecido);
        new AlertDialog.Builder(this)
            .setTitle(getString(R.string.confirmar_titulo))
            .setMessage(getString(R.string.confirmar_mensagem,
                tituloPagina, rotulo(opcao), tam))
            .setNegativeButton(getString(R.string.cancelar), null)
            .setPositiveButton(getString(R.string.baixar_e_salvar), (d, q) -> {
                opcaoPendente = opcao;
                paginaPendente = pagina;
                if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(
                        Manifest.permission.POST_NOTIFICATIONS)
                        != PackageManager.PERMISSION_GRANTED) {
                    // Autorização do aparelho para a barra nas notificações.
                    requestPermissions(new String[]{
                        Manifest.permission.POST_NOTIFICATIONS}, 9);
                } else {
                    iniciarDownload();
                }
            })
            .show();
    }

    @Override public void onRequestPermissionsResult(int codigo,
            String[] permissoes, int[] resultados) {
        super.onRequestPermissionsResult(codigo, permissoes, resultados);
        if (codigo != 9 || (opcaoPendente == null && loteUrlsPendente == null)) return;
        boolean concedida = resultados.length > 0
            && resultados[0] == PackageManager.PERMISSION_GRANTED;
        if (concedida) {
            if (loteUrlsPendente != null) iniciarDownloadLote();
            else iniciarDownload();
        } else {
            new AlertDialog.Builder(this)
                .setTitle(getString(R.string.confirmar_titulo))
                .setMessage(getString(R.string.autorizacao_notificacoes))
                .setNegativeButton(getString(R.string.cancelar),
                    (d, q) -> { opcaoPendente = null; paginaPendente = null;
                                 loteUrlsPendente = null; loteTitulosPendente = null; })
                .setPositiveButton(getString(R.string.continuar),
                    (d, q) -> { if (loteUrlsPendente != null) iniciarDownloadLote();
                                 else iniciarDownload(); })
                .show();
        }
    }

    private void iniciarDownload() {
        if (opcaoPendente == null) return;
        Intent i = new Intent(this, DownloadService.class);
        i.setAction(DownloadService.ACAO_INICIAR);
        i.putExtra("urls", new String[]{opcaoPendente.url});
        i.putExtra("titulos", new String[]{tituloPagina});
        i.putExtra("pagina", paginaPendente);
        int cap = -1;
        if (opcaoPendente.qualidade != null
                && opcaoPendente.qualidade.matches("\\d+p"))
            cap = Integer.parseInt(
                opcaoPendente.qualidade.replace("p", ""));
        i.putExtra("qualidadeLote", cap);
        opcaoPendente = null;
        paginaPendente = null;
        comecarServico(i);
    }

    private void mostrarPronto() {
        cartaoPronto.removeAllViews();
        cartaoPronto.setVisibility(View.VISIBLE);
        int total = videosProntos == null ? 1 : videosProntos.size();
        cartaoPronto.addView(texto(total > 1
            ? getString(R.string.videos_guardados, total)
            : getString(R.string.video_guardado), 18, destaque, true));
        if (total > 1) {
            cartaoPronto.addView(texto(
                getString(R.string.marcar_para_enviar), 14,
                textoSecundario, false));
            Button todos = botao(getString(R.string.selecionar_todos),
                false);
            todos.setOnClickListener(v -> {
                java.util.Arrays.fill(prontosSelecionados, true);
                mostrarPronto();
            });
            cartaoPronto.addView(todos);
            Button nenhum = botao(getString(R.string.selecionar_nenhum),
                false);
            nenhum.setOnClickListener(v -> {
                java.util.Arrays.fill(prontosSelecionados, false);
                mostrarPronto();
            });
            cartaoPronto.addView(nenhum);
            for (int i = 0; i < videosProntos.size(); i++) {
                final int indice = i;
                CheckBox caixa = new CheckBox(this);
                caixa.setText((i + 1) + ". " + nomesProntos.get(i));
                caixa.setTextSize(15);
                caixa.setTextColor(textoPrincipal);
                caixa.setChecked(prontosSelecionados[i]);
                caixa.setOnCheckedChangeListener((v, marcado) -> {
                    prontosSelecionados[indice] = marcado;
                    atualizarBotaoMuse();
                    atualizarBotaoPartilhar();
                });
                cartaoPronto.addView(caixa);
            }
        } else {
            cartaoPronto.addView(texto(ultimoNome, 15,
                textoPrincipal, false));
        }
        Button assistir = botao(getString(R.string.assistir_agora), true);
        assistir.setOnClickListener(v -> abrirVideo());
        cartaoPronto.addView(assistir);
        botaoMuse = botao(getString(R.string.enviar_muse), false);
        botaoMuse.setOnClickListener(v -> enviarParaMuse());
        cartaoPronto.addView(botaoMuse);
        textoMuse = texto("", 14, textoSecundario, false);
        textoMuse.setVisibility(View.GONE);
        cartaoPronto.addView(textoMuse);
        botaoBaixarMuse = botao(getString(R.string.baixar_muse), true);
        botaoBaixarMuse.setVisibility(View.GONE);
        botaoBaixarMuse.setOnClickListener(v -> abrirLojaMuse());
        cartaoPronto.addView(botaoBaixarMuse);
        botaoPartilhar = botao(getString(R.string.compartilhar_arquivo),
            false);
        botaoPartilhar.setOnClickListener(v ->
            compartilhar(getString(R.string.compartilhar_video)));
        cartaoPronto.addView(botaoPartilhar);
        atualizarBotaoMuse();
        atualizarBotaoPartilhar();
    }

    private void atualizarBotaoPartilhar() {
        if (botaoPartilhar == null) return;
        int marcados = videosMarcados().size();
        botaoPartilhar.setText(marcados > 1
            ? getString(R.string.compartilhar_muitos, marcados)
            : getString(R.string.compartilhar_arquivo));
        botaoPartilhar.setEnabled(marcados > 0);
        botaoPartilhar.setAlpha(marcados > 0 ? 1f : 0.45f);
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

    /**
     * Intenção de envio com TODOS os vídeos marcados de uma vez:
     * um só vai como ACTION_SEND; vários vão como
     * ACTION_SEND_MULTIPLE com a lista inteira em EXTRA_STREAM e
     * também no ClipData (é o ClipData com a bandeira de permissão
     * que libera a leitura de cada arquivo para quem recebe).
     */
    private Intent intentEnviar(List<Uri> videos, boolean paraMuse) {
        Intent i = new Intent(videos.size() > 1
            ? Intent.ACTION_SEND_MULTIPLE : Intent.ACTION_SEND);
        i.setType("video/*");
        if (paraMuse) i.setPackage(LojaMuse.PACOTE_ANDROID);
        if (videos.size() == 1) {
            i.putExtra(Intent.EXTRA_STREAM, videos.get(0));
            i.putExtra(Intent.EXTRA_TEXT, ultimoNome);
        } else {
            i.putParcelableArrayListExtra(Intent.EXTRA_STREAM,
                new ArrayList<Uri>(videos));
            i.putExtra(Intent.EXTRA_TEXT,
                getString(R.string.enviar_muse_texto, videos.size()));
        }
        if (!videos.isEmpty()) {
            ClipData clip = ClipData.newUri(getContentResolver(),
                getString(R.string.compartilhar_video), videos.get(0));
            for (int k = 1; k < videos.size(); k++)
                clip.addItem(new ClipData.Item(videos.get(k)));
            i.setClipData(clip);
        }
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
            | Intent.FLAG_ACTIVITY_CLEAR_TOP
            | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        return i;
    }

    private Intent intentEnviarMuse() {
        return intentEnviar(videosMarcados(), true);
    }

    private void atualizarBotaoMuse() {
        if (botaoMuse == null) return;
        int marcados = videosMarcados().size();
        if (!museInstalado()) {
            // Sem o Muse: enviar fica desativado e aparece o convite
            // para baixar na loja do sistema deste aparelho.
            botaoMuse.setText(getString(
                R.string.enviar_muse_nao_instalado));
            botaoMuse.setEnabled(false);
            botaoMuse.setAlpha(0.45f);
            LojaMuse.Sistema sistema = sistemaDoAparelho();
            textoMuse.setText(getString(R.string.sem_muse));
            textoMuse.setVisibility(View.VISIBLE);
            botaoBaixarMuse.setText(getString(
                R.string.baixar_muse_loja,
                LojaMuse.nomeDaLoja(sistema)));
            botaoBaixarMuse.setVisibility(View.VISIBLE);
            return;
        }
        botaoBaixarMuse.setVisibility(View.GONE);
        if (marcados == 0) {
            botaoMuse.setText(getString(R.string.enviar_muse_nenhum));
            botaoMuse.setEnabled(false);
            botaoMuse.setAlpha(0.45f);
            textoMuse.setVisibility(View.GONE);
            return;
        }
        boolean aceita = getPackageManager().resolveActivity(
            intentEnviarMuse(), PackageManager.MATCH_DEFAULT_ONLY)
            != null;
        textoMuse.setVisibility(View.GONE);
        if (aceita) {
            int lote = Math.min(marcados, LIMITE_ENVIO_MUSE);
            botaoMuse.setText(lote > 1
                ? getString(R.string.enviar_muse_muitos, lote)
                : getString(R.string.enviar_muse));
            botaoMuse.setEnabled(true);
            botaoMuse.setAlpha(1f);
        } else {
            botaoMuse.setText(getString(
                R.string.enviar_muse_indisponivel));
            botaoMuse.setEnabled(false);
            botaoMuse.setAlpha(0.45f);
            textoMuse.setText(getString(R.string.muse_nao_aceitou));
            textoMuse.setVisibility(View.VISIBLE);
        }
    }

    private void enviarParaMuse() {
        List<Uri> marcados = videosMarcados();
        if (marcados.isEmpty()) return;
        // O Muse recebe até 10 por vez: vai o primeiro lote e o
        // restante fica no histórico para o próximo envio.
        if (marcados.size() > LIMITE_ENVIO_MUSE)
            marcados = new ArrayList<>(
                marcados.subList(0, LIMITE_ENVIO_MUSE));
        if (!museInstalado()) { atualizarBotaoMuse(); return; }
        try {
            // Libera a leitura de cada vídeo marcado para o Muse.
            for (Uri uri : marcados)
                grantUriPermission(LojaMuse.PACOTE_ANDROID, uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(intentEnviar(marcados, true));
            removerDoHistorico(marcados);
            int restam = carregarHistorico().size();
            if (restam > 0)
                Toast.makeText(this,
                    getString(R.string.historico_enviados_restam,
                        marcados.size(), restam),
                    Toast.LENGTH_LONG).show();
        } catch (ActivityNotFoundException e) {
            atualizarBotaoMuse();
            Toast.makeText(this, getString(R.string.nao_abrir_muse),
                Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            // Limite honesto: o Android e o aplicativo que recebe
            // podem recusar muitos vídeos ou arquivos muito grandes
            // de uma vez. Nada é enviado pela metade em silêncio:
            // avisa e a pessoa desmarca alguns e tenta de novo.
            Toast.makeText(this, getString(R.string.limite_envio_muse,
                marcados.size()), Toast.LENGTH_LONG).show();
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
                Toast.makeText(this, getString(R.string.nao_abrir_loja, LojaMuse.nomeDaLoja(sistema)), Toast.LENGTH_LONG).show();
            }
        }
    }

    private void abrirVideo() {
        List<Uri> marcados = videosMarcados();
        Uri alvo = marcados.isEmpty() ? ultimoUri : marcados.get(0);
        if (alvo == null) return;
        Intent i = new Intent(Intent.ACTION_VIEW);
        i.setDataAndType(alvo, "video/*");
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try { startActivity(i); }
        catch (Exception e) { Toast.makeText(this, getString(R.string.nenhum_tocador), Toast.LENGTH_LONG).show(); }
    }
    private void compartilhar(String titulo) {
        List<Uri> marcados = videosMarcados();
        if (marcados.isEmpty()) return;
        try {
            startActivity(Intent.createChooser(
                intentEnviar(marcados, false), titulo));
        } catch (Exception e) {
            Toast.makeText(this, getString(R.string.nao_compartilhar),
                Toast.LENGTH_LONG).show();
        }
    }

    private void mostrarNovidadesSeAtualizou(SharedPreferences p) {
        int vista = p.getInt("versao_vista", 0);
        if (vista < VERSAO_CODIGO) {
            p.edit().putInt("versao_vista", VERSAO_CODIGO).apply();
            if (p.getInt("aviso_aceito_versao", 0) < VERSAO_CODIGO) {
                mostrarAviso(true);
            } else if (vista > 0) mostrarNovidades();
        }
    }

    /**
     * Aviso profissional de responsabilidade: na instalação/atualização
     * a pessoa aceita para continuar; nas Configurações pode reler.
     */
    private void mostrarAviso(boolean exigirAceite) {
        AlertDialog.Builder b = new AlertDialog.Builder(this)
            .setTitle(getString(R.string.aviso_titulo))
            .setMessage(getString(R.string.aviso_texto))
            .setCancelable(!exigirAceite);
        if (exigirAceite) {
            b.setPositiveButton(getString(R.string.aceitar_continuar),
                (d, q) -> {
                    Preferencias.prefs(this).edit()
                        .putInt("aviso_aceito_versao", VERSAO_CODIGO).apply();
                    mostrarNovidades();
                });
        } else {
            b.setPositiveButton(getString(R.string.fechar_aviso), null);
        }
        b.show();
    }

    private void mostrarNovidades() {
        new AlertDialog.Builder(this)
            .setTitle(getString(R.string.novidades_titulo, VERSAO_NOME))
            .setMessage(getString(R.string.novidades_texto))
            .setPositiveButton(getString(R.string.entendi), null)
            .show();
    }

    private void procurarAtualizacoes() {
        dizer(getString(R.string.procurando_atualizacoes));
        new Thread(() -> {
            String resultado;
            String versaoNova = null;
            String apkNova = null;
            try {
                HttpURLConnection c = abrir(
                    "https://api.github.com/repos/" + GITHUB_REPO + "/releases/latest",
                    UA_CELULAR, null);
                c.setRequestProperty("Accept", "application/vnd.github+json");
                int codigo = c.getResponseCode();
                if (codigo == 404) {
                    resultado = getString(R.string.sem_servidor_atualizacoes, VERSAO_NOME);
                } else if (codigo >= 400) {
                    resultado = getString(R.string.nao_verificar_codigo, codigo, VERSAO_NOME);
                } else {
                    String json = lerTexto(c.getInputStream(), 500_000);
                    Matcher m = Pattern.compile("\"tag_name\"\\s*:\\s*\"v?([0-9]+(?:\\.[0-9]+)*)\"").matcher(json);
                    String maisNova = m.find() ? m.group(1) : null;
                    if (maisNova != null && compararVersoes(maisNova, VERSAO_NOME) > 0) {
                        // Acha o APK anexado na release para baixar e
                        // instalar dentro do próprio aplicativo, sem
                        // abrir navegador nem página do GitHub.
                        Matcher ma = Pattern.compile(
                            "\"name\"\\s*:\\s*\"([^\"]+\\.apk)\"[\\s\\S]*?"
                            + "\"browser_download_url\"\\s*:\\s*\"([^\"]+)\"")
                            .matcher(json);
                        if (ma.find()) {
                            versaoNova = maisNova;
                            apkNova = ma.group(2);
                            resultado = getString(R.string.versao_nova, maisNova, VERSAO_NOME);
                        } else {
                            resultado = getString(R.string.versao_nova_sem_apk, maisNova, VERSAO_NOME);
                        }
                    } else {
                        resultado = getString(R.string.versao_recente, VERSAO_NOME);
                    }
                }
                c.disconnect();
            } catch (Exception e) {
                resultado = getString(R.string.nao_verificar, mensagem(e), VERSAO_NOME);
            }
            final String msg = resultado;
            final String versao = versaoNova;
            final String apk = apkNova;
            ui(() -> {
                status.setText(msg);
                AlertDialog.Builder d = new AlertDialog.Builder(this)
                    .setTitle(getString(R.string.atualizacoes))
                    .setMessage(msg)
                    .setNegativeButton(versao != null
                        ? getString(R.string.agora_nao) : getString(R.string.fechar), null);
                if (versao != null && apk != null) {
                    d.setPositiveButton(getString(R.string.baixar_e_instalar), (dialogo, qual) -> {
                        atualizacaoVersao = versao;
                        atualizacaoUrl = apk;
                        confirmarInstalacaoAtualizacao();
                    });
                }
                d.show();
            });
        }).start();
    }

    /** Confirmação dele no app; depois tudo acontece sozinho aqui dentro. */
    private void confirmarInstalacaoAtualizacao() {
        if (atualizacaoUrl == null) return;
        if (!getPackageManager().canRequestPackageInstalls()) {
            new AlertDialog.Builder(this)
                .setTitle(getString(R.string.atualizacoes))
                .setMessage(getString(R.string.autorizacao_instalar))
                .setNegativeButton(getString(R.string.agora_nao), null)
                .setPositiveButton(getString(R.string.abrir_autorizacao), (d, q) -> {
                    aguardandoAutorizacaoInstalar = true;
                    try {
                        Intent i = new Intent(
                            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                            Uri.parse("package:" + getPackageName()));
                        startActivity(i);
                    } catch (Exception e) {
                        aguardandoAutorizacaoInstalar = false;
                        status.setText(getString(R.string.autorizacao_instalar_negada));
                    }
                })
                .show();
            return;
        }
        baixarEInstalarAtualizacao();
    }

    private void baixarEInstalarAtualizacao() {
        if (atualizacaoUrl == null || ocupado) return;
        final String versao = atualizacaoVersao;
        final String endereco = atualizacaoUrl;
        ocupado = true;
        ui(() -> {
            barra.setVisibility(View.VISIBLE);
            barra.setIndeterminate(true);
            status.setText(getString(R.string.baixando_atualizacao, versao));
        });
        new Thread(() -> {
            try {
                File pasta = new File(getCacheDir(), "atualizacoes");
                if (!pasta.exists()) pasta.mkdirs();
                File destino = new File(pasta,
                    "BaixadorDeVideos-" + versao + ".apk");
                HttpURLConnection c = abrir(endereco, UA_CELULAR, null);
                int codigo = c.getResponseCode();
                if (codigo >= 400) throw new Exception(
                    getString(R.string.site_respondeu, codigo));
                long total = c.getContentLengthLong();
                long baixado = 0;
                try (InputStream in = c.getInputStream();
                     FileOutputStream out = new FileOutputStream(destino)) {
                    byte[] buf = new byte[16384];
                    int n;
                    while ((n = in.read(buf)) > 0) {
                        out.write(buf, 0, n);
                        baixado += n;
                        if (total > 0) {
                            final int pct = (int) (baixado * 100 / total);
                            final long b = baixado;
                            ui(() -> {
                                barra.setIndeterminate(false);
                                barra.setProgress(pct);
                                status.setText(getString(
                                    R.string.baixando_atualizacao_progresso,
                                    versao, pct, formatarBytes(b),
                                    formatarBytes(total)));
                            });
                        }
                    }
                } finally { c.disconnect(); }
                if (baixado <= 0) throw new Exception(
                    getString(R.string.arquivo_vazio));
                // Conferência: tem de ser este aplicativo, versão mais nova.
                android.content.pm.PackageInfo info = getPackageManager()
                    .getPackageArchiveInfo(destino.getAbsolutePath(), 0);
                if (info == null || !getPackageName().equals(info.packageName)
                        || info.versionCode <= VERSAO_CODIGO) {
                    destino.delete();
                    throw new Exception(getString(R.string.atualizacao_invalida));
                }
                ui(() -> {
                    ocupado = false;
                    barra.setVisibility(View.GONE);
                    status.setText(getString(R.string.instalando_atualizacao, versao));
                    instalarApk(destino);
                });
            } catch (Exception e) {
                ui(() -> {
                    ocupado = false;
                    barra.setVisibility(View.GONE);
                    status.setText(getString(R.string.nao_baixar_atualizacao, mensagem(e)));
                });
            }
        }).start();
    }

    private void instalarApk(File apk) {
        Uri uri = new Uri.Builder()
            .scheme("content")
            .authority(ProvedorArquivo.AUTORIDADE)
            .appendPath(apk.getName())
            .build();
        Intent i = new Intent(Intent.ACTION_VIEW);
        i.setDataAndType(uri, "application/vnd.android.package-archive");
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            for (android.content.pm.ResolveInfo r : getPackageManager()
                    .queryIntentActivities(i, PackageManager.MATCH_DEFAULT_ONLY)) {
                grantUriPermission(r.activityInfo.packageName, uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION);
            }
            startActivity(i);
        } catch (Exception e) {
            status.setText(getString(R.string.nao_baixar_atualizacao, mensagem(e)));
        }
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
        sb.append(getString(R.string.info_aparelho, VERSAO_NOME, VERSAO_CODIGO));
        sb.append(getString(R.string.info_modelo,
            Build.MANUFACTURER, Build.MODEL, Build.DEVICE));
        sb.append(getString(R.string.info_sistema,
            Build.VERSION.RELEASE, Build.VERSION.SDK_INT));
        sb.append(getString(R.string.info_idioma,
            Locale.getDefault().toLanguageTag()));
        android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
        sb.append(getString(R.string.info_tela,
            dm.widthPixels, dm.heightPixels, dm.densityDpi));
        try {
            ActivityManager am = (ActivityManager) getSystemService(ACTIVITY_SERVICE);
            ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
            am.getMemoryInfo(mi);
            sb.append(getString(R.string.info_ram, formatarBytes(mi.totalMem)));
        } catch (Exception ignored) {}
        try {
            StatFs fs = new StatFs(Environment.getDataDirectory().getPath());
            sb.append(getString(R.string.info_espaco,
                formatarBytes(fs.getAvailableBytes()),
                formatarBytes(fs.getTotalBytes())));
        } catch (Exception ignored) {}
        return sb.toString();
    }

    private void mostrarFeedback() {
        final String info = informacoesDoAparelho();
        LinearLayout caixa = new LinearLayout(this);
        caixa.setOrientation(LinearLayout.VERTICAL);
        caixa.setPadding(dp(20), dp(8), dp(20), 0);
        TextView explicacao = texto(
            getString(R.string.feedback_explicacao, info),
            14, textoPrincipal, false);
        caixa.addView(explicacao);
        final EditText campo = new EditText(this);
        campo.setHint(getString(R.string.feedback_hint));
        campo.setMinLines(3);
        campo.setGravity(Gravity.TOP);
        caixa.addView(campo);
        new AlertDialog.Builder(this)
            .setTitle(getString(R.string.enviar_feedback))
            .setView(caixa)
            .setNegativeButton(getString(R.string.cancelar), null)
            .setNeutralButton(getString(R.string.copiar_feedback), (d, q) -> {
                String corpo = corpoFeedback(campo.getText().toString(), info);
                ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                cm.setPrimaryClip(ClipData.newPlainText("feedback", corpo));
                Toast.makeText(this, getString(R.string.feedback_copiado), Toast.LENGTH_LONG).show();
            })
            .setPositiveButton(getString(R.string.enviar_github), (d, q) -> {
                try {
                    String titulo = URLEncoder.encode(
                        getString(R.string.feedback_titulo, VERSAO_NOME), "UTF-8");
                    String corpo = URLEncoder.encode(
                        corpoFeedback(campo.getText().toString(), info), "UTF-8");
                    abrirEndereco("https://github.com/" + GITHUB_REPO
                        + "/issues/new?title=" + titulo + "&body=" + corpo);
                } catch (Exception e) {
                    Toast.makeText(this, getString(R.string.nao_preparar_feedback), Toast.LENGTH_LONG).show();
                }
            })
            .show();
    }

    private String corpoFeedback(String mensagemUsuario, String info) {
        String m = mensagemUsuario == null ? "" : mensagemUsuario.trim();
        return (m.isEmpty() ? getString(R.string.sem_mensagem) : m)
            + getString(R.string.feedback_rodape, info);
    }

    private String mensagem(Exception e) {
        String m = e.getMessage();
        return m == null || m.isEmpty() ? e.getClass().getSimpleName() : m;
    }
}
