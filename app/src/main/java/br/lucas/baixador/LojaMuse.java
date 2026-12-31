package br.lucas.baixador;

import java.util.Locale;

/**
 * Regra do Lucas (31/12/2026): quem não tem o aplicativo da Muse é convidado
 * a baixar na loja certa do aparelho — Android vai para a Play Store e
 * iPhone/iPad vai para a App Store, automaticamente conforme o sistema.
 *
 * Esta compilação é o APK Android, então o sistema detectado aqui é Android
 * e a loja aberta é a Play Store. A regra do iOS fica pronta nesta mesma
 * classe para a versão de iPhone usar a App Store sem mudar a lógica.
 */
final class LojaMuse {
    static final String PACOTE_ANDROID = "com.facebook.aura";
    static final String ID_APP_STORE = "6760173601";

    enum Sistema { ANDROID, IOS, OUTRO }

    private LojaMuse() {}

    static Sistema identificarSistema(String nomeDoSistema) {
        String s = nomeDoSistema == null ? "" : nomeDoSistema.toLowerCase(Locale.ROOT);
        if (s.contains("iphone") || s.contains("ipad") || s.contains("ios")) {
            return Sistema.IOS;
        }
        if (s.contains("android") || s.contains("linux")) {
            return Sistema.ANDROID;
        }
        return Sistema.OUTRO;
    }

    static String nomeDaLoja(Sistema sistema) {
        return sistema == Sistema.IOS ? "App Store" : "Play Store";
    }

    /** Link principal da loja do sistema detectado. */
    static String linkPrincipal(Sistema sistema) {
        if (sistema == Sistema.IOS) {
            return "https://apps.apple.com/app/id" + ID_APP_STORE;
        }
        return "market://details?id=" + PACOTE_ANDROID;
    }

    /** Link de reserva, usado se a loja do aparelho não abrir o principal. */
    static String linkReserva(Sistema sistema) {
        if (sistema == Sistema.IOS) {
            return "https://apps.apple.com/app/id" + ID_APP_STORE;
        }
        return "https://play.google.com/store/apps/details?id=" + PACOTE_ANDROID;
    }
}
