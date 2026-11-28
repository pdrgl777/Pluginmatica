package io.github.pdrgl777.pluginmatica.listener;

import com.destroystokyo.paper.event.block.BlockDestroyEvent;
import io.github.pdrgl777.pluginmatica.paste.PasteSession;
import io.github.pdrgl777.pluginmatica.paste.SessionManager;
import io.github.pdrgl777.pluginmatica.lang.Lang;
import java.util.List;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Openable;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockBurnEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockFadeEvent;
import org.bukkit.event.block.BlockFertilizeEvent;
import org.bukkit.event.block.BlockFormEvent;
import org.bukkit.event.block.BlockFromToEvent;
import org.bukkit.event.block.BlockGrowEvent;
import org.bukkit.event.block.BlockIgniteEvent;
import org.bukkit.event.block.BlockMultiPlaceEvent;
import org.bukkit.event.block.BlockPhysicsEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.block.BlockSpreadEvent;
import org.bukkit.event.block.CauldronLevelChangeEvent;
import org.bukkit.event.block.LeavesDecayEvent;
import org.bukkit.event.block.MoistureChangeEvent;
import org.bukkit.event.block.SpongeAbsorbEvent;
import org.bukkit.event.block.TNTPrimeEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.EntityInteractEvent;
import org.bukkit.event.inventory.InventoryMoveItemEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerBucketFillEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.world.StructureGrowEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

/**
 * Deixa os blocos da schematic intocáveis: ninguém quebra, pega item, queima, explode, empurra
 * com pistão, faz crescer ou muda o estado. A única interação liberada é abrir/fechar
 * portas, alçapões e portões (pra ver o interior).
 */
public final class ProtectionListener implements Listener {
    private final SessionManager sessions;
    private final Lang lang;

    private final Plugin plugin;

    public ProtectionListener(Plugin plugin, SessionManager sessions, Lang lang) {
        this.plugin = plugin;
        this.sessions = sessions;
        this.lang = lang;
    }

    private boolean prot(Block b) {
        return b != null && sessions.isProtected(b);
    }

    private void warn(Player p, Block b) {
        PasteSession s = sessions.sessionAt(b);
        if (s != null) {
            lang.bar(p, "protect.bar", "owner", s.ownerName());
        }
    }

    /**
     * O cliente (principalmente Bedrock no celular) às vezes "quebra" o bloco na tela antes do servidor
     * responder; quando a quebra é cancelada, ele fica com um buraco fantasma. Reenvia o bloco real
     * (e os vizinhos) logo depois, e de novo um pouco mais tarde por segurança.
     */
    private void resync(Player p, Block b) {
        Runnable send = () -> {
            if (!p.isOnline()) return;
            p.sendBlockChange(b.getLocation(), b.getBlockData());
            for (BlockFace f : new BlockFace[] {BlockFace.UP, BlockFace.DOWN, BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST}) {
                Block n = b.getRelative(f);
                p.sendBlockChange(n.getLocation(), n.getBlockData());
            }
        };
        plugin.getServer().getScheduler().runTaskLater(plugin, send, 1L);
        plugin.getServer().getScheduler().runTaskLater(plugin, send, 6L);
    }

    // ------------------------------------------------------------ jogadores

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        if (prot(e.getBlock())) {
            e.setCancelled(true);
            warn(e.getPlayer(), e.getBlock());
            resync(e.getPlayer(), e.getBlock());
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        boolean hit = prot(e.getBlockPlaced());
        if (!hit && e instanceof BlockMultiPlaceEvent multi) {
            for (BlockState st : multi.getReplacedBlockStates()) {
                if (prot(st.getBlock())) {
                    hit = true;
                    break;
                }
            }
        }
        if (hit) {
            e.setCancelled(true);
            warn(e.getPlayer(), e.getBlockPlaced());
            resync(e.getPlayer(), e.getBlockPlaced());
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEvent e) {
        Block b = e.getClickedBlock();
        if (!prot(b)) return;
        if (e.getAction() == Action.PHYSICAL) {
            // Pisar em placa de pressão, plantação, fio de armadilha, ovo de tartaruga...
            e.setCancelled(true);
            return;
        }
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        if (isOpenableByHand(b.getBlockData())) return; // porta, alçapão, portão: liberado
        // Bloqueia usar o bloco (baú, botão, alavanca, bolo, cama, placa, vaso...).
        e.setUseInteractedBlock(Event.Result.DENY);
        // Item na mão: só deixa se for um bloco (pra conseguir construir encostado na schematic).
        // Balde, osso, enxada, machado, isqueiro etc. ficam bloqueados.
        ItemStack item = e.getItem();
        if (item == null || !item.getType().isBlock()) {
            e.setUseItemInHand(Event.Result.DENY);
        }
        warn(e.getPlayer(), b);
    }

    private static boolean isOpenableByHand(BlockData data) {
        Material m = data.getMaterial();
        return data instanceof Openable && m != Material.IRON_DOOR && m != Material.IRON_TRAPDOOR;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBucketFill(PlayerBucketFillEvent e) {
        if (prot(e.getBlock()) || prot(e.getBlockClicked())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBucketEmpty(PlayerBucketEmptyEvent e) {
        if (prot(e.getBlock()) || prot(e.getBlockClicked())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInventoryOpen(InventoryOpenEvent e) {
        Location loc = e.getInventory().getLocation();
        if (loc != null && loc.getWorld() != null && prot(loc.getBlock())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onHopper(InventoryMoveItemEvent e) {
        Location src = e.getSource().getLocation();
        Location dst = e.getDestination().getLocation();
        if ((src != null && src.getWorld() != null && prot(src.getBlock()))
                || (dst != null && dst.getWorld() != null && prot(dst.getBlock()))) {
            e.setCancelled(true);
        }
    }

    // ------------------------------------------------------------ mundo / física

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPhysics(BlockPhysicsEvent e) {
        Block b = e.getBlock();
        PasteSession s = sessions.sessionAt(b);
        if (s == null) return;
        // Atualização vinda de outro bloco da MESMA schematic (ex.: a outra metade da porta) é liberada.
        if (sessions.sessionAt(e.getSourceBlock()) == s) return;
        e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDestroy(BlockDestroyEvent e) {
        if (prot(e.getBlock())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onFlow(BlockFromToEvent e) {
        if (prot(e.getBlock()) || prot(e.getToBlock())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPistonExtend(BlockPistonExtendEvent e) {
        BlockFace dir = e.getDirection();
        if (prot(e.getBlock().getRelative(dir))) {
            e.setCancelled(true);
            return;
        }
        for (Block b : e.getBlocks()) {
            if (prot(b) || prot(b.getRelative(dir))) {
                e.setCancelled(true);
                return;
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPistonRetract(BlockPistonRetractEvent e) {
        for (Block b : e.getBlocks()) {
            if (prot(b) || prot(b.getRelative(e.getDirection()))) {
                e.setCancelled(true);
                return;
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent e) {
        e.blockList().removeIf(this::prot);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent e) {
        e.blockList().removeIf(this::prot);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBurn(BlockBurnEvent e) {
        if (prot(e.getBlock())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onIgnite(BlockIgniteEvent e) {
        if (prot(e.getBlock()) || prot(e.getIgnitingBlock())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onTnt(TNTPrimeEvent e) {
        if (prot(e.getBlock())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onFade(BlockFadeEvent e) {
        // Também protege o bloco de BAIXO: grama/micélio/podzol/nylium coberto vira terra/netherrack,
        // e plantação/caminho coberto vira terra. O terreno tem que ficar exatamente como era.
        if (prot(e.getBlock()) || prot(e.getBlock().getRelative(BlockFace.UP))) e.setCancelled(true);
    }

    // Nada pode nascer DA schematic pra fora: vinha de glow berry/chorando/retorcida, kelp, bambu, cana,
    // cacto, abóbora/melancia, vinha comum, cogumelo, broto de ametista, neve em cima... Senão, ao
    // descarregar, esse bloco novo (que não é da schematic) fica flutuando no mundo.

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onForm(BlockFormEvent e) {
        Block b = e.getBlock();
        if (prot(b) || prot(b.getRelative(BlockFace.DOWN))) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSpread(BlockSpreadEvent e) {
        if (prot(e.getBlock()) || prot(e.getSource())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onGrow(BlockGrowEvent e) {
        if (prot(e.getBlock()) || touchesProtected(e.getBlock())) e.setCancelled(true);
    }

    private boolean touchesProtected(Block b) {
        for (BlockFace f : new BlockFace[] {BlockFace.UP, BlockFace.DOWN, BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST}) {
            if (prot(b.getRelative(f))) return true;
        }
        return false;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDecay(LeavesDecayEvent e) {
        if (prot(e.getBlock())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onMoisture(MoistureChangeEvent e) {
        if (prot(e.getBlock())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onCauldron(CauldronLevelChangeEvent e) {
        if (prot(e.getBlock())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onFertilize(BlockFertilizeEvent e) {
        if (prot(e.getBlock()) || anyProtected(e.getBlocks())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onStructureGrow(StructureGrowEvent e) {
        if (prot(e.getLocation().getBlock())) {
            e.setCancelled(true);
            return;
        }
        e.getBlocks().removeIf(st -> prot(st.getBlock()));
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSponge(SpongeAbsorbEvent e) {
        e.getBlocks().removeIf(st -> prot(st.getBlock()));
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityChangeBlock(EntityChangeBlockEvent e) {
        // Enderman, wither, areia caindo, ovelha comendo grama, machado/enxada, flecha em vaso...
        if (prot(e.getBlock())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityInteract(EntityInteractEvent e) {
        // Mob pisando em plantação/placa de pressão.
        if (prot(e.getBlock())) e.setCancelled(true);
    }

    private boolean anyProtected(List<BlockState> states) {
        for (BlockState st : states) {
            if (prot(st.getBlock())) return true;
        }
        return false;
    }
}
