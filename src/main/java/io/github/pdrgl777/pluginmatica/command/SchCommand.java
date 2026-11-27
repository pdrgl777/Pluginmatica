package io.github.pdrgl777.pluginmatica.command;

import io.github.pdrgl777.pluginmatica.PluginmaticaPlugin;
import io.github.pdrgl777.pluginmatica.paste.PasteSession;
import io.github.pdrgl777.pluginmatica.player.PlayerActions;
import io.github.pdrgl777.pluginmatica.schematic.Schematic;
import io.github.pdrgl777.pluginmatica.util.Msg;
import io.github.pdrgl777.pluginmatica.zone.ZoneManager;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

public final class SchCommand implements TabExecutor {
    private static final List<String> SUBS = List.of("help", "list", "select", "place", "rotate", "mirror", "undo", "info");
    private static final List<String> ADMIN_SUBS = List.of("reload", "zone", "restoreall");

    private final PluginmaticaPlugin plugin;

    public SchCommand(PluginmaticaPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String sub = args.length == 0 ? "help" : args[0].toLowerCase(Locale.ROOT);
        if (ADMIN_SUBS.contains(sub)) {
            if (!sender.hasPermission("pluginmatica.admin")) {
                Msg.send(sender, "<red>Sem permissão.</red>");
                return true;
            }
            switch (sub) {
                case "reload" -> reload(sender);
                case "zone" -> zone(sender, args);
                case "restoreall" -> {
                    int n = plugin.sessions().restoreAll("restoreall por " + sender.getName());
                    Msg.send(sender, "<green>" + n + " schematic(s) removida(s).</green>");
                }
                default -> { }
            }
            return true;
        }
        if (!(sender instanceof Player p)) {
            Msg.send(sender, "Esse comando é só pra jogadores.");
            return true;
        }
        if (!p.hasPermission("pluginmatica.use")) {
            Msg.send(p, "<red>Sem permissão.</red>");
            return true;
        }
        PlayerActions actions = plugin.actions();
        switch (sub) {
            case "list" -> list(p);
            case "select" -> select(p, args);
            case "place" -> {
                if (args.length >= 2 && (args[1].equalsIgnoreCase("aqui") || args[1].equalsIgnoreCase("here"))) {
                    Block target = p.getTargetBlockExact(plugin.cfg().placeHereRange());
                    if (target == null) {
                        Msg.send(p, "Olhe pra um bloco (até " + plugin.cfg().placeHereRange() + " blocos de distância).");
                    } else {
                        actions.paste(p, target.getRelative(org.bukkit.block.BlockFace.UP));
                    }
                } else {
                    actions.giveTool(p);
                }
            }
            case "rotate" -> {
                boolean left = args.length >= 2 && (args[1].equalsIgnoreCase("esquerda") || args[1].equalsIgnoreCase("left"));
                PlayerActions.Selection sel = actions.selection(p);
                sel.setTransform(sel.transform().rotated(left ? -1 : 1));
                Msg.send(p, "Rotação: <yellow>" + sel.transform().degrees() + "°</yellow>");
                actions.refresh(p);
            }
            case "mirror" -> {
                PlayerActions.Selection sel = actions.selection(p);
                sel.setTransform(sel.transform().mirrored());
                Msg.send(p, "Espelhada: <yellow>" + (sel.transform().mirror() ? "sim" : "não") + "</yellow>");
                actions.refresh(p);
            }
            case "undo" -> actions.undo(p);
            case "info" -> info(p);
            default -> help(p);
        }
        return true;
    }

    private void help(CommandSender s) {
        Msg.raw(s, "<gold><bold>Pluginmatica</bold></gold> <gray>— schematics temporárias</gray>");
        Msg.raw(s, "<yellow>/sch list</yellow> <gray>lista as schematics</gray>");
        Msg.raw(s, "<yellow>/sch select <nome></yellow> <gray>escolhe uma</gray>");
        Msg.raw(s, "<yellow>/sch place</yellow> <gray>dá o item; clique num bloco pra colocar</gray>");
        Msg.raw(s, "<yellow>/sch place aqui</yellow> <gray>coloca em cima do bloco que você está olhando</gray>");
        Msg.raw(s, "<yellow>/sch rotate [direita|esquerda]</yellow> <gray>gira 90°</gray>");
        Msg.raw(s, "<yellow>/sch mirror</yellow> <gray>espelha</gray>");
        Msg.raw(s, "<yellow>/sch undo</yellow> <gray>remove e volta tudo como era</gray>");
        Msg.raw(s, "<yellow>/sch info</yellow> <gray>de quem é a schematic que você está olhando</gray>");
        if (s.hasPermission("pluginmatica.admin")) {
            Msg.raw(s, "<red>/sch reload</red> <gray>recarrega config e schematics</gray>");
            Msg.raw(s, "<red>/sch zone add <nome> <raio> | remove <nome> | list</red> <gray>zonas proibidas</gray>");
            Msg.raw(s, "<red>/sch restoreall</red> <gray>remove todas as schematics colocadas</gray>");
        }
    }

    private void list(Player p) {
        var names = plugin.registry().names();
        if (names.isEmpty()) {
            Msg.send(p, "Nenhuma schematic na pasta ainda.");
            return;
        }
        Msg.send(p, "Schematics (" + names.size() + ") <gray>— clique pra selecionar</gray>:");
        String selected = plugin.actions().selection(p).schematic();
        for (String name : names) {
            Schematic s = plugin.registry().get(name);
            String mark = name.equals(selected) ? "<green>▶ </green>" : "<gray>- </gray>";
            Msg.raw(p, mark + "<click:run_command:'/sch select " + name + "'><hover:show_text:'Selecionar " + name
                    + "'><yellow>" + name + "</yellow></hover></click> <gray>" + s.dimensions() + ", " + s.nonAir() + " blocos</gray>");
        }
    }

    private void select(Player p, String[] args) {
        if (args.length < 2) {
            Msg.send(p, "Use <yellow>/sch select <nome></yellow>.");
            return;
        }
        Schematic s = plugin.registry().get(args[1]);
        if (s == null) {
            Msg.send(p, "<red>Não existe schematic com esse nome.</red> Veja <yellow>/sch list</yellow>.");
            return;
        }
        plugin.actions().selection(p).setSchematic(s.name());
        Msg.send(p, "Selecionada: <yellow>" + s.name() + "</yellow> <gray>(" + s.dimensions() + ", " + s.nonAir()
                + " blocos)</gray>. Agora use <yellow>/sch place</yellow>.");
    }

    private void info(Player p) {
        Block target = p.getTargetBlockExact(10);
        PasteSession s = target == null ? null : plugin.sessions().sessionAt(target);
        if (s != null) {
            long min = (System.currentTimeMillis() - s.createdAt()) / 60_000;
            Msg.send(p, "Schematic <yellow>" + Msg.esc(s.schematic()) + "</yellow> de <yellow>" + Msg.esc(s.ownerName())
                    + "</yellow>, " + s.size() + " blocos, colocada há " + min + " min.");
            return;
        }
        PlayerActions.Selection sel = plugin.actions().selection(p);
        PasteSession own = plugin.sessions().sessionOf(p.getUniqueId());
        Msg.send(p, "Selecionada: <yellow>" + (sel.schematic() == null ? "nenhuma" : sel.schematic()) + "</yellow>, rotação "
                + sel.transform().degrees() + "°" + (sel.transform().mirror() ? ", espelhada" : "")
                + (own == null ? ". Nada colocado." : ". Colocada em " + own.anchorX() + " " + own.anchorY() + " " + own.anchorZ() + "."));
    }

    private void reload(CommandSender sender) {
        plugin.reloadSettings();
        plugin.registry().loadAll(n -> Msg.send(sender, "<green>Recarregado: " + n + " schematic(s).</green>"));
    }

    private void zone(CommandSender sender, String[] args) {
        String action = args.length >= 2 ? args[1].toLowerCase(Locale.ROOT) : "list";
        ZoneManager zones = plugin.zones();
        switch (action) {
            case "add" -> {
                if (!(sender instanceof Player p) || args.length < 4) {
                    Msg.send(sender, "Use <yellow>/sch zone add <nome> <raio></yellow> parado no centro da zona.");
                    return;
                }
                int radius;
                try {
                    radius = Integer.parseInt(args[3]);
                } catch (NumberFormatException e) {
                    Msg.send(sender, "<red>Raio inválido.</red>");
                    return;
                }
                if (radius < 1 || radius > 10_000) {
                    Msg.send(sender, "<red>Raio tem que ser entre 1 e 10000.</red>");
                    return;
                }
                String name = ZoneManager.normalize(args[2]);
                Location l = p.getLocation();
                zones.add(new ZoneManager.Zone(name, l.getWorld().getName(), l.getBlockX(), l.getBlockZ(), radius));
                Msg.send(sender, "<green>Zona <yellow>" + name + "</yellow> criada: raio " + radius + " em volta de "
                        + l.getBlockX() + " " + l.getBlockZ() + " (todas as alturas).</green>");
            }
            case "remove" -> {
                if (args.length < 3) {
                    Msg.send(sender, "Use <yellow>/sch zone remove <nome></yellow>.");
                    return;
                }
                Msg.send(sender, zones.remove(args[2]) ? "<green>Zona removida.</green>" : "<red>Zona não encontrada.</red>");
            }
            default -> {
                var all = zones.all();
                if (all.isEmpty()) {
                    Msg.send(sender, "Nenhuma zona proibida.");
                    return;
                }
                Msg.send(sender, "Zonas proibidas:");
                for (ZoneManager.Zone z : all) {
                    Msg.raw(sender, "<gray>-</gray> <yellow>" + z.name() + "</yellow> <gray>" + z.world() + " "
                            + z.x() + " " + z.z() + ", raio " + z.radius() + "</gray>");
                }
            }
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            List<String> opts = new ArrayList<>(SUBS);
            if (sender.hasPermission("pluginmatica.admin")) opts.addAll(ADMIN_SUBS);
            return filter(opts.stream(), args[0]);
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        if (args.length == 2) {
            return switch (sub) {
                case "select" -> filter(plugin.registry().names().stream(), args[1]);
                case "rotate" -> filter(Stream.of("direita", "esquerda"), args[1]);
                case "place" -> filter(Stream.of("aqui"), args[1]);
                case "zone" -> sender.hasPermission("pluginmatica.admin")
                        ? filter(Stream.of("add", "remove", "list"), args[1]) : List.of();
                default -> List.of();
            };
        }
        if (args.length == 3 && sub.equals("zone") && args[1].equalsIgnoreCase("remove")
                && sender.hasPermission("pluginmatica.admin")) {
            return filter(plugin.zones().all().stream().map(ZoneManager.Zone::name), args[2]);
        }
        return List.of();
    }

    private static List<String> filter(Stream<String> options, String prefix) {
        String p = prefix.toLowerCase(Locale.ROOT);
        return options.filter(o -> o.toLowerCase(Locale.ROOT).startsWith(p)).toList();
    }
}
