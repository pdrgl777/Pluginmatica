package io.github.pdrgl777.pluginmatica.lang;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.ComponentLike;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.NamespacedKey;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Mensagens em português e inglês. Os textos ficam em plugins/Pluginmatica/lang/pt.yml e en.yml
 * (MiniMessage, com placeholders tipo <name>). Cada jogador escolhe o seu com /sch idioma; sem
 * escolha, usa o idioma do próprio jogo (pt_* = português, resto = inglês) ou o da config.
 */
public final class Lang {
    public static final List<String> CODES = List.of("pt", "en");
    private static final MiniMessage MM = MiniMessage.miniMessage();

    private final JavaPlugin plugin;
    private final NamespacedKey key;
    private final Map<String, YamlConfiguration> files = new HashMap<>();
    private String fallback = "pt";
    private boolean auto = true;

    public Lang(JavaPlugin plugin) {
        this.plugin = plugin;
        this.key = new NamespacedKey(plugin, "language");
    }

    public void load(String configured) {
        files.clear();
        // Versão nova do plugin: os textos mudam (comandos novos etc.), então os arquivos do servidor são
        // trocados pelos novos. Os antigos ficam como .yml.old pra quem tinha editado alguma coisa.
        File marker = new File(plugin.getDataFolder(), "lang/.version");
        String version = plugin.getPluginMeta().getVersion();
        boolean upgrade;
        try {
            upgrade = !marker.exists() || !version.equals(java.nio.file.Files.readString(marker.toPath()).trim());
        } catch (IOException e) {
            upgrade = true;
        }
        for (String code : CODES) {
            String path = "lang/" + code + ".yml";
            File file = new File(plugin.getDataFolder(), path);
            if (upgrade && file.exists()) {
                try {
                    java.nio.file.Files.move(file.toPath(), new File(plugin.getDataFolder(), path + ".old").toPath(),
                            java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                } catch (IOException e) {
                    plugin.getLogger().warning("Não consegui atualizar " + path + ": " + e.getMessage());
                }
            }
            if (!file.exists()) plugin.saveResource(path, false);
            YamlConfiguration yml = YamlConfiguration.loadConfiguration(file);
            // Textos novos de versões futuras aparecem mesmo se o arquivo do servidor for antigo.
            try (InputStream in = plugin.getResource(path)) {
                if (in != null) {
                    yml.setDefaults(YamlConfiguration.loadConfiguration(new InputStreamReader(in, StandardCharsets.UTF_8)));
                }
            } catch (IOException ignored) {
                // usa só o arquivo do disco
            }
            files.put(code, yml);
        }
        if (upgrade) {
            try {
                java.nio.file.Files.writeString(marker.toPath(), version);
            } catch (IOException e) {
                plugin.getLogger().warning("Não consegui gravar lang/.version: " + e.getMessage());
            }
        }
        String c = configured == null ? "auto" : configured.toLowerCase(Locale.ROOT);
        auto = !CODES.contains(c);
        fallback = auto ? "pt" : c;
    }

    // ------------------------------------------------------------ idioma de cada um

    public String code(CommandSender sender) {
        if (sender instanceof Player p) {
            String chosen = p.getPersistentDataContainer().get(key, PersistentDataType.STRING);
            if (chosen != null && files.containsKey(chosen)) return chosen;
            if (auto) return p.locale().getLanguage().equals("pt") ? "pt" : "en";
        }
        return fallback;
    }

    public void set(Player p, String code) {
        p.getPersistentDataContainer().set(key, PersistentDataType.STRING, code);
    }

    /** "pt", "en", "portugues", "english"... -> código, ou null. */
    public static String parseCode(String arg) {
        String a = arg.toLowerCase(Locale.ROOT);
        if (a.startsWith("pt") || a.startsWith("port") || a.equals("br")) return "pt";
        if (a.startsWith("en") || a.startsWith("ing") || a.equals("us")) return "en";
        return null;
    }

    // ------------------------------------------------------------ textos

    public String raw(String code, String path) {
        YamlConfiguration yml = files.get(code);
        String v = yml == null ? null : yml.getString(path);
        if (v == null && !code.equals("pt")) v = raw("pt", path);
        return v == null ? path : v;
    }

    public String raw(CommandSender to, String path) {
        return raw(code(to), path);
    }

    public List<String> rawList(CommandSender to, String path) {
        YamlConfiguration yml = files.get(code(to));
        return yml == null ? List.of() : yml.getStringList(path);
    }

    /**
     * Monta a mensagem. args = pares nome/valor. Texto vira placeholder "unparsed" (seguro contra
     * tags vindas de jogador/arquivo); Component entra como componente (ex.: nome traduzido do bloco).
     */
    public Component get(CommandSender to, String path, Object... args) {
        return MM.deserialize(raw(to, path), resolvers(args));
    }

    public static Component format(String template, Object... args) {
        return MM.deserialize(template, resolvers(args));
    }

    private static TagResolver resolvers(Object... args) {
        TagResolver.Builder b = TagResolver.builder();
        for (int i = 0; i + 1 < args.length; i += 2) {
            String name = String.valueOf(args[i]);
            Object v = args[i + 1];
            if (v instanceof ComponentLike c) {
                b.resolver(Placeholder.component(name, c));
            } else {
                b.resolver(Placeholder.unparsed(name, String.valueOf(v)));
            }
        }
        return b.build();
    }

    public void send(CommandSender to, String path, Object... args) {
        to.sendMessage(get(to, "prefix").append(get(to, path, args)));
    }

    public void line(CommandSender to, String path, Object... args) {
        to.sendMessage(get(to, path, args));
    }

    /**
     * Nome do bloco/item no idioma escolhido no plugin. O jogo traduz sozinho, mas no idioma do cliente:
     * quem joga com o Minecraft em português e escolheu inglês no plugin veria o nome em português.
     * Nesse caso o nome em inglês é montado aqui. (Português com o jogo em outro idioma continua com o
     * nome do jogo: o servidor não tem os nomes em português.)
     */
    public Component itemName(CommandSender to, org.bukkit.Material m) {
        String client = to instanceof Player p ? p.locale().getLanguage() : "en";
        if (code(to).equals("en") && !client.equals("en")) return Component.text(englishName(m));
        return Component.translatable(m.translationKey());
    }

    static String englishName(org.bukkit.Material m) {
        StringBuilder sb = new StringBuilder();
        for (String w : m.name().toLowerCase(Locale.ROOT).split("_")) {
            if (w.isEmpty()) continue;
            if (sb.length() > 0) sb.append(' ');
            boolean small = sb.length() > 0 && (w.equals("of") || w.equals("o") || w.equals("on") || w.equals("a") || w.equals("the") || w.equals("and") || w.equals("with"));
            sb.append(small ? w : Character.toUpperCase(w.charAt(0)) + w.substring(1));
        }
        return sb.toString();
    }

    public void bar(Player to, String path, Object... args) {
        to.sendActionBar(get(to, path, args));
    }
}
