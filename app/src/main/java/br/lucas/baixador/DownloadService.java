package br.lucas.baixador;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.IBinder;
import android.os.PowerManager;
import android.provider.MediaStore;

import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMuxer;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.util.LinkedHashMap;
import java.util.Map;

import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Download em segundo plano (1.3.0): serviço em primeiro plano com
 * notificação de barra de progresso, percentagem e botão de cancelar.
 * Salva em Downloads/Baixador de Vídeos (pasta própria do programa).
 * Continua mesmo se a pessoa sair do aplicativo ou a tela apagar.
 */
public class DownloadService extends Service {
    static final String ACAO_INICIAR = "br.lucas.baixador.INICIAR";
    static final String ACAO_CANCELAR = "br.lucas.baixador.CANCELAR";
    static final String ACAO_ESTADO = "br.lucas.baixador.ESTADO";
    static final String PASTA = "Baixador de Vídeos";
    private static final int ID_NOTIFICACAO = 42;
    private static final String UA_CELULAR = "Mozilla/5.0 (Linux; Android 15; Redmi Note 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Mobile Safari/537.36";

    // Estado atual, para a tela se sincronizar ao voltar/recriar.
    static volatile boolean ativo;
    static volatile int percentagem;
    static volatile String textoEstado = "";
    static volatile String uriPronto;
    static volatile String nomePronto;
    // Todos os vídeos baixados da fila (1.4.2), na ordem, para enviar
    // todos de uma vez ao Muse. uriPronto continua sendo o último.
    static volatile String[] urisProntos;
    static volatile String[] nomesProntos;
    // Número da fila atual: baixar a mesma página de novo conta
    // como fila nova e os vídeos voltam todos marcados.
    static volatile long loteId;
    static volatile long tamanhoPronto;

    private volatile boolean cancelado;
    private PowerManager.WakeLock trava;
    // Fila (1.4.0): posição atual para a notificação mostrar 3 de 10.
    private volatile int filaAtual;
    private volatile int filaTotal;
    private volatile String filaNome = "";

    @Override protected void attachBaseContext(Context base) {
        super.attachBaseContext(Preferencias.aplicarIdioma(base));
    }

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACAO_CANCELAR.equals(intent.getAction())) {
            cancelado = true;
            return START_NOT_STICKY;
        }
        if (ativo) return START_NOT_STICKY;
        final String pagina = intent == null ? null : intent.getStringExtra("pagina");
        // Fila da página (1.4.0) ou download único (como antes).
        String[] urls = intent == null ? null : intent.getStringArrayExtra("urls");
        String[] titulos = intent == null ? null : intent.getStringArrayExtra("titulos");
        final int qualidadeLote = intent == null ? -1
            : intent.getIntExtra("qualidadeLote", -1);
        if (urls == null || urls.length == 0) {
            String endereco = intent == null ? null : intent.getStringExtra("url");
            if (endereco == null) { stopSelf(); return START_NOT_STICKY; }
            urls = new String[]{endereco};
            String titulo = intent.getStringExtra("titulo");
            titulos = new String[]{titulo == null ? "video" : titulo};
        }
        final String[] filaUrls = urls;
        final String[] filaTitulos = titulos;
        ativo = true;
        cancelado = false;
        percentagem = 0;
        uriPronto = null;
        nomePronto = null;
        urisProntos = null;
        nomesProntos = null;
        loteId = System.currentTimeMillis();
        criarCanal();
        textoEstado = getString(R.string.baixando);
        startForeground(ID_NOTIFICACAO,
            notificacao(getString(R.string.baixando_video), textoEstado, 0, true),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        trava = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "baixador:download");
        trava.acquire(4 * 60 * 60 * 1000L);
        new Thread(() -> baixarFila(filaUrls, filaTitulos, pagina, qualidadeLote)).start();
        return START_NOT_STICKY;
    }

    /**
     * Fila em segundo plano (1.4.0): baixa um por um, na ordem da
     * página. Se um falhar (login/DRM/site bloqueou), continua nos
     * outros e no fim diz quantos baixaram e quantos falharam.
     * Cancelar para a fila e apaga só o arquivo pela metade; os já
     * baixados ficam guardados.
     */
    private void baixarFila(String[] urls, String[] titulos, String pagina,
                            int qualidadeLote) {
        int baixados = 0;
        int falharam = 0;
        Uri ultimo = null;
        String ultimoNome = null;
        filaTotal = urls.length;
        try {
            for (int i = 0; i < urls.length; i++) {
                if (cancelado) break;
                filaAtual = i + 1;
                filaNome = titulos != null && i < titulos.length
                    && titulos[i] != null ? titulos[i] : "video";
                percentagem = 0;
                progresso(0, getString(R.string.fila_preparando,
                    filaAtual, filaTotal, filaNome));
                Uri destino = null;
                try {
                    Extrator.Resolvido r =
                        Extrator.resolver(urls[i], pagina, qualidadeLote);
                    if (cancelado) break;
                    // Baixa e valida na cache primeiro: só arquivo
                    // de verdade entra em Downloads (1.4.1).
                    ArquivoPronto pronto =
                        baixarValidado(r, pagina, qualidadeLote);
                    try {
                        if (cancelado) throw new Exception(
                            getString(R.string.cancelado_por_ti));
                        String base = filaNome + (r.qualidade != null
                            && r.qualidade.matches("\\d+p")
                            ? " (" + r.qualidade + ")" : "");
                        String nome = nomeSeguro(base, pronto.ext);
                        destino = criarDestino(nome, pronto.mime);
                        copiarParaDestino(pronto.arquivo, destino);
                        concluirDestino(destino);
                        nomePronto = nome;
                        tamanhoPronto = pronto.tamanho;
                    } finally { pronto.arquivo.delete(); }
                    String nome = nomePronto;
                    long total = tamanhoPronto;
                    baixados++;
                    ultimo = destino;
                    ultimoNome = nome;
                    // Guarda cada vídeo baixado, não só o último,
                    // para o botão do Muse mandar todos marcados.
                    urisProntos = acrescentar(urisProntos,
                        destino.toString());
                    nomesProntos = acrescentar(nomesProntos, nome);
                    tamanhoPronto = total;
                } catch (Exception e) {
                    if (destino != null) {
                        try { getContentResolver().delete(destino, null, null); }
                        catch (Exception ignored) {}
                    }
                    if (cancelado) break;
                    falharam++;
                }
            }
            percentagem = 100;
            if (cancelado) {
                textoEstado = filaTotal > 1
                    ? getString(R.string.fila_cancelada, baixados, filaTotal)
                    : getString(R.string.download_cancelado);
                if (ultimo != null) {
                    uriPronto = ultimo.toString();
                    nomePronto = ultimoNome;
                }
                notificarFinal(getString(R.string.download_nao_terminou),
                    textoEstado, ultimo);
                avisar("cancelado");
            } else if (baixados > 0) {
                uriPronto = ultimo.toString();
                nomePronto = ultimoNome;
                textoEstado = filaTotal > 1
                    ? getString(R.string.fila_pronta, baixados, filaTotal,
                        falharam)
                    : getString(R.string.pronto_baixou, ultimoNome,
                        formatarBytes(tamanhoPronto));
                notificarFinal(getString(R.string.download_pronto),
                    textoEstado, ultimo);
                avisar("pronto");
            } else {
                textoEstado = filaTotal > 1
                    ? getString(R.string.fila_nenhum, filaTotal)
                    : getString(R.string.nao_consegui_baixar,
                        getString(R.string.sem_arquivo_item));
                notificarFinal(getString(R.string.download_nao_terminou),
                    textoEstado, null);
                avisar("erro");
            }
        } finally {
            ativo = false;
            filaAtual = 0;
            filaTotal = 0;
            filaNome = "";
            if (trava != null && trava.isHeld()) trava.release();
            stopForeground(STOP_FOREGROUND_DETACH);
            stopSelf();
        }
    }

    private static String[] acrescentar(String[] atual, String valor) {
        if (atual == null) return new String[]{valor};
        String[] novo = java.util.Arrays.copyOf(atual, atual.length + 1);
        novo[atual.length] = valor;
        return novo;
    }

    private Uri criarDestino(String nome, String mime) throws Exception {
        ContentValues v = new ContentValues();
        v.put(MediaStore.Downloads.DISPLAY_NAME, nome);
        v.put(MediaStore.Downloads.MIME_TYPE, mime);
        // Pasta própria do programa dentro de Downloads.
        v.put(MediaStore.Downloads.RELATIVE_PATH,
            Environment.DIRECTORY_DOWNLOADS + "/" + PASTA);
        v.put(MediaStore.Downloads.IS_PENDING, 1);
        Uri uri = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
        if (uri == null) throw new Exception(getString(R.string.nao_criar_arquivo));
        return uri;
    }

    private void concluirDestino(Uri uri) {
        ContentValues v = new ContentValues();
        v.put(MediaStore.Downloads.IS_PENDING, 0);
        getContentResolver().update(uri, v, null, null);
    }

    private void copiarParaDestino(File origem, Uri destino) throws Exception {
        try (InputStream in = new FileInputStream(origem);
             OutputStream out = getContentResolver().openOutputStream(destino)) {
            if (out == null) throw new Exception(getString(R.string.nao_abrir_destino));
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        }
    }

    // ---------- Download validado (1.4.1) ----------
    // Baixa primeiro para a cache, confere o conteúdo de verdade
    // (assinatura do arquivo, tamanho, playlist/HTML nunca viram
    // vídeo) e só depois copia para Downloads. Item inválido falha
    // e a fila continua; nada corrompido é guardado.

    private static class ArquivoPronto {
        File arquivo; String ext; String mime; long tamanho;
        ArquivoPronto(File a, String e, String m) {
            arquivo = a; ext = e; mime = m; tamanho = a.length();
        }
    }

    private File arquivoCache(String sufixo) {
        File dir = new File(getCacheDir(), "downloads");
        if (!dir.exists()) dir.mkdirs();
        return new File(dir, "dl-" + System.nanoTime() + sufixo);
    }

    private ArquivoPronto baixarValidado(Extrator.Resolvido r, String pagina,
                                         int qualidade) throws Exception {
        if (r.hls) return baixarHls(r.url, pagina, qualidade);
        return baixarDireto(r.url, pagina, qualidade);
    }

    private ArquivoPronto baixarDireto(String endereco, String pagina,
                                       int qualidade) throws Exception {
        File tmp = arquivoCache(".bin");
        long feito = 0;
        long total = -1;
        String enderecoFinal = endereco;
        String tipo = "";
        try {
            for (int tentativa = 0; tentativa < 4; tentativa++) {
                HttpURLConnection c = abrir(endereco, pagina);
                if (feito > 0) c.setRequestProperty("Range", "bytes=" + feito + "-");
                int codigo = c.getResponseCode();
                if (codigo >= 400) {
                    c.disconnect();
                    throw new Exception(getString(R.string.site_respondeu, codigo));
                }
                enderecoFinal = c.getURL().toString();
                tipo = c.getContentType() == null ? ""
                    : c.getContentType().toLowerCase(Locale.ROOT);
                long restante = c.getContentLengthLong();
                if (feito > 0 && codigo == 200) feito = 0; // servidor ignorou a retomada
                if (restante > 0) total = feito + restante;
                long antes = feito;
                long inicio = System.currentTimeMillis();
                long ultimoAviso = 0;
                try (InputStream in = c.getInputStream();
                     OutputStream out = new FileOutputStream(tmp, feito > 0)) {
                    byte[] buf = new byte[65536];
                    int n;
                    while ((n = in.read(buf)) > 0) {
                        if (cancelado) throw new Exception(getString(R.string.cancelado));
                        out.write(buf, 0, n);
                        feito += n;
                        long agora = System.currentTimeMillis();
                        if (agora - ultimoAviso > 400) {
                            ultimoAviso = agora;
                            int pct = total > 0 ? (int) (feito * 100 / total) : 0;
                            double seg = Math.max(0.1, (agora - inicio) / 1000.0);
                            String vel = formatarBytes((long) ((feito - antes) / seg)) + "/s";
                            progresso(pct, total > 0
                                ? getString(R.string.baixando_progresso, pct,
                                    formatarBytes(feito), formatarBytes(total), vel)
                                : getString(R.string.baixando_sem_total,
                                    formatarBytes(feito), vel));
                        }
                    }
                } finally { c.disconnect(); }
                if (total <= 0 || feito >= total) break;
                if (feito == antes) break; // sem avanço: não insiste
                // Cortou no meio: retoma de onde parou (Range).
            }
            if (total > 0 && feito < total)
                throw new Exception(getString(R.string.arquivo_truncado));
            if (feito == 0) throw new Exception(getString(R.string.arquivo_vazio));
            // O conteúdo manda, não o nome: playlist disfarçada de
            // .mp4 (o bug da 1.4.0) é tratada como HLS de verdade.
            String cabeca = lerCabecaTexto(tmp);
            if (Extrator.ehPlaylist(cabeca) || tipo.contains("mpegurl")) {
                String texto = lerArquivoTexto(tmp);
                tmp.delete();
                return baixarHlsTexto(texto, enderecoFinal, pagina, qualidade);
            }
            if (ehTextoErro(cabeca))
                throw new Exception(getString(R.string.arquivo_invalido));
            return validarArquivo(tmp, enderecoFinal, tipo);
        } catch (Exception e) {
            tmp.delete();
            throw e;
        }
    }

    private ArquivoPronto baixarHls(String endereco, String pagina,
                                    int qualidade) throws Exception {
        String texto = lerUrl(endereco, pagina);
        if (!Extrator.ehPlaylist(texto))
            throw new Exception(getString(R.string.arquivo_invalido));
        return baixarHlsTexto(texto, endereco, pagina, qualidade);
    }

    private ArquivoPronto baixarHlsTexto(String texto, String base,
                                         String pagina, int qualidade)
            throws Exception {
        Extrator.ListaHls lista = Extrator.lerHls(texto, base);
        if (lista.master) {
            Extrator.Variante v = Extrator.escolherVariante(lista, qualidade);
            if (v == null || v.url == null)
                throw new Exception(getString(R.string.sem_transmissao));
            String textoVariante = lerUrl(v.url, pagina);
            if (!Extrator.ehPlaylist(textoVariante))
                throw new Exception(getString(R.string.arquivo_invalido));
            Extrator.ListaHls variante = Extrator.lerHls(textoVariante, v.url);
            String audioUrl = v.audio == null ? null : lista.audios.get(v.audio);
            if (audioUrl == null) return baixarSegmentos(variante, pagina, true);
            // Som em faixa separada: baixa os dois e junta (remux);
            // nunca entrega vídeo mudo como se estivesse certo.
            ArquivoPronto video = baixarSegmentos(variante, pagina, false);
            try {
                String textoAudio = lerUrl(audioUrl, pagina);
                if (!Extrator.ehPlaylist(textoAudio))
                    throw new Exception(getString(R.string.arquivo_invalido));
                ArquivoPronto audio = baixarSegmentos(
                    Extrator.lerHls(textoAudio, audioUrl), pagina, false);
                try {
                    File junto = remuxMp4(video.arquivo, audio.arquivo);
                    if (junto == null)
                        throw new Exception(getString(R.string.arquivo_invalido));
                    return validarArquivo(junto, "video.mp4", "video/mp4");
                } finally { audio.arquivo.delete(); }
            } finally { video.arquivo.delete(); }
        }
        if (lista.segmentos.isEmpty())
            throw new Exception(getString(R.string.transmissao_vazia));
        return baixarSegmentos(lista, pagina, true);
    }

    /** Junta os segmentos da variante (init + partes) num arquivo só. */
    private ArquivoPronto baixarSegmentos(Extrator.ListaHls lista,
                                          String pagina, boolean remuxar)
            throws Exception {
        File tmp = arquivoCache(".bin");
        long feito = 0;
        Map<String, byte[]> chaves = new LinkedHashMap<>();
        try (OutputStream out = new FileOutputStream(tmp)) {
            if (lista.initUrl != null) {
                byte[] init = baixarBytes(lista.initUrl, pagina,
                    lista.initFaixaInicio, lista.initFaixaTamanho);
                conferirSegmento(init);
                out.write(init);
                feito += init.length;
            }
            for (int i = 0; i < lista.segmentos.size(); i++) {
                if (cancelado) throw new Exception(getString(R.string.cancelado));
                Extrator.Segmento seg = lista.segmentos.get(i);
                byte[] dados = baixarBytes(seg.url, pagina,
                    seg.faixaInicio, seg.faixaTamanho);
                if (seg.metodoChave != null
                        && !"NONE".equals(seg.metodoChave)) {
                    if (!"AES-128".equals(seg.metodoChave) || seg.chaveUrl == null)
                        throw new Exception(getString(R.string.arquivo_invalido));
                    byte[] chave = chaves.get(seg.chaveUrl);
                    if (chave == null) {
                        chave = baixarBytes(seg.chaveUrl, pagina, -1, -1);
                        if (chave.length != 16)
                            throw new Exception(getString(R.string.arquivo_invalido));
                        chaves.put(seg.chaveUrl, chave);
                    }
                    dados = decifrarAes(dados, chave,
                        seg.iv != null ? seg.iv : ivDaSequencia(seg.sequencia));
                }
                conferirSegmento(dados);
                out.write(dados);
                feito += dados.length;
                int pct = (i + 1) * 100 / lista.segmentos.size();
                progresso(pct, getString(R.string.baixando_parte, pct, i + 1,
                    lista.segmentos.size(), formatarBytes(feito)));
            }
        } catch (Exception e) {
            tmp.delete();
            throw e;
        }
        if (feito == 0) {
            tmp.delete();
            throw new Exception(getString(R.string.transmissao_vazia_arquivo));
        }
        try {
            ArquivoPronto pronto = validarArquivo(tmp, "transmissao", "");
            if (remuxar) {
                // TS/fMP4 juntado vira MP4 de verdade quando o
                // aparelho sabe remontar; se não souber, fica o
                // arquivo juntado com a extensão certa dele.
                File mp4 = remuxMp4(pronto.arquivo, null);
                if (mp4 != null) {
                    try {
                        ArquivoPronto remontado =
                            validarArquivo(mp4, "video.mp4", "video/mp4");
                        pronto.arquivo.delete();
                        return remontado;
                    } catch (Exception e) { mp4.delete(); }
                }
            }
            return pronto;
        } catch (Exception e) {
            tmp.delete();
            throw e;
        }
    }

    private byte[] baixarBytes(String endereco, String pagina,
                               long faixaInicio, long faixaTamanho)
            throws Exception {
        Exception ultimo = null;
        for (int tentativa = 0; tentativa < 3; tentativa++) {
            try {
                HttpURLConnection c = abrir(endereco, pagina);
                if (faixaTamanho > 0 && faixaInicio >= 0)
                    c.setRequestProperty("Range", "bytes=" + faixaInicio
                        + "-" + (faixaInicio + faixaTamanho - 1));
                int codigo = c.getResponseCode();
                if (codigo >= 400) {
                    c.disconnect();
                    throw new Exception(getString(R.string.parte_respondeu, codigo));
                }
                try (InputStream in = c.getInputStream();
                     ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
                    byte[] buf = new byte[65536];
                    int n;
                    while ((n = in.read(buf)) > 0) {
                        if (cancelado) throw new Exception(getString(R.string.cancelado));
                        bos.write(buf, 0, n);
                    }
                    byte[] dados = bos.toByteArray();
                    if (faixaTamanho > 0 && dados.length > faixaTamanho
                            && codigo == 200 && faixaInicio >= 0) {
                        // Servidor ignorou a faixa: corta o pedaço certo.
                        byte[] corte = new byte[(int) faixaTamanho];
                        System.arraycopy(dados, (int) faixaInicio, corte, 0,
                            (int) faixaTamanho);
                        dados = corte;
                    }
                    if (dados.length == 0)
                        throw new Exception(getString(R.string.transmissao_vazia_arquivo));
                    return dados;
                } finally { c.disconnect(); }
            } catch (Exception e) {
                ultimo = e;
                if (cancelado) throw e;
            }
        }
        throw ultimo != null ? ultimo
            : new Exception(getString(R.string.transmissao_vazia_arquivo));
    }

    private void conferirSegmento(byte[] dados) throws Exception {
        String cabeca = new String(dados, 0, Math.min(dados.length, 512),
            StandardCharsets.UTF_8).replace("\uFEFF", "").trim();
        if (cabeca.startsWith("#EXTM3U") || ehTextoErro(cabeca))
            throw new Exception(getString(R.string.arquivo_invalido));
    }

    private byte[] decifrarAes(byte[] dados, byte[] chave, byte[] iv)
            throws Exception {
        Cipher cifra = Cipher.getInstance("AES/CBC/PKCS5Padding");
        cifra.init(Cipher.DECRYPT_MODE, new SecretKeySpec(chave, "AES"),
            new IvParameterSpec(iv));
        return cifra.doFinal(dados);
    }

    private byte[] ivDaSequencia(long sequencia) {
        byte[] iv = new byte[16];
        for (int i = 15; i >= 8; i--) {
            iv[i] = (byte) (sequencia & 0xFF);
            sequencia >>= 8;
        }
        return iv;
    }

    /** Remonta TS/fMP4 (e áudio separado) em MP4 sem recodificar. */
    private File remuxMp4(File principal, File audioSeparado) {
        List<MediaExtractor> extratores = new ArrayList<>();
        MediaMuxer muxer = null;
        File saida = arquivoCache(".mp4");
        try {
            List<File> entradas = new ArrayList<>();
            entradas.add(principal);
            if (audioSeparado != null) entradas.add(audioSeparado);
            List<int[]> faixas = new ArrayList<>(); // {extrator, faixa, saida}
            muxer = new MediaMuxer(saida.getAbsolutePath(),
                MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
            for (int e = 0; e < entradas.size(); e++) {
                MediaExtractor ex = new MediaExtractor();
                ex.setDataSource(entradas.get(e).getAbsolutePath());
                extratores.add(ex);
                for (int t = 0; t < ex.getTrackCount(); t++) {
                    MediaFormat formato = ex.getTrackFormat(t);
                    String mime = formato.getString(MediaFormat.KEY_MIME);
                    if (mime == null) continue;
                    if (e > 0 && !mime.startsWith("audio/")) continue;
                    ex.selectTrack(t);
                    int saidaFaixa = muxer.addTrack(formato);
                    faixas.add(new int[]{e, t, saidaFaixa});
                }
            }
            if (faixas.isEmpty()) throw new Exception("sem faixas");
            muxer.start();
            ByteBuffer buffer = ByteBuffer.allocate(1024 * 1024);
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            boolean[] acabou = new boolean[extratores.size()];
            int restantes = extratores.size();
            while (restantes > 0) {
                if (cancelado) throw new Exception(getString(R.string.cancelado));
                int escolhido = -1;
                long menorTempo = Long.MAX_VALUE;
                for (int e = 0; e < extratores.size(); e++) {
                    if (acabou[e]) continue;
                    long tempo = extratores.get(e).getSampleTime();
                    if (tempo < 0) { acabou[e] = true; restantes--; continue; }
                    if (tempo < menorTempo) { menorTempo = tempo; escolhido = e; }
                }
                if (escolhido < 0) break;
                MediaExtractor ex = extratores.get(escolhido);
                int faixaAmostra = ex.getSampleTrackIndex();
                int saidaFaixa = -1;
                for (int[] f : faixas)
                    if (f[0] == escolhido && f[1] == faixaAmostra) saidaFaixa = f[2];
                buffer.clear();
                int tamanho = ex.readSampleData(buffer, 0);
                if (tamanho < 0) { acabou[escolhido] = true; restantes--; continue; }
                if (saidaFaixa >= 0) {
                    info.offset = 0;
                    info.size = tamanho;
                    info.presentationTimeUs = Math.max(0, ex.getSampleTime());
                    info.flags = (ex.getSampleFlags()
                        & MediaExtractor.SAMPLE_FLAG_SYNC) != 0
                        ? MediaCodec.BUFFER_FLAG_KEY_FRAME : 0;
                    muxer.writeSampleData(saidaFaixa, buffer, info);
                }
                ex.advance();
            }
            muxer.stop();
            muxer.release();
            muxer = null;
            if (saida.length() < 2048) throw new Exception("remux vazio");
            return saida;
        } catch (Exception e) {
            saida.delete();
            return null;
        } finally {
            for (MediaExtractor ex : extratores) {
                try { ex.release(); } catch (Exception ignored) {}
            }
            if (muxer != null) {
                try { muxer.release(); } catch (Exception ignored) {}
            }
        }
    }

    // ---------- Validação do conteúdo ----------

    private String lerCabecaTexto(File f) {
        try (InputStream in = new FileInputStream(f)) {
            byte[] buf = new byte[1024];
            int n = in.read(buf);
            if (n <= 0) return "";
            return new String(buf, 0, n, StandardCharsets.UTF_8);
        } catch (Exception e) { return ""; }
    }

    private String lerArquivoTexto(File f) throws Exception {
        try (InputStream in = new FileInputStream(f);
             ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0 && bos.size() < 5_000_000)
                bos.write(buf, 0, n);
            return bos.toString("UTF-8");
        }
    }

    private boolean ehTextoErro(String cabeca) {
        if (cabeca == null) return false;
        String t = cabeca.replace("\uFEFF", "").trim().toLowerCase(Locale.ROOT);
        return t.startsWith("<!doctype") || t.startsWith("<html")
            || t.startsWith("<?xml") || t.startsWith("{")
            || t.startsWith("[") || t.startsWith("#extm3u");
    }

    /**
     * Confere assinatura e estrutura; devolve extensão/MIME reais.
     * Playlist, HTML, JSON ou arquivo truncado nunca passam.
     */
    private ArquivoPronto validarArquivo(File f, String endereco, String tipo)
            throws Exception {
        long tamanho = f.length();
        if (tamanho < 2048)
            throw new Exception(getString(R.string.arquivo_invalido));
        byte[] cabeca = new byte[512];
        int lidos;
        try (InputStream in = new FileInputStream(f)) {
            lidos = in.read(cabeca);
        }
        if (lidos < 16) throw new Exception(getString(R.string.arquivo_invalido));
        String texto = new String(cabeca, 0, lidos, StandardCharsets.UTF_8);
        if (ehTextoErro(texto) || Extrator.ehPlaylist(texto))
            throw new Exception(getString(R.string.arquivo_invalido));
        String ext = null;
        String mime = null;
        String dica = (endereco + " " + tipo).toLowerCase(Locale.ROOT);
        if (lidos > 8 && cabeca[4] == 'f' && cabeca[5] == 't'
                && cabeca[6] == 'y' && cabeca[7] == 'p') {
            String marca = new String(cabeca, 8, 4, StandardCharsets.US_ASCII);
            if (marca.startsWith("qt")) { ext = ".mov"; mime = "video/quicktime"; }
            else { ext = ".mp4"; mime = "video/mp4"; }
            if (!mp4TemMoov(f))
                throw new Exception(getString(R.string.arquivo_truncado));
        } else if ((cabeca[0] & 0xFF) == 0x1A && (cabeca[1] & 0xFF) == 0x45
                && (cabeca[2] & 0xFF) == 0xDF && (cabeca[3] & 0xFF) == 0xA3) {
            if (dica.contains(".mkv") || dica.contains("matroska")) {
                ext = ".mkv"; mime = "video/x-matroska";
            } else { ext = ".webm"; mime = "video/webm"; }
        } else if ((cabeca[0] & 0xFF) == 0x47 && lidos > 188
                && (cabeca[188] & 0xFF) == 0x47) {
            ext = ".ts"; mime = "video/mp2t";
        } else if (cabeca[0] == 'F' && cabeca[1] == 'L' && cabeca[2] == 'V') {
            ext = ".flv"; mime = "video/x-flv";
        } else if (cabeca[0] == 'O' && cabeca[1] == 'g'
                && cabeca[2] == 'g' && cabeca[3] == 'S') {
            ext = ".ogv"; mime = "video/ogg";
        } else if (tipo != null && tipo.startsWith("video/") && tamanho > 100_000) {
            ext = dica.contains(".webm") ? ".webm" : ".mp4";
            mime = tipo.split(";")[0].trim();
        } else {
            throw new Exception(getString(R.string.arquivo_invalido));
        }
        // Sonda do aparelho: se ela lê, tem de haver faixa de vídeo
        // ou áudio; se não lê (codec novo), a assinatura/estrutura
        // já conferidas acima decidem.
        MediaExtractor sonda = new MediaExtractor();
        try {
            sonda.setDataSource(f.getAbsolutePath());
            boolean temFaixa = false;
            for (int t = 0; t < sonda.getTrackCount(); t++) {
                String m = sonda.getTrackFormat(t)
                    .getString(MediaFormat.KEY_MIME);
                if (m != null && (m.startsWith("video/")
                        || m.startsWith("audio/"))) temFaixa = true;
            }
            if (!temFaixa)
                throw new Exception(getString(R.string.arquivo_invalido));
        } catch (Exception e) {
            if (e.getMessage() != null && e.getMessage().equals(
                    getString(R.string.arquivo_invalido))) throw e;
            // Sonda não leu: mantém pela assinatura/estrutura.
        } finally {
            try { sonda.release(); } catch (Exception ignored) {}
        }
        return new ArquivoPronto(f, ext, mime);
    }

    /** MP4 válido tem caixa moov (sem ela, cortou no meio). */
    private boolean mp4TemMoov(File f) {
        try (RandomAccessFile raf = new RandomAccessFile(f, "r")) {
            long pos = 0;
            long fim = raf.length();
            byte[] cab = new byte[16];
            while (pos + 8 <= fim) {
                raf.seek(pos);
                raf.readFully(cab, 0, 8);
                long tamanhoCaixa = ((cab[0] & 0xFFL) << 24)
                    | ((cab[1] & 0xFFL) << 16) | ((cab[2] & 0xFFL) << 8)
                    | (cab[3] & 0xFFL);
                String nome = new String(cab, 4, 4, StandardCharsets.US_ASCII);
                int cabecalho = 8;
                if (tamanhoCaixa == 1) {
                    raf.readFully(cab, 8, 8);
                    tamanhoCaixa = 0;
                    for (int i = 8; i < 16; i++)
                        tamanhoCaixa = (tamanhoCaixa << 8) | (cab[i] & 0xFFL);
                    cabecalho = 16;
                } else if (tamanhoCaixa == 0) {
                    tamanhoCaixa = fim - pos;
                }
                if ("moov".equals(nome)) return true;
                if (tamanhoCaixa < cabecalho) return false;
                pos += tamanhoCaixa;
            }
        } catch (Exception ignored) {}
        return false;
    }


    private void progresso(int pct, String txt) {
        if (filaTotal > 1)
            txt = getString(R.string.fila_posicao, filaAtual, filaTotal,
                filaNome) + "\n" + txt;
        percentagem = pct;
        textoEstado = txt;
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        nm.notify(ID_NOTIFICACAO,
            notificacao(getString(R.string.baixando_video), txt, pct, true));
        avisar("progresso");
    }

    private void avisar(String estado) {
        Intent i = new Intent(ACAO_ESTADO);
        i.setPackage(getPackageName());
        i.putExtra("estado", estado);
        sendBroadcast(i);
    }

    private void criarCanal() {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        nm.createNotificationChannel(new NotificationChannel(
            "download", getString(R.string.canal_downloads),
            NotificationManager.IMPORTANCE_LOW));
    }

    private Notification notificacao(String titulo, String texto, int pct, boolean progresso) {
        Intent abrirApp = new Intent(this, MainActivity.class);
        abrirApp.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent toque = PendingIntent.getActivity(this, 1, abrirApp,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b = new Notification.Builder(this, "download")
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(titulo)
            .setContentText(texto)
            .setContentIntent(toque)
            .setOnlyAlertOnce(true)
            .setOngoing(progresso);
        if (progresso) {
            b.setProgress(100, pct, pct <= 0);
            Intent cancelar = new Intent(this, DownloadService.class);
            cancelar.setAction(ACAO_CANCELAR);
            PendingIntent acaoCancelar = PendingIntent.getService(this, 2, cancelar,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            b.addAction(new Notification.Action.Builder(
                android.R.drawable.ic_menu_close_clear_cancel,
                getString(R.string.cancelar), acaoCancelar).build());
        }
        return b.build();
    }

    private void notificarFinal(String titulo, String texto, Uri video) {
        try {
            Notification.Builder b = new Notification.Builder(this, "download")
                .setSmallIcon(video != null
                    ? android.R.drawable.stat_sys_download_done
                    : android.R.drawable.stat_notify_error)
                .setContentTitle(titulo)
                .setContentText(texto)
                .setAutoCancel(true);
            if (video != null) {
                Intent abrir = new Intent(Intent.ACTION_VIEW);
                abrir.setDataAndType(video, "video/*");
                abrir.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                b.setContentIntent(PendingIntent.getActivity(this, 3, abrir,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
            }
            ((NotificationManager) getSystemService(NOTIFICATION_SERVICE))
                .notify(ID_NOTIFICACAO, b.build());
        } catch (Exception ignored) {}
    }

    private HttpURLConnection abrir(String endereco, String referer) throws Exception {
        return Extrator.abrir(endereco, UA_CELULAR, referer);
    }

    private String lerUrl(String endereco, String pagina) throws Exception {
        HttpURLConnection c = abrir(endereco, pagina);
        if (c.getResponseCode() >= 400)
            throw new Exception(getString(R.string.site_respondeu, c.getResponseCode()));
        try (BufferedReader r = new BufferedReader(
                new InputStreamReader(c.getInputStream(), StandardCharsets.UTF_8))) {
            StringBuilder sb = new StringBuilder();
            char[] buf = new char[8192];
            int n;
            while ((n = r.read(buf)) > 0 && sb.length() < 5_000_000) sb.append(buf, 0, n);
            return sb.toString();
        } finally { c.disconnect(); }
    }

    private String resolver(String base, String relativo) throws Exception {
        return new URL(new URL(base), relativo).toString();
    }

    static String nomeSeguro(String nome, String extensao) {
        String n = nome.replaceAll("[\\\\/:*?\"<>|]", " ").replaceAll("\\s+", " ").trim();
        if (n.isEmpty()) n = "video";
        if (n.length() > 100) n = n.substring(0, 100).trim();
        return n + extensao;
    }

    static String formatarBytes(long b) {
        if (b < 1024) return b + " B";
        if (b < 1024 * 1024) return String.format(Locale.ROOT, "%.0f KB", b / 1024.0);
        if (b < 1024L * 1024 * 1024) return String.format(Locale.ROOT, "%.1f MB", b / 1048576.0);
        return String.format(Locale.ROOT, "%.2f GB", b / 1073741824.0);
    }

    private String mensagem(Exception e) {
        String m = e.getMessage();
        return m == null || m.isEmpty() ? e.getClass().getSimpleName() : m;
    }
}
