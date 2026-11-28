package io.github.pdrgl777.pluginmatica.zone;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

/**
 * Criar zona em duas etapas: o admin propõe (a borda aparece em partículas) e depois confirma.
 * Também mostra zonas que já existem.
 */
public final class ZoneEditor {
    public static final int PREVIEW_SECONDS = 30;
    private static final long PENDING_MILLIS = 120_000;
    private static final Particle.DustOptions GREEN = new Particle.DustOptions(Color.fromRGB(60, 230, 90), 1.6f);
    private static final Particle.DustOptions RED = new Particle.DustOptions(Color.fromRGB(255, 50, 50), 1.6f);
    /** Só desenha a borda perto de quem está vendo (zonas grandes teriam milhares de pontos). */
    private static final double VIEW = 48;
    private static final int MAX_POINTS = 300;

    private record Pending(ZoneManager.Zone zone, long expires) {}

    private final Plugin plugin;
    private final Map<UUID, Pending> pending = new HashMap<>();
    private final Map<UUID, BukkitTask> previews = new HashMap<>();

    public ZoneEditor(Plugin plugin) {
        this.plugin = plugin;
    }

    public void propose(Player p, ZoneManager.Zone zone) {
        pending.put(p.getUniqueId(), new Pending(zone, System.currentTimeMillis() + PENDING_MILLIS));
        show(p, List.of(zone), List.of());
    }

    /** A zona proposta que ainda não expirou (e tira ela da fila), ou null. */
    public ZoneManager.Zone take(Player p) {
        Pending pd = pending.remove(p.getUniqueId());
        stopPreview(p);
        return pd == null || pd.expires() < System.currentTimeMillis() ? null : pd.zone();
    }

    /** Verde = zonas mostradas / propostas, vermelho = zonas no caminho. */
    public void show(Player p, Collection<ZoneManager.Zone> green, Collection<ZoneManager.Zone> red) {
        stopPreview(p);
        UUID id = p.getUniqueId();
        int[] left = {PREVIEW_SECONDS * 2};
        BukkitTask task = plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
            if (!p.isOnline() || left[0]-- <= 0) {
                stopPreview(p);
                return;
            }
            int[] budget = {MAX_POINTS};
            for (ZoneManager.Zone z : red) ring(p, z, RED, budget);
            for (ZoneManager.Zone z : green) ring(p, z, GREEN, budget);
        }, 0L, 10L);
        previews.put(id, task);
    }

    public void stopPreview(Player p) {
        BukkitTask t = previews.remove(p.getUniqueId());
        if (t != null) t.cancel();
    }

    public void forget(UUID player) {
        pending.remove(player);
        BukkitTask t = previews.remove(player);
        if (t != null) t.cancel();
    }

    /** Borda do cilindro, na altura dos pés e da cabeça de quem está olhando. */
    private static void ring(Player p, ZoneManager.Zone z, Particle.DustOptions color, int[] budget) {
        Location l = p.getLocation();
        if (!l.getWorld().getName().equals(z.world())) return;
        double cx = z.x() + 0.5, cz = z.z() + 0.5;
        int n = (int) Math.min(4000, Math.max(16, Math.ceil(2 * Math.PI * z.radius())));
        for (int i = 0; i < n && budget[0] > 0; i++) {
            double a = 2 * Math.PI * i / n;
            double x = cx + z.radius() * Math.cos(a);
            double zz = cz + z.radius() * Math.sin(a);
            double dx = x - l.getX(), dz = zz - l.getZ();
            if (dx * dx + dz * dz > VIEW * VIEW) continue;
            p.spawnParticle(Particle.DUST, x, l.getY() + 0.3, zz, 1, 0, 0, 0, 0, color);
            p.spawnParticle(Particle.DUST, x, l.getY() + 1.8, zz, 1, 0, 0, 0, 0, color);
            budget[0] -= 2;
        }
        // centro
        double dx = cx - l.getX(), dz = cz - l.getZ();
        if (dx * dx + dz * dz <= VIEW * VIEW) {
            for (double y = 0; y <= 3; y += 0.5) {
                p.spawnParticle(Particle.DUST, cx, l.getY() + y, cz, 1, 0, 0, 0, 0, color);
            }
        }
    }
}
