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
        int buildMaxParticles,
        int ghostMax,
        float ghostScale,
        boolean ghostGlow,
        org.bukkit.Color ghostGlowColor,
        int bedrockRadius,
        int bedrockRefreshTicks,
        int bedrockMaxParticles,
        boolean bedrockGhosts,
        int bedrockMaxGhosts,
        float bedrockGhostScale,
        int zoneMinGap,
        int zoneMaxSize,
        int zoneMinSize,
        int zoneMaxPerPlayer,
        boolean playerZones,
        boolean reservedBlocksSchematics,
        long downloadMaxBytes,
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
                Math.max(10, c.getInt("build.max-particles", 500)),
                Math.max(10, c.getInt("build.java.max-ghost-blocks", 1500)),
                (float) Math.max(0.1, Math.min(1.0, c.getDouble("build.java.ghost-scale", 0.5))),
                c.getBoolean("build.java.ghost-glow", true),
                parseColor(c.getString("build.java.ghost-glow-color", "#4FC3FF"), log),
                Math.max(4, c.getInt("build.bedrock.radius", 12)),
                roundTo5(c.getInt("build.bedrock.refresh-ticks", 20)),
                Math.max(10, c.getInt("build.bedrock.max-particles", 150)),
                c.getBoolean("build.bedrock.textured-ghosts", true),
                Math.max(10, c.getInt("build.bedrock.max-ghost-blocks", 200)),
                (float) Math.max(0.1, Math.min(1.0, c.getDouble("build.bedrock.ghost-scale", 0.7))),
                Math.max(0, c.getInt("zones.min-gap", 70)),
                Math.max(1, c.getInt("zones.max-size", 1000)),
                Math.max(1, c.getInt("zones.min-size", 16)),
                Math.max(0, c.getInt("zones.max-per-player", 1)),
                c.getBoolean("zones.player-zones", true),
                c.getBoolean("zones.reserved-blocks-schematics", true),
                Math.max(1, c.getLong("download.max-size-mb", 10)) * 1024L * 1024L,
                blacklist);
    }

    private static org.bukkit.Color parseColor(String hex, Logger log) {
        try {
            return org.bukkit.Color.fromRGB(Integer.parseInt(hex.replace("#", "").trim(), 16) & 0xFFFFFF);
        } catch (NumberFormatException | NullPointerException e) {
            log.warning("Cor inválida em build.java.ghost-glow-color: " + hex + " (use algo como #4FC3FF)");
            return org.bukkit.Color.fromRGB(0x4FC3FF);
        }
    }

    /** O loop do modo construir roda a cada 5 ticks, então os intervalos são múltiplos de 5. */
    private static int roundTo5(int ticks) {
        return Math.max(5, (ticks + 4) / 5 * 5);
    }
}
