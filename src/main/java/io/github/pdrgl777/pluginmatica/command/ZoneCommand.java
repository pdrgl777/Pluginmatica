package io.github.pdrgl777.pluginmatica.command;

import io.github.pdrgl777.pluginmatica.PluginConfig;
import io.github.pdrgl777.pluginmatica.PluginmaticaPlugin;
import io.github.pdrgl777.pluginmatica.lang.Lang;
import io.github.pdrgl777.pluginmatica.zone.ZoneEditor;
import io.github.pdrgl777.pluginmatica.zone.ZoneManager;
import io.github.pdrgl777.pluginmatica.zone.ZoneManager.Kind;
import io.github.pdrgl777.pluginmatica.zone.ZoneManager.Zone;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/**
 * /sch zona — zonas de reino (com dono e aliados) e áreas reservadas do admin.
 * Dentro da zona de um reino, só o dono e os aliados carregam schematic ou usam o modo construir.
 */
final class ZoneCommand {
    private record Err(String key, List<Zone> red, Object... args) {}

    private final PluginmaticaPlugin plugin;

    ZoneCommand(PluginmaticaPlugin plugin) {
        this.plugin = plugin;
    }

    void run(CommandSender sender, String[] args) {
        Lang lang = plugin.lang();
        ZoneManager zones = plugin.zones();
        boolean admin = sender.hasPermission("pluginmatica.admin");
        if (args.length < 2) {
            help(sender, admin);
            return;
        }
        String a = args[1];
        if (Words.is(a, Words.LIST)) {
            list(sender);
            return;
        }
        if (Words.is(a, Words.REMOVE)) {
            remove(sender, args, admin);
            return;
        }
        if (!(sender instanceof Player p)) {
            lang.send(sender, "cmd.players-only");
            return;
        }
        ZoneEditor editor = plugin.zoneEditor();
        if (Words.is(a, Words.POS1) || Words.is(a, Words.POS2)) {
            boolean first = Words.is(a, Words.POS1);
            editor.setPos(p, first, p.getLocation());
            Location l = editor.pos(p, first);
            lang.send(p, "zone.pos-set", "which", first ? 1 : 2, "x", l.getBlockX(), "y", l.getBlockY(), "z", l.getBlockZ());
            Zone preview = fromPositions(p, "?", Kind.CLAIM, false);
            if (preview != null) {
                editor.show(p, List.of(preview), List.of());
                lang.send(p, "zone.pos-both", "where", where(p, preview));
            }
        } else if (Words.is(a, Words.CREATE) || Words.is(a, Words.RESERVE)) {
            boolean reserve = Words.is(a, Words.RESERVE);
            if (reserve && !admin || !reserve && !p.hasPermission("pluginmatica.zone")) {
                lang.send(p, "cmd.no-permission");
                return;
            }
            if (!reserve && !admin && !plugin.cfg().playerZones()) {
                lang.send(p, "zone.player-zones-off");
                return;
            }
            if (args.length < 3) {
                lang.send(p, reserve ? "zone.usage-reserve" : "zone.usage-create");
                return;
            }
            Zone z = fromPositions(p, ZoneManager.normalize(args[2]), reserve ? Kind.RESERVED : Kind.CLAIM, true);
            if (z != null) propose(p, z, admin);
        } else if (Words.is(a, Words.ADD)) {
            // Formato antigo: área reservada redonda em volta de onde o admin está.
            if (!admin) {
                lang.send(p, "cmd.no-permission");
                return;
            }
            int radius;
            try {
                radius = Integer.parseInt(args.length >= 4 ? args[3] : "x");
            } catch (NumberFormatException e) {
                lang.send(p, "zone.usage-add");
                return;
            }
            if (radius < 1 || radius > 100_000) {
                lang.send(p, "zone.bad-radius");
                return;
            }
            Location l = p.getLocation();
            propose(p, Zone.circle(ZoneManager.normalize(args[2]), Kind.RESERVED, l.getWorld().getName(),
                    l.getBlockX(), l.getBlockZ(), radius, null, null), admin);
        } else if (Words.is(a, Words.CONFIRM)) {
            Zone z = editor.take(p);
            if (z == null) {
                lang.send(p, "zone.confirm-none");
                return;
            }
            Err err = validate(p, z, admin);
            if (err != null) {
                report(p, z, err);
                return;
            }
            zones.add(z);
            plugin.actionLog().log("zona " + z.name() + " (" + z.kind() + ") criada por " + p.getName());
            lang.send(p, "zone.added", "name", z.name(), "where", where(p, z));
            if (z.kind() == Kind.CLAIM) lang.send(p, "zone.added-hint");
        } else if (Words.is(a, Words.CANCEL)) {
            editor.take(p);
            lang.send(p, "zone.cancelled");
        } else if (Words.is(a, Words.SHOW)) {
            List<Zone> show = new ArrayList<>();
            if (args.length >= 3) {
                Zone z = zones.get(args[2]);
                if (z == null) {
                    lang.send(p, "zone.not-found");
                    return;
                }
                show.add(z);
            } else {
                for (Zone z : zones.all()) {
                    if (z.world().equals(p.getWorld().getName())) show.add(z);
                }
            }
            editor.show(p, show, List.of());
            lang.send(p, "zone.showing", "seconds", ZoneEditor.PREVIEW_SECONDS);
        } else if (Words.is(a, Words.INFO)) {
            Location l = p.getLocation();
            Zone z = zones.at(l.getWorld().getName(), l.getBlockX(), l.getBlockZ());
            if (z == null) {
                lang.send(p, "zone.info-none");
                return;
            }
            lang.send(p, "zone.info", "name", z.name(), "kind", kind(p, z), "where", where(p, z),
                    "allies", z.allies().isEmpty() ? lang.raw(p, "word.none") : String.join(", ", z.allies().values()));
        } else if (Words.is(a, Words.ALLY)) {
            ally(p, args);
        } else {
            help(sender, admin);
        }
    }

    private void help(CommandSender s, boolean admin) {
        Lang lang = plugin.lang();
        for (String line : lang.rawList(s, "zone.help")) s.sendMessage(Lang.format(line));
        if (admin) {
            for (String line : lang.rawList(s, "zone.help-admin")) s.sendMessage(Lang.format(line));
        }
    }

    /** Caixa entre pos1 e pos2, ou null (com mensagem se "tell"). */
    private Zone fromPositions(Player p, String name, Kind kind, boolean tell) {
        ZoneEditor editor = plugin.zoneEditor();
        Location a = editor.pos(p, true), b = editor.pos(p, false);
        if (a == null || b == null) {
            if (tell) plugin.lang().send(p, "zone.pos-missing");
            return null;
        }
        if (!a.getWorld().equals(b.getWorld())) {
            if (tell) plugin.lang().send(p, "zone.pos-world");
            return null;
        }
        return Zone.box(name, kind, a.getWorld().getName(), a.getBlockX(), a.getBlockZ(), b.getBlockX(), b.getBlockZ(),
                kind == Kind.CLAIM ? p.getUniqueId() : null, kind == Kind.CLAIM ? p.getName() : null);
    }

    private void propose(Player p, Zone z, boolean admin) {
        Err err = validate(p, z, admin);
        if (err != null) {
            report(p, z, err);
            return;
        }
        plugin.zoneEditor().propose(p, z);
        plugin.lang().send(p, "zone.proposal", "name", z.name(), "kind", kind(p, z), "where", where(p, z),
                "seconds", ZoneEditor.PREVIEW_SECONDS);
    }

    private void report(Player p, Zone z, Err err) {
        if (!err.red().isEmpty()) plugin.zoneEditor().show(p, List.of(z), err.red());
        plugin.lang().send(p, err.key(), err.args());
    }

    private Err validate(Player p, Zone z, boolean admin) {
        PluginConfig cfg = plugin.cfg();
        ZoneManager zones = plugin.zones();
        if (zones.get(z.name()) != null) return new Err("zone.exists", List.of(), "name", z.name());
        if (z.kind() == Kind.CLAIM) {
            if (!admin && zones.ownedBy(p.getUniqueId()).size() >= cfg.zoneMaxPerPlayer()) {
                return new Err("zone.limit", List.of(), "max", cfg.zoneMaxPerPlayer());
            }
            if (z.sizeX() > cfg.zoneMaxSize() || z.sizeZ() > cfg.zoneMaxSize()) {
                return new Err("zone.too-big", List.of(), "max", cfg.zoneMaxSize(), "x", z.sizeX(), "z", z.sizeZ());
            }
            if (z.sizeX() < cfg.zoneMinSize() || z.sizeZ() < cfg.zoneMinSize()) {
                return new Err("zone.too-small", List.of(), "min", cfg.zoneMinSize(), "x", z.sizeX(), "z", z.sizeZ());
            }
            List<Zone> close = zones.tooClose(z, cfg.zoneMinGap());
            if (!close.isEmpty()) {
                return new Err("zone.too-close", close, "other", close.get(0).name(), "gap", cfg.zoneMinGap());
            }
        } else {
            List<Zone> overlap = zones.tooClose(z, 0);
            if (!overlap.isEmpty()) return new Err("zone.overlap", overlap, "other", overlap.get(0).name());
        }
        return null;
    }

    private void remove(CommandSender sender, String[] args, boolean admin) {
        Lang lang = plugin.lang();
        if (args.length < 3) {
            lang.send(sender, "zone.usage-remove");
            return;
        }
        Zone z = plugin.zones().get(args[2]);
        if (z == null) {
            lang.send(sender, "zone.not-found");
            return;
        }
        boolean owner = sender instanceof Player p && z.kind() == Kind.CLAIM && p.getUniqueId().equals(z.owner());
        if (!admin && !owner) {
            lang.send(sender, "zone.not-owner");
            return;
        }
        plugin.zones().remove(z.name());
        plugin.actionLog().log("zona " + z.name() + " removida por " + sender.getName());
        lang.send(sender, "zone.removed");
    }

    private void list(CommandSender sender) {
        Lang lang = plugin.lang();
        var all = plugin.zones().all();
        if (all.isEmpty()) {
            lang.send(sender, "zone.none");
            return;
        }
        lang.send(sender, "zone.header");
        for (Zone z : all) {
            lang.line(sender, "zone.entry", "name", z.name(), "kind", kind(sender, z), "world", z.world(), "where", where(sender, z));
        }
    }

    private void ally(Player p, String[] args) {
        Lang lang = plugin.lang();
        ZoneManager zones = plugin.zones();
        List<Zone> owned = zones.ownedBy(p.getUniqueId());
        if (owned.isEmpty()) {
            lang.send(p, "zone.no-zone");
            return;
        }
        boolean add = args.length >= 4 && Words.is(args[2], Words.ADD);
        boolean rem = args.length >= 4 && Words.is(args[2], Words.REMOVE);
        if (!add && !rem) {
            // lista
            Map<UUID, String> allies = owned.get(0).allies();
            lang.send(p, "zone.ally-list", "allies", allies.isEmpty() ? lang.raw(p, "word.none") : String.join(", ", allies.values()));
            lang.send(p, "zone.ally-usage");
            return;
        }
        String name = args[3];
        OfflinePlayer target = Bukkit.getPlayerExact(name);
        if (target == null) target = Bukkit.getOfflinePlayerIfCached(name);
        if (target == null || target.getName() == null) {
            lang.send(p, "zone.ally-not-found", "player", name);
            return;
        }
        if (target.getUniqueId().equals(p.getUniqueId())) {
            lang.send(p, "zone.ally-self");
            return;
        }
        for (Zone z : owned) {
            if (add) z.allies().put(target.getUniqueId(), target.getName());
            else z.allies().remove(target.getUniqueId());
        }
        zones.save();
        lang.send(p, add ? "zone.ally-added" : "zone.ally-removed", "player", target.getName());
    }

    private Component kind(CommandSender to, Zone z) {
        return z.kind() == Kind.CLAIM
                ? plugin.lang().get(to, "zone.kind-claim", "owner", String.valueOf(z.ownerName()))
                : plugin.lang().get(to, "zone.kind-reserved");
    }

    private Component where(CommandSender to, Zone z) {
        return z.isBox()
                ? plugin.lang().get(to, "zone.where-box", "x1", z.minX(), "z1", z.minZ(), "x2", z.maxX(), "z2", z.maxZ(),
                        "sx", z.sizeX(), "sz", z.sizeZ())
                : plugin.lang().get(to, "zone.where-circle", "x", z.centerX(), "z", z.centerZ(), "radius", z.radius());
    }

    // ------------------------------------------------------------ tab

    List<String> tab(CommandSender sender, String[] args, String code) {
        boolean admin = sender.hasPermission("pluginmatica.admin");
        if (args.length == 2) {
            List<String> opts = new ArrayList<>(List.of(Words.of(Words.POS1, code), Words.of(Words.POS2, code),
                    Words.of(Words.CREATE, code), Words.of(Words.CONFIRM, code), Words.of(Words.CANCEL, code),
                    Words.of(Words.ALLY, code), Words.of(Words.INFO, code), Words.of(Words.SHOW, code),
                    Words.of(Words.LIST, code), Words.of(Words.REMOVE, code)));
            if (admin) {
                opts.add(Words.of(Words.RESERVE, code));
                opts.add(Words.of(Words.ADD, code));
            }
            return SchCommand.filter(opts.stream(), args[1]);
        }
        if (args.length == 3 && (Words.is(args[1], Words.REMOVE) || Words.is(args[1], Words.SHOW))) {
            return SchCommand.filter(plugin.zones().all().stream().map(Zone::name), args[2]);
        }
        if (args.length == 3 && Words.is(args[1], Words.ALLY)) {
            return SchCommand.filter(Stream.of(Words.of(Words.ADD, code), Words.of(Words.REMOVE, code)), args[2]);
        }
        if (args.length == 4 && Words.is(args[1], Words.ALLY)) {
            return SchCommand.filter(Bukkit.getOnlinePlayers().stream().map(Player::getName), args[3]);
        }
        return List.of();
    }
}
