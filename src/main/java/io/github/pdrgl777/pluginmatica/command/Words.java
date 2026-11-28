package io.github.pdrgl777.pluginmatica.command;

import java.util.Locale;

/** Subcomandos e argumentos aceitos em inglês e português. */
final class Words {
    enum Sub {
        HELP("help", "ajuda", false),
        LIST("list", "listar", false),
        SELECT("select", "selecionar", false),
        LOAD("load", "carregar", false, "place", "colocar"),
        ROTATE("rotate", "girar", false),
        MIRROR("mirror", "espelhar", false),
        UNLOAD("unload", "descarregar", false, "undo", "desfazer"),
        INFO("info", "info", false),
        BUILD("build", "construir", false),
        LAYER("layer", "camada", false),
        MATERIALS("materials", "materiais", false),
        LANGUAGE("language", "idioma", false),
        RELOAD("reload", "recarregar", true),
        DOWNLOAD("download", "baixar", true),
        ZONE("zone", "zona", false),
        CONFIG("config", "config", true),
        RESTOREALL("restoreall", "restaurartudo", true);

        final String en;
        final String pt;
        final boolean admin;
        /** Nomes antigos que ainda funcionam, mas não aparecem na ajuda nem no tab. */
        final String[] old;

        Sub(String en, String pt, boolean admin, String... old) {
            this.en = en;
            this.pt = pt;
            this.admin = admin;
            this.old = old;
        }

        String name(String lang) {
            return lang.equals("pt") ? pt : en;
        }

        static Sub parse(String arg) {
            String a = arg.toLowerCase(Locale.ROOT);
            for (Sub s : values()) {
                if (s.en.equals(a) || s.pt.equals(a)) return s;
                for (String o : s.old) {
                    if (o.equals(a)) return s;
                }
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
    static final String[] OFF = {"stop", "parar", "off", "sair"};
    static final String[] RESUME = {"resume", "continuar", "retomar"};
    static final String[] UP = {"up", "subir", "cima"};
    static final String[] DOWN = {"down", "descer", "baixo"};
    static final String[] ADD = {"add", "adicionar"};
    static final String[] REMOVE = {"remove", "remover"};
    static final String[] LIST = {"list", "listar"};
    static final String[] SHOW = {"show", "ver", "mostrar"};
    static final String[] CONFIRM = {"confirm", "confirmar"};
    static final String[] CANCEL = {"cancel", "cancelar"};
    static final String[] POS1 = {"pos1", "pos1", "p1"};
    static final String[] POS2 = {"pos2", "pos2", "p2"};
    static final String[] CREATE = {"create", "criar"};
    static final String[] RESERVE = {"reserve", "reservar"};
    static final String[] ALLY = {"ally", "aliado", "aliados", "allies"};
    static final String[] INFO = {"info", "info"};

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
