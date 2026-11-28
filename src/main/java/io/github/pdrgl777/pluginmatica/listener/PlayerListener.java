package io.github.pdrgl777.pluginmatica.listener;

import io.github.pdrgl777.pluginmatica.PluginmaticaPlugin;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.world.WorldLoadEvent;
import org.bukkit.inventory.EquipmentSlot;

/** Itens (colocar / camada), dono entrando/saindo e recuperação quando um mundo carrega. */
public final class PlayerListener implements Listener {
    private final PluginmaticaPlugin plugin;

    public PlayerListener(PluginmaticaPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onToolUse(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        Player p = e.getPlayer();
        Action a = e.getAction();

        if (plugin.build().isLayerTool(e.getItem())) {
            e.setCancelled(true);
            if (a == Action.PHYSICAL) return;
            // Direito = sobe, esquerdo (ou agachado + direito) = desce.
            boolean down = a == Action.LEFT_CLICK_AIR || a == Action.LEFT_CLICK_BLOCK || p.isSneaking();
            plugin.build().changeLayer(p, down ? -1 : 1);
            return;
        }

        if (!plugin.actions().isTool(e.getItem())) return;
        e.setCancelled(true);
        if (!p.hasPermission("pluginmatica.use")) return;
        if (a == Action.RIGHT_CLICK_BLOCK && e.getClickedBlock() != null) {
            Block anchor = e.getClickedBlock().getRelative(e.getBlockFace());
            if (plugin.build().isBuilding(p)) {
                plugin.build().moveAnchor(p, anchor); // no modo construir o item só move os fantasmas
            } else {
                plugin.actions().paste(p, anchor);
            }
        } else if (a == Action.RIGHT_CLICK_AIR) {
            plugin.lang().bar(p, "tool.click-block");
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        plugin.sessions().ownerQuit(e.getPlayer().getUniqueId());
        plugin.build().forget(e.getPlayer().getUniqueId());
        plugin.zoneEditor().forget(e.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        plugin.sessions().ownerJoined(e.getPlayer().getUniqueId());
    }

    // O cliente do Bedrock perde as entidades dele nesses casos; os fantasmas são mandados de novo.
    @EventHandler(priority = EventPriority.MONITOR)
    public void onRespawn(PlayerRespawnEvent e) {
        plugin.build().resetBedrockGhosts(e.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onWorldChange(PlayerChangedWorldEvent e) {
        plugin.build().resetBedrockGhosts(e.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent e) {
        Location from = e.getFrom(), to = e.getTo();
        if (from.getWorld() == to.getWorld() && from.distanceSquared(to) < 64 * 64) return;
        plugin.build().resetBedrockGhosts(e.getPlayer());
    }

    @EventHandler
    public void onWorldLoad(WorldLoadEvent e) {
        plugin.sessions().recoverJournals();
    }
}
