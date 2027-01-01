package br.lucas.baixador;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.content.res.Resources;

import java.util.Locale;

/**
 * Preferências do Lucas (1.3.0): idioma (seguir o sistema, português,
 * inglês ou espanhol), modo escuro (automático do sistema, claro ou
 * escuro) e cores dinâmicas ligadas/desligadas. Tudo salvo no aparelho.
 */
final class Preferencias {
    static final String ARQUIVO = "baixador";
    static final String IDIOMA_SISTEMA = "sistema";
    static final String TEMA_AUTOMATICO = "automatico";
    static final String TEMA_CLARO = "claro";
    static final String TEMA_ESCURO = "escuro";

    private Preferencias() {}

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(ARQUIVO, Context.MODE_PRIVATE);
    }

    static String idioma(Context c) {
        return prefs(c).getString("idioma", IDIOMA_SISTEMA);
    }

    static String tema(Context c) {
        return prefs(c).getString("tema", TEMA_AUTOMATICO);
    }

    static boolean coresDinamicas(Context c) {
        return prefs(c).getBoolean("cores_dinamicas", true);
    }

    /** Aplica o idioma escolhido (ou o do sistema) a um contexto. */
    static Context aplicarIdioma(Context base) {
        String escolhido = idioma(base);
        if (IDIOMA_SISTEMA.equals(escolhido)) return base;
        Locale local;
        if ("en".equals(escolhido)) local = Locale.ENGLISH;
        else if ("es".equals(escolhido)) local = new Locale("es");
        else local = new Locale("pt", "BR");
        Locale.setDefault(local);
        Configuration cfg = new Configuration(base.getResources().getConfiguration());
        cfg.setLocale(local);
        cfg.setLocales(new android.os.LocaleList(local));
        return base.createConfigurationContext(cfg);
    }

    /** Verdadeiro se a tela deve ficar escura, conforme a escolha/sistema. */
    static boolean escuro(Context c) {
        String t = tema(c);
        if (TEMA_ESCURO.equals(t)) return true;
        if (TEMA_CLARO.equals(t)) return false;
        int modo = c.getResources().getConfiguration().uiMode
            & Configuration.UI_MODE_NIGHT_MASK;
        return modo == Configuration.UI_MODE_NIGHT_YES;
    }
}
