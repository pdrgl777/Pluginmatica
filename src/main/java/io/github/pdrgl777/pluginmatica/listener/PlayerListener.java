package io.github.pdrgl777.pluginmatica.listener;

import io.github.pdrgl777.pluginmatica.PluginmaticaPlugin;
import io.github.pdrgl777.pluginmatica.util.Msg;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.world.WorldLoadEvent;
import org.bukkit.inventory.EquipmentSlot;

/** Item de colocar, dono entrando/saindo e recuperação quando um mundo carrega. */
public final class PlayerListener implements Listener {
    private final PluginmaticaPlugin plugin;

    public PlayerListener(PluginmaticaPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onToolUse(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        if (!plugin.actions().isTool(e.getItem())) return;
        e.setCancelled(true);
        Player p = e.getPlayer();
        if (!p.hasPermission("pluginmatica.use")) return;
        if (e.getAction() == Action.RIGHT_CLICK_BLOCK && e.getClickedBlock() != null) {
            Block anchor = e.getClickedBlock().getRelative(e.getBlockFace());
            plugin.actions().paste(p, anchor);
        } else if (e.getAction() == Action.RIGHT_CLICK_AIR) {
            Msg.bar(p, "<yellow>Clique direito em um bloco pra colocar a schematic</yellow>");
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        plugin.sessions().ownerQuit(e.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        plugin.sessions().ownerJoined(e.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onWorldLoad(WorldLoadEvent e) {
        plugin.sessions().recoverJournals();
    }
}
