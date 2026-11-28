package io.github.pdrgl777.pluginmatica.command;

import io.github.pdrgl777.pluginmatica.PluginmaticaPlugin;
import io.github.pdrgl777.pluginmatica.build.BuildManager;
import io.github.pdrgl777.pluginmatica.command.Words.Sub;
import io.github.pdrgl777.pluginmatica.lang.Lang;
import io.github.pdrgl777.pluginmatica.paste.PasteSession;
import io.github.pdrgl777.pluginmatica.player.Materials;
import io.github.pdrgl777.pluginmatica.player.PlayerActions;
import io.github.pdrgl777.pluginmatica.schematic.Schematic;
import io.github.pdrgl777.pluginmatica.zone.ZoneEditor;
import io.github.pdrgl777.pluginmatica.zone.ZoneManager;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

/** /sch — aceita os subcomandos em português e em inglês (ex.: /sch girar = /sch rotate). */
public final class SchCommand implements TabExecutor {
    private final PluginmaticaPlugin plugin;

    public SchCommand(PluginmaticaPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        Lang lang = plugin.lang();
        Sub sub = args.length == 0 ? Sub.HELP : Sub.parse(args[0]);
        if (sub == null) {
            lang.send(sender, "cmd.unknown");
            sub = Sub.HELP;
        }
        if (sub.admin) {
            if (!sender.hasPermission("pluginmatica.admin")) {
                lang.send(sender, "cmd.no-permission");
                return true;
            }
            switch (sub) {
                case RELOAD -> {
                    plugin.reloadSettings();
                    plugin.registry().loadAll(n -> lang.send(sender, "reload.done", "count", n));
                }
                case ZONE -> zone(sender, args);
                case DOWNLOAD -> {
                    if (args.length < 2) lang.send(sender, "download.usage");
                    else plugin.downloader().download(sender, args[1], args.length >= 3 ? args[2] : null);
                }
                case RESTOREALL -> {
                    int n = plugin.sessions().restoreAll("restoreall por " + sender.getName());
                    lang.send(sender, "restoreall.done", "count", n);
                }
                default -> { }
            }
            return true;
        }
        if (sub == Sub.HELP) {
            help(sender);
            return true;
        }
        if (!(sender instanceof Player p)) {
            lang.send(sender, "cmd.players-only");
            return true;
        }
        if (!p.hasPermission("pluginmatica.use")) {
            lang.send(p, "cmd.no-permission");
            return true;
        }
        PlayerActions actions = plugin.actions();
        BuildManager build = plugin.build();
        switch (sub) {
            case LIST -> list(p);
            case SELECT -> select(p, args);
            case LOAD -> {
                if (args.length >= 2 && Words.is(args[1], Words.HERE)) {
                    Block anchor = lookedAt(p);
                    if (anchor == null) lang.send(p, "place.look", "range", plugin.cfg().placeHereRange());
                    else actions.paste(p, anchor);
                } else {
                    actions.giveTool(p);
                }
            }
            case ROTATE -> {
                boolean left = args.length >= 2 && Words.is(args[1], Words.LEFT);
                PlayerActions.Selection sel = actions.selection(p);
                sel.setTransform(sel.transform().rotated(left ? -1 : 1));
                lang.send(p, "rotate.done", "degrees", sel.transform().degrees());
                actions.refresh(p);
                build.refresh(p);
            }
            case MIRROR -> {
                PlayerActions.Selection sel = actions.selection(p);
                sel.setTransform(sel.transform().mirrored());
                lang.send(p, "mirror.done", "state", lang.raw(p, sel.transform().mirror() ? "word.affirmative" : "word.negative"));
                actions.refresh(p);
                build.refresh(p);
            }
            case UNLOAD -> actions.undo(p);
            case MATERIALS -> {
                PlayerActions.Selection sel = actions.selection(p);
                Schematic s = plugin.registry().get(sel.schematic());
                if (s == null) lang.send(p, sel.schematic() == null ? "select.first" : "select.missing", "name", String.valueOf(sel.schematic()));
                else Materials.show(p, s, lang);
            }
            case INFO -> info(p);
            case BUILD -> build(p, args);
            case LAYER -> layer(p, args);
            case LANGUAGE -> language(p, args);
            default -> help(p);
        }
        return true;
    }

    /** Bloco em cima do que o jogador está olhando, ou null. */
    private Block lookedAt(Player p) {
        Block target = p.getTargetBlockExact(plugin.cfg().placeHereRange());
        return target == null ? null : target.getRelative(BlockFace.UP);
    }

    private void help(CommandSender s) {
        Lang lang = plugin.lang();
        for (String line : lang.rawList(s, "help.lines")) s.sendMessage(Lang.format(line));
        if (s.hasPermission("pluginmatica.admin")) {
            for (String line : lang.rawList(s, "help.admin")) s.sendMessage(Lang.format(line));
        }
    }

    private void list(Player p) {
        Lang lang = plugin.lang();
        var names = plugin.registry().names();
        if (names.isEmpty()) {
            lang.send(p, "list.empty");
            return;
        }
        lang.send(p, "list.header", "count", names.size());
        String selected = plugin.actions().selection(p).schematic();
        String selectCmd = Sub.SELECT.name(lang.code(p));
        int number = 0;
        for (String name : names) {
            number++;
            Schematic s = plugin.registry().get(name);
            Component nameC = Component.text(name, NamedTextColor.YELLOW)
                    .clickEvent(ClickEvent.runCommand("/sch " + selectCmd + " " + number))
                    .hoverEvent(HoverEvent.showText(lang.get(p, "list.hover", "name", name)));
            lang.line(p, name.equals(selected) ? "list.entry-selected" : "list.entry",
                    "number", number, "name", nameC, "size", s.dimensions(), "blocks", s.nonAir());
        }
    }

    private void select(Player p, String[] args) {
        Lang lang = plugin.lang();
        if (args.length < 2) {
            lang.send(p, "select.usage");
            return;
        }
        Schematic s = plugin.registry().get(args[1]);
        if (s == null && args[1].matches("\\d{1,6}")) {
            // Número da /sch listar (mais fácil que digitar nome grande, principalmente no Bedrock).
            List<String> names = new ArrayList<>(plugin.registry().names());
            int n = Integer.parseInt(args[1]);
            if (n >= 1 && n <= names.size()) s = plugin.registry().get(names.get(n - 1));
        }
        if (s == null) {
            lang.send(p, "select.not-found");
            return;
        }
        plugin.actions().selection(p).setSchematic(s.name());
        lang.send(p, "select.done", "name", s.name(), "size", s.dimensions(), "blocks", s.nonAir());
        plugin.build().refresh(p);
    }

    private void info(Player p) {
        Lang lang = plugin.lang();
        Block target = p.getTargetBlockExact(10);
        PasteSession s = target == null ? null : plugin.sessions().sessionAt(target);
        if (s != null) {
            long min = (System.currentTimeMillis() - s.createdAt()) / 60_000;
            lang.send(p, "info.session", "name", s.schematic(), "owner", s.ownerName(), "blocks", s.size(), "minutes", min);
            return;
        }
        PlayerActions.Selection sel = plugin.actions().selection(p);
        PasteSession own = plugin.sessions().sessionOf(p.getUniqueId());
        lang.send(p, "info.selection",
                "name", sel.schematic() == null ? lang.raw(p, "word.none") : sel.schematic(),
                "degrees", sel.transform().degrees(),
                "mirrored", sel.transform().mirror() ? lang.raw(p, "word.mirrored-suffix") : "");
        if (own == null) lang.send(p, "info.not-placed");
        else lang.send(p, "info.placed-at", "x", own.anchorX(), "y", own.anchorY(), "z", own.anchorZ());
    }

    private void build(Player p, String[] args) {
        BuildManager build = plugin.build();
        BuildManager.Mode mode = null;
        boolean here = false;
        for (int i = 1; i < args.length; i++) {
            if (Words.is(args[i], Words.OFF)) {
                build.stop(p, true);
                return;
            }
            if (Words.is(args[i], Words.RESUME)) {
                if (build.isBuilding(p)) build.stop(p, false);
                PasteSession preview = plugin.sessions().sessionOf(p.getUniqueId());
                if (preview != null) {
                    plugin.sessions().restore(preview, "construir");
                    plugin.lang().send(p, "build.preview-removed");
                }
                build.resume(p);
                return;
            }
            if (Words.is(args[i], Words.FULL)) mode = BuildManager.Mode.FULL;
            else if (Words.is(args[i], Words.LAYER)) mode = BuildManager.Mode.LAYER;
            else if (Words.is(args[i], Words.HERE)) here = true;
        }
        boolean building = build.isBuilding(p);
        if (building && mode == null && !here) {
            build.stop(p, true); // /sch construir de novo = desliga
            return;
        }
        boolean bedrock = BuildManager.isBedrock(p);
        if (mode == null) {
            if (building) {
                mode = build.mode(p);
            } else if (bedrock) {
                mode = BuildManager.Mode.LAYER; // no Bedrock começa por camada, que é bem mais leve
                plugin.lang().send(p, "build.bedrock-layer-default");
            } else {
                mode = BuildManager.Mode.FULL;
            }
        } else if (bedrock && mode == BuildManager.Mode.FULL) {
            plugin.lang().send(p, "build.bedrock-full-warning");
        }
        Block anchor = null;

        // Se a prévia (blocos colados) estiver no mundo, tira ela e constrói no mesmo lugar:
        // senão os blocos colados contam como "já construído" e nenhuma partícula aparece.
        PasteSession preview = plugin.sessions().sessionOf(p.getUniqueId());
        if (preview != null) {
            World w = Bukkit.getWorld(preview.worldId());
            Block previewAnchor = w == null ? null : w.getBlockAt(preview.anchorX(), preview.anchorY(), preview.anchorZ());
            plugin.sessions().restore(preview, "construir");
            plugin.lang().send(p, "build.preview-removed");
            if (!here && previewAnchor != null) {
                build.start(p, previewAnchor, mode);
                return;
            }
        }

        if (here) {
            anchor = lookedAt(p);
            if (anchor == null) {
                plugin.lang().send(p, "build.look", "range", plugin.cfg().placeHereRange());
                return;
            }
        } else if (!building) {
            // Usa o lugar onde ele colou por último; se nunca colou, o bloco que está olhando.
            anchor = plugin.actions().selection(p).lastAnchor();
            if (anchor == null) anchor = lookedAt(p);
            if (anchor == null) {
                plugin.lang().send(p, "build.look", "range", plugin.cfg().placeHereRange());
                return;
            }
        }
        build.start(p, anchor, mode);
    }

    private void layer(Player p, String[] args) {
        BuildManager build = plugin.build();
        if (args.length < 2) {
            plugin.lang().send(p, "layer.usage");
            return;
        }
        if (Words.is(args[1], Words.UP)) {
            build.changeLayer(p, 1);
        } else if (Words.is(args[1], Words.DOWN)) {
            build.changeLayer(p, -1);
        } else {
            try {
                build.setLayer(p, Integer.parseInt(args[1]));
            } catch (NumberFormatException e) {
                plugin.lang().send(p, "layer.usage");
            }
        }
    }

    private void language(Player p, String[] args) {
        Lang lang = plugin.lang();
        if (args.length < 2) {
            lang.send(p, "lang.current", "language", lang.raw(p, "lang.name"));
            lang.send(p, "lang.usage");
            return;
        }
        String code = Lang.parseCode(args[1]);
        if (code == null) {
            lang.send(p, "lang.usage");
            return;
        }
        lang.set(p, code);
        lang.send(p, "lang.set", "language", lang.raw(code, "lang.name"));
    }

    private void zone(CommandSender sender, String[] args) {
        Lang lang = plugin.lang();
        ZoneManager zones = plugin.zones();
        ZoneEditor editor = plugin.zoneEditor();
        int gap = plugin.cfg().zoneMinGap();
        if (args.length >= 2 && Words.is(args[1], Words.ADD)) {
            if (!(sender instanceof Player p) || args.length < 4) {
                lang.send(sender, "zone.usage-add");
                return;
            }
            int radius;
            try {
                radius = Integer.parseInt(args[3]);
            } catch (NumberFormatException e) {
                lang.send(sender, "zone.bad-radius");
                return;
            }
            if (radius < 1 || radius > 10_000) {
                lang.send(sender, "zone.bad-radius");
                return;
            }
            String name = ZoneManager.normalize(args[2]);
            if (zones.get(name) != null) {
                lang.send(sender, "zone.exists", "name", name);
                return;
            }
            Location l = p.getLocation();
            ZoneManager.Zone z = new ZoneManager.Zone(name, l.getWorld().getName(), l.getBlockX(), l.getBlockZ(), radius);
            List<ZoneManager.Zone> close = zones.tooClose(z, gap);
            if (!close.isEmpty()) {
                editor.show(p, List.of(z), close);
                lang.send(sender, "zone.too-close", "other", close.get(0).name(), "gap", gap);
                return;
            }
            editor.propose(p, z);
            lang.send(sender, "zone.proposal", "name", name, "radius", radius, "x", z.x(), "z", z.z(),
                    "seconds", ZoneEditor.PREVIEW_SECONDS);
            return;
        }
        if (args.length >= 2 && Words.is(args[1], Words.CONFIRM)) {
            if (!(sender instanceof Player p)) return;
            ZoneManager.Zone z = editor.take(p);
            if (z == null) {
                lang.send(sender, "zone.confirm-none");
                return;
            }
            List<ZoneManager.Zone> close = zones.tooClose(z, gap);
            if (!close.isEmpty() || zones.get(z.name()) != null) {
                lang.send(sender, close.isEmpty() ? "zone.exists" : "zone.too-close",
                        "name", z.name(), "other", close.isEmpty() ? z.name() : close.get(0).name(), "gap", gap);
                return;
            }
            zones.add(z);
            lang.send(sender, "zone.added", "name", z.name(), "radius", z.radius(), "x", z.x(), "z", z.z());
            return;
        }
        if (args.length >= 2 && Words.is(args[1], Words.CANCEL)) {
            if (sender instanceof Player p) editor.take(p);
            lang.send(sender, "zone.cancelled");
            return;
        }
        if (args.length >= 2 && Words.is(args[1], Words.SHOW)) {
            if (!(sender instanceof Player p)) return;
            List<ZoneManager.Zone> show;
            if (args.length >= 3) {
                ZoneManager.Zone z = zones.get(args[2]);
                if (z == null) {
                    lang.send(sender, "zone.not-found");
                    return;
                }
                show = List.of(z);
            } else {
                show = new ArrayList<>(zones.all());
            }
            editor.show(p, show, List.of());
            lang.send(sender, "zone.showing", "seconds", ZoneEditor.PREVIEW_SECONDS);
            return;
        }
        if (args.length >= 2 && Words.is(args[1], Words.REMOVE)) {
            if (args.length < 3) {
                lang.send(sender, "zone.usage-remove");
                return;
            }
            lang.send(sender, zones.remove(args[2]) ? "zone.removed" : "zone.not-found");
            return;
        }
        var all = zones.all();
        if (all.isEmpty()) {
            lang.send(sender, "zone.none");
            return;
        }
        lang.send(sender, "zone.header");
        for (ZoneManager.Zone z : all) {
            lang.line(sender, "zone.entry", "name", z.name(), "world", z.world(), "x", z.x(), "z", z.z(), "radius", z.radius());
        }
    }

    // ------------------------------------------------------------ tab

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        String code = plugin.lang().code(sender);
        boolean admin = sender.hasPermission("pluginmatica.admin");
        if (args.length == 1) {
            List<String> opts = new ArrayList<>();
            for (Sub s : Sub.values()) {
                if (!s.admin || admin) opts.add(s.name(code));
            }
            return filter(opts.stream(), args[0]);
        }
        Sub sub = Sub.parse(args[0]);
        if (sub == null) return List.of();
        String a = args[args.length - 1];
        if (args.length == 2) {
            return switch (sub) {
                case SELECT -> filter(plugin.registry().names().stream(), a);
                case ROTATE -> filter(Stream.of(Words.of(Words.RIGHT, code), Words.of(Words.LEFT, code)), a);
                case LOAD -> filter(Stream.of(Words.of(Words.HERE, code)), a);
                case BUILD -> filter(Stream.of(Words.of(Words.FULL, code), Words.of(Words.LAYER, code),
                        Words.of(Words.HERE, code), Words.of(Words.OFF, code), Words.of(Words.RESUME, code)), a);
                case LAYER -> filter(Stream.of(Words.of(Words.UP, code), Words.of(Words.DOWN, code)), a);
                case LANGUAGE -> filter(Stream.of("pt", "en"), a);
                case ZONE -> admin ? filter(Stream.of(Words.of(Words.ADD, code), Words.of(Words.CONFIRM, code),
                        Words.of(Words.CANCEL, code), Words.of(Words.SHOW, code), Words.of(Words.REMOVE, code),
                        Words.of(Words.LIST, code)), a) : List.of();
                default -> List.of();
            };
        }
        if (args.length == 3 && sub == Sub.BUILD) {
            return filter(Stream.of(Words.of(Words.FULL, code), Words.of(Words.LAYER, code), Words.of(Words.HERE, code)), a);
        }
        if (args.length == 3 && sub == Sub.ZONE && admin && (Words.is(args[1], Words.REMOVE) || Words.is(args[1], Words.SHOW))) {
            return filter(plugin.zones().all().stream().map(ZoneManager.Zone::name), a);
        }
        return List.of();
    }

    private static List<String> filter(Stream<String> options, String prefix) {
        String p = prefix.toLowerCase(Locale.ROOT);
        return options.filter(o -> o.toLowerCase(Locale.ROOT).startsWith(p)).toList();
    }
}
