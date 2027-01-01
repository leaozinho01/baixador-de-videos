package br.lucas.baixador;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileNotFoundException;

/**
 * Entrega o APK da atualização ao instalador do Android (1.3.1),
 * sem abrir navegador. Só serve arquivos da pasta interna
 * cache/atualizacoes, com nome simples de APK; nada mais sai daqui.
 */
public class ProvedorArquivo extends ContentProvider {
    static final String AUTORIDADE = "br.lucas.baixador.arquivos";

    @Override public boolean onCreate() { return true; }

    private File arquivo(Uri uri) throws FileNotFoundException {
        String nome = uri.getLastPathSegment();
        if (nome == null || !nome.endsWith(".apk")
                || nome.contains("/") || nome.contains("\\")
                || nome.contains("..")) {
            throw new FileNotFoundException("arquivo nao permitido");
        }
        File pasta = new File(getContext().getCacheDir(), "atualizacoes");
        File f = new File(pasta, nome);
        try {
            String canonico = f.getCanonicalPath();
            if (!canonico.startsWith(pasta.getCanonicalPath() + File.separator)) {
                throw new FileNotFoundException("fora da pasta de atualizacoes");
            }
        } catch (java.io.IOException e) {
            throw new FileNotFoundException(e.getMessage());
        }
        if (!f.isFile()) throw new FileNotFoundException(nome);
        return f;
    }

    @Override public ParcelFileDescriptor openFile(Uri uri, String modo)
            throws FileNotFoundException {
        return ParcelFileDescriptor.open(arquivo(uri),
            ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override public Cursor query(Uri uri, String[] projecao, String selecao,
            String[] args, String ordem) {
        MatrixCursor cursor = new MatrixCursor(
            new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE});
        try {
            File f = arquivo(uri);
            cursor.addRow(new Object[]{f.getName(), f.length()});
        } catch (FileNotFoundException ignored) {}
        return cursor;
    }

    @Override public String getType(Uri uri) {
        return "application/vnd.android.package-archive";
    }

    @Override public Uri insert(Uri uri, ContentValues valores) { return null; }
    @Override public int delete(Uri uri, String s, String[] a) { return 0; }
    @Override public int update(Uri uri, ContentValues v, String s, String[] a) { return 0; }
}
