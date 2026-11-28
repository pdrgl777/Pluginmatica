package io.github.pdrgl777.pluginmatica.command;

import io.github.pdrgl777.pluginmatica.PluginmaticaPlugin;
import io.github.pdrgl777.pluginmatica.lang.Lang;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;
import org.bukkit.Material;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.FileConfiguration;

/**
 * /sch config &lt;chave&gt; [valor]: muda qualquer opção da config.yml pelo jogo, salva e recarrega na hora.
 * O tipo do valor segue o que já está lá (número, sim/não, texto). Listas: add/remove.
 */
final class ConfigCommand {
    private final PluginmaticaPlugin plugin;

    ConfigCommand(PluginmaticaPlugin plugin) {
        this.plugin = plugin;
    }

    private List<String> keys() {
        FileConfiguration c = plugin.getConfig();
        java.util.Set<String> all = new java.util.LinkedHashSet<>(c.getKeys(true));
        if (c.getDefaults() != null) all.addAll(c.getDefaults().getKeys(true));
        List<String> out = new ArrayList<>();
        for (String k : all) {
            if (!c.isConfigurationSection(k)) out.add(k);
        }
        return out;
    }

    void run(CommandSender sender, String[] args) {
        Lang lang = plugin.lang();
        FileConfiguration c = plugin.getConfig();
        if (args.length < 2) {
            lang.send(sender, "config.usage");
            lang.send(sender, "config.keys", "keys", String.join(", ", keys()));
            return;
        }
        String key = args[1];
        if (!c.contains(key) || c.isConfigurationSection(key)) {
            lang.send(sender, "config.unknown", "key", key);
            return;
        }
        Object cur = c.get(key);
        if (args.length == 2) {
            lang.send(sender, "config.value", "key", key, "value", String.valueOf(cur));
            return;
        }
        String raw = String.join(" ", Arrays.copyOfRange(args, 2, args.length)).trim();
        Object value;
        try {
            value = parse(cur, raw, args);
        } catch (IllegalArgumentException e) {
            lang.send(sender, "config.bad-value", "key", key, "value", raw, "error", String.valueOf(e.getMessage()));
            return;
        }
        c.set(key, value);
        plugin.saveConfig();
        plugin.reloadSettings();
        // Blacklist e limite de volume mudam como as schematics são lidas: relê a pasta.
        if (key.equals("blacklist") || key.equals("limits.max-volume")) {
            plugin.registry().loadAll(n -> { });
        }
        plugin.actionLog().log("config " + key + " = " + value + " por " + sender.getName());
        lang.send(sender, "config.set", "key", key, "value", String.valueOf(plugin.getConfig().get(key)));
    }

    private static Object parse(Object cur, String raw, String[] args) {
        if (cur instanceof Boolean) {
            return switch (raw.toLowerCase(Locale.ROOT)) {
                case "true", "sim", "yes", "on", "ligado", "1" -> true;
                case "false", "nao", "não", "no", "off", "desligado", "0" -> false;
                default -> throw new IllegalArgumentException("true/false");
            };
        }
        if (cur instanceof Integer) return Integer.parseInt(raw);
        if (cur instanceof Long) return Long.parseLong(raw);
        if (cur instanceof Double || cur instanceof Float) return Double.parseDouble(raw.replace(',', '.'));
        if (cur instanceof List<?> list) {
            // /sch config blacklist add STONE | remove STONE
            if (args.length < 4) throw new IllegalArgumentException("add|remove <item>");
            String item = args[3].toUpperCase(Locale.ROOT);
            if (Material.matchMaterial(item) == null) throw new IllegalArgumentException("material?");
            List<String> out = new ArrayList<>();
            for (Object o : list) out.add(String.valueOf(o));
            if (Words.is(args[2], Words.ADD)) {
                if (!out.contains(item)) out.add(item);
            } else if (Words.is(args[2], Words.REMOVE)) {
                out.remove(item);
            } else {
                throw new IllegalArgumentException("add|remove <item>");
            }
            return out;
        }
        return raw;
    }

    List<String> tab(String[] args, String code) {
        if (args.length == 2) return SchCommand.filter(keys().stream(), args[1]);
        Object cur = plugin.getConfig().get(args[1]);
        if (args.length == 3) {
            if (cur instanceof Boolean) return SchCommand.filter(Stream.of("true", "false"), args[2]);
            if (cur instanceof List<?>) return SchCommand.filter(Stream.of(Words.of(Words.ADD, code), Words.of(Words.REMOVE, code)), args[2]);
            if (cur != null) return List.of(String.valueOf(cur));
        }
        return List.of();
    }
}
