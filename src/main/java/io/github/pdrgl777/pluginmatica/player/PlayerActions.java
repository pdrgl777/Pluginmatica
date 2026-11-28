package io.github.pdrgl777.pluginmatica.player;

import io.github.pdrgl777.pluginmatica.PluginmaticaPlugin;
import io.github.pdrgl777.pluginmatica.lang.Lang;
import io.github.pdrgl777.pluginmatica.paste.PasteSession;
import io.github.pdrgl777.pluginmatica.paste.SessionManager;
import io.github.pdrgl777.pluginmatica.paste.Transform;
import io.github.pdrgl777.pluginmatica.schematic.Schematic;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

/** Seleção de cada jogador (schematic + rotação + espelho + último lugar) e as ações de colar. */
public final class PlayerActions {
    public static final class Selection {
        String schematic;
        Transform transform = Transform.NONE;
        UUID lastWorld;
        int lastX, lastY, lastZ;

        public String schematic() { return schematic; }
        public Transform transform() { return transform; }
        public void setSchematic(String name) { schematic = name; }
        public void setTransform(Transform t) { transform = t; }

        /** Último lugar onde ele colou/construiu, ou null. */
        public Block lastAnchor() {
            World w = lastWorld == null ? null : Bukkit.getWorld(lastWorld);
            return w == null ? null : w.getBlockAt(lastX, lastY, lastZ);
        }

        public void setLastAnchor(Block b) {
            lastWorld = b.getWorld().getUID();
            lastX = b.getX();
            lastY = b.getY();
            lastZ = b.getZ();
        }
    }

    private final PluginmaticaPlugin plugin;
    private final NamespacedKey toolKey;
    private final Map<UUID, Selection> selections = new HashMap<>();

    public PlayerActions(PluginmaticaPlugin plugin) {
        this.plugin = plugin;
        this.toolKey = new NamespacedKey(plugin, "place_tool");
    }

    public Selection selection(Player p) {
        return selections.computeIfAbsent(p.getUniqueId(), k -> new Selection());
    }

    // ------------------------------------------------------------ itens com marca

    public static ItemStack taggedItem(PluginmaticaPlugin plugin, Player p, Material type, NamespacedKey key,
                                       String nameKey, String loreKey) {
        Lang lang = plugin.lang();
        ItemStack item = new ItemStack(type);
        item.editMeta(meta -> {
            meta.displayName(Lang.format("<!italic>").append(lang.get(p, nameKey)));
            List<Component> lore = new ArrayList<>();
            for (String line : lang.rawList(p, loreKey)) lore.add(Lang.format("<!italic><gray>" + line));
            meta.lore(lore);
            meta.getPersistentDataContainer().set(key, PersistentDataType.BYTE, (byte) 1);
        });
        return item;
    }

    public static boolean hasTag(ItemStack item, NamespacedKey key) {
        return item != null && !item.getType().isAir() && item.hasItemMeta()
                && item.getItemMeta().getPersistentDataContainer().has(key, PersistentDataType.BYTE);
    }

    public boolean isTool(ItemStack item) {
        return hasTag(item, toolKey);
    }

    public void giveTool(Player p) {
        for (ItemStack it : p.getInventory().getContents()) {
            if (isTool(it)) {
                plugin.lang().send(p, "tool.already");
                return;
            }
        }
        ItemStack tool = taggedItem(plugin, p, Material.BLAZE_ROD, toolKey, "tool.name", "tool.lore");
        if (!p.getInventory().addItem(tool).isEmpty()) {
            plugin.lang().send(p, "tool.full");
            return;
        }
        plugin.lang().send(p, "tool.given");
    }

    // ------------------------------------------------------------ colar / mover / desfazer

    /** Cola a schematic selecionada com o canto no bloco anchor. Se já tinha uma, ela é movida. */
    public void paste(Player p, Block anchor) {
        Lang lang = plugin.lang();
        Selection sel = selection(p);
        if (sel.schematic == null) {
            lang.send(p, "select.first");
            return;
        }
        Schematic s = plugin.registry().get(sel.schematic);
        if (s == null) {
            lang.send(p, "select.missing", "name", sel.schematic);
            return;
        }
        if (plugin.build().isBuilding(p)) {
            // Colar de verdade e construir ao mesmo tempo não combina (os blocos colados contam como prontos).
            plugin.build().stop(p, false);
            lang.send(p, "build.stopped-for-paste");
        }
        SessionManager sessions = plugin.sessions();
        long cooldown = sessions.cooldownSeconds(p);
        if (cooldown > 0) {
            // Checado antes de remover a antiga, pra não sumir com ela à toa.
            lang.send(p, "paste.cooldown", "seconds", cooldown);
            return;
        }
        PasteSession old = sessions.sessionOf(p.getUniqueId());
        if (old != null) sessions.restore(old, "movida pelo dono");

        SessionManager.PasteResult r = sessions.paste(p, s, sel.transform, anchor);
        if (r.errorKey() != null) {
            lang.send(p, r.errorKey(), r.args());
            if (old != null) lang.send(p, "paste.previous-removed");
            return;
        }
        sel.setLastAnchor(anchor);
        String mirrored = sel.transform.mirror() ? lang.raw(p, "word.mirrored-suffix") : "";
        lang.send(p, "paste.started", "blocks", r.placed(), "name", s.name(),
                "degrees", sel.transform.degrees(), "mirrored", mirrored);
        if (r.alreadyBuilt() > 0) lang.send(p, "paste.already-built-count", "count", r.alreadyBuilt());
        if (r.blocked() > 0) lang.send(p, "paste.blocked-count", "count", r.blocked());
    }

    /** Depois de girar/espelhar: se tem uma colocada, recoloca no mesmo lugar com a nova orientação. */
    public void refresh(Player p) {
        PasteSession s = plugin.sessions().sessionOf(p.getUniqueId());
        if (s == null) return;
        World world = Bukkit.getWorld(s.worldId());
        if (world == null) return;
        paste(p, world.getBlockAt(s.anchorX(), s.anchorY(), s.anchorZ()));
    }

    public void undo(Player p) {
        PasteSession s = plugin.sessions().sessionOf(p.getUniqueId());
        if (s == null) {
            plugin.lang().send(p, "undo.none");
            return;
        }
        plugin.sessions().restore(s, "undo");
        plugin.lang().send(p, "undo.done");
    }
}
