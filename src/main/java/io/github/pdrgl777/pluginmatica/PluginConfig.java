package io.github.pdrgl777.pluginmatica;

import java.util.EnumSet;
import java.util.Set;
import java.util.logging.Logger;
import org.bukkit.Material;
import org.bukkit.configuration.file.FileConfiguration;

public record PluginConfig(
        String language,
        int maxBlocks,
        long maxVolume,
        int maxGlobalSessions,
        long cooldownMillis,
        int blocksPerTick,
        double minPlayerDistance,
        int placeHereRange,
        long expireMillis,
        int buildRadius,
        int buildRefreshTicks,
        int buildMarkerTicks,
        int buildMaxParticles,
        Set<Material> blacklist) {

    public static PluginConfig from(FileConfiguration c, Logger log) {
        Set<Material> blacklist = EnumSet.noneOf(Material.class);
        for (String name : c.getStringList("blacklist")) {
            Material m = Material.matchMaterial(name);
            if (m == null) {
                log.warning("Material desconhecido na blacklist: " + name);
            } else {
                blacklist.add(m);
            }
        }
        return new PluginConfig(
                c.getString("default-language", "auto"),
                Math.max(1, c.getInt("limits.max-blocks", 20000)),
                Math.max(1, c.getLong("limits.max-volume", 2_000_000L)),
                Math.max(1, c.getInt("limits.max-global-sessions", 30)),
                Math.max(0, c.getLong("limits.cooldown-seconds", 3)) * 1000L,
                Math.max(1, c.getInt("limits.blocks-per-tick", 1500)),
                Math.max(0, c.getDouble("limits.min-player-distance", 6)),
                Math.max(1, c.getInt("limits.place-here-range", 20)),
                Math.max(1, c.getLong("expire-after-quit-minutes", 15)) * 60_000L,
                Math.max(4, c.getInt("build.radius", 32)),
                roundTo5(c.getInt("build.refresh-ticks", 10)),
                roundTo5(c.getInt("build.marker-refresh-ticks", 40)),
                Math.max(50, c.getInt("build.max-particles", 2000)),
                blacklist);
    }

    /** O loop do modo construir roda a cada 5 ticks, então os intervalos são múltiplos de 5. */
    private static int roundTo5(int ticks) {
        return Math.max(5, (ticks + 4) / 5 * 5);
    }
}
