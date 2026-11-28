package io.github.pdrgl777.pluginmatica.command;

import java.util.Locale;

/** Subcomandos e argumentos aceitos em inglês e português. */
final class Words {
    enum Sub {
        HELP("help", "ajuda", false),
        LIST("list", "listar", false),
        SELECT("select", "selecionar", false),
        PLACE("place", "colocar", false),
        ROTATE("rotate", "girar", false),
        MIRROR("mirror", "espelhar", false),
        UNDO("undo", "desfazer", false),
        INFO("info", "info", false),
        BUILD("build", "construir", false),
        LAYER("layer", "camada", false),
        LANGUAGE("language", "idioma", false),
        RELOAD("reload", "recarregar", true),
        ZONE("zone", "zona", true),
        RESTOREALL("restoreall", "restaurartudo", true);

        final String en;
        final String pt;
        final boolean admin;

        Sub(String en, String pt, boolean admin) {
            this.en = en;
            this.pt = pt;
            this.admin = admin;
        }

        String name(String lang) {
            return lang.equals("pt") ? pt : en;
        }

        static Sub parse(String arg) {
            String a = arg.toLowerCase(Locale.ROOT);
            for (Sub s : values()) {
                if (s.en.equals(a) || s.pt.equals(a)) return s;
            }
            return null;
        }
    }

    // Argumentos: {inglês, português, outros sinônimos...}
    static final String[] HERE = {"here", "aqui"};
    static final String[] RIGHT = {"right", "direita"};
    static final String[] LEFT = {"left", "esquerda"};
    static final String[] FULL = {"full", "completo", "tudo"};
    static final String[] LAYER = {"layer", "camada"};
    static final String[] OFF = {"off", "parar", "sair", "stop"};
    static final String[] UP = {"up", "subir", "cima"};
    static final String[] DOWN = {"down", "descer", "baixo"};
    static final String[] ADD = {"add", "adicionar"};
    static final String[] REMOVE = {"remove", "remover"};
    static final String[] LIST = {"list", "listar"};

    private Words() {}

    /** Aceita qualquer sinônimo, com ou sem "-" na frente (ex.: -full, -camada). */
    static boolean is(String arg, String[] word) {
        String a = arg.toLowerCase(Locale.ROOT);
        if (a.startsWith("-")) a = a.substring(1);
        for (String w : word) {
            if (w.equals(a)) return true;
        }
        return false;
    }

    static String of(String[] word, String lang) {
        return lang.equals("pt") ? word[1] : word[0];
    }
}
