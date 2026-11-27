package io.github.pdrgl777.pluginmatica.player;

import io.github.pdrgl777.pluginmatica.PluginmaticaPlugin;
import io.github.pdrgl777.pluginmatica.paste.PasteSession;
import io.github.pdrgl777.pluginmatica.paste.SessionManager;
import io.github.pdrgl777.pluginmatica.paste.Transform;
import io.github.pdrgl777.pluginmatica.schematic.Schematic;
import io.github.pdrgl777.pluginmatica.util.Msg;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

/** Seleção de cada jogador (schematic + rotação + espelho) e as ações que comandos e o item usam. */
public final class PlayerActions {
    public static final class Selection {
        String schematic;
        Transform transform = Transform.NONE;

        public String schematic() { return schematic; }
        public Transform transform() { return transform; }
        public void setSchematic(String name) { schematic = name; }
        public void setTransform(Transform t) { transform = t; }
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

    public void forget(UUID player) {
        selections.remove(player);
    }

    // ------------------------------------------------------------ item de colocar

    public ItemStack createTool() {
        ItemStack item = new ItemStack(Material.BLAZE_ROD);
        item.editMeta(meta -> {
            meta.displayName(Msg.parse("<!italic><gold>Colocar Schematic</gold>"));
            meta.lore(java.util.List.of(
                    Msg.parse("<!italic><gray>Clique direito num bloco pra colocar</gray>"),
                    Msg.parse("<!italic><gray>a schematic selecionada ali.</gray>")));
            meta.getPersistentDataContainer().set(toolKey, PersistentDataType.BYTE, (byte) 1);
        });
        return item;
    }

    public boolean isTool(ItemStack item) {
        return item != null && item.getType() == Material.BLAZE_ROD && item.hasItemMeta()
                && item.getItemMeta().getPersistentDataContainer().has(toolKey, PersistentDataType.BYTE);
    }

    public void giveTool(Player p) {
        for (ItemStack it : p.getInventory().getContents()) {
            if (isTool(it)) {
                Msg.send(p, "Você já tem o item. Clique direito num bloco com ele.");
                return;
            }
        }
        if (!p.getInventory().addItem(createTool()).isEmpty()) {
            Msg.send(p, "<yellow>Inventário cheio.</yellow> Olhe pro bloco e use <yellow>/sch place aqui</yellow>.");
            return;
        }
        Msg.send(p, "Pronto! Clique direito num bloco com o <gold>Colocar Schematic</gold>. "
                + "Ou use <yellow>/sch place aqui</yellow> olhando pro bloco.");
    }

    // ------------------------------------------------------------ colar / mover / desfazer

    /** Cola a schematic selecionada com o centro da base no bloco anchor. Se já tinha uma, ela é movida. */
    public void paste(Player p, Block anchor) {
        Selection sel = selection(p);
        if (sel.schematic == null) {
            Msg.send(p, "Escolha uma schematic primeiro: <yellow>/sch list</yellow> e <yellow>/sch select <nome></yellow>.");
            return;
        }
        Schematic s = plugin.registry().get(sel.schematic);
        if (s == null) {
            Msg.send(p, "<red>A schematic <yellow>" + Msg.esc(sel.schematic) + "</yellow> não existe mais.</red>");
            return;
        }
        SessionManager sessions = plugin.sessions();
        String cooldown = sessions.cooldownMessage(p);
        if (cooldown != null) {
            // Checado antes de remover a antiga, pra não sumir com ela à toa.
            Msg.send(p, "<red>" + cooldown + "</red>");
            return;
        }
        PasteSession old = sessions.sessionOf(p.getUniqueId());
        if (old != null) sessions.restore(old, "movida pelo dono");

        SessionManager.PasteResult r = sessions.paste(p, s, sel.transform, anchor);
        if (r.error() != null) {
            Msg.send(p, "<red>" + r.error() + "</red>");
            if (old != null) Msg.send(p, "<gray>A schematic anterior foi removida.</gray>");
            return;
        }
        StringBuilder sb = new StringBuilder("Colocando <yellow>" + r.placed() + "</yellow> blocos de <yellow>"
                + Msg.esc(s.name()) + "</yellow> (" + sel.transform.degrees() + "°"
                + (sel.transform.mirror() ? ", espelhada" : "") + ").");
        if (r.alreadyBuilt() > 0) sb.append(" <green>").append(r.alreadyBuilt()).append(" já estavam construídos.</green>");
        if (r.blocked() > 0) sb.append(" <gold>").append(r.blocked()).append(" ficaram de fora porque o espaço estava ocupado.</gold>");
        Msg.send(p, sb.toString());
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
            Msg.send(p, "Você não tem nenhuma schematic colocada.");
            return;
        }
        plugin.sessions().restore(s, "undo");
        Msg.send(p, "<green>Schematic removida, tudo voltou ao que era antes.</green>");
    }
}
