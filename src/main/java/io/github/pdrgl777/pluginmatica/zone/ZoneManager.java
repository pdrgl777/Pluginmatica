package io.github.pdrgl777.pluginmatica.zone;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.logging.Logger;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

/**
 * Zonas onde ninguém pode colar schematic (capitórios, spawn, prisão...).
 * Cada zona é um cilindro: centro (x, z) + raio, em todas as alturas.
 */
public final class ZoneManager {
    public record Zone(String name, String world, int x, int z, int radius) {
        boolean intersects(String worldName, int minX, int minZ, int maxX, int maxZ) {
            if (!world.equals(worldName)) return false;
            long dx = Math.max(Math.max(minX - x, 0), x - maxX);
            long dz = Math.max(Math.max(minZ - z, 0), z - maxZ);
            return dx * dx + dz * dz <= (long) radius * radius;
        }
    }

    private final File file;
    private final Logger logger;
    private final Map<String, Zone> zones = new LinkedHashMap<>();

    public ZoneManager(File file, Logger logger) {
        this.file = file;
        this.logger = logger;
    }

    public void load() {
        zones.clear();
        YamlConfiguration yml = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection sec = yml.getConfigurationSection("zones");
        if (sec == null) return;
        for (String name : sec.getKeys(false)) {
            ConfigurationSection z = sec.getConfigurationSection(name);
            if (z == null) continue;
            zones.put(name, new Zone(name, z.getString("world", "world"), z.getInt("x"), z.getInt("z"), z.getInt("radius")));
        }
    }

    private void save() {
        YamlConfiguration yml = new YamlConfiguration();
        for (Zone z : zones.values()) {
            String p = "zones." + z.name() + ".";
            yml.set(p + "world", z.world());
            yml.set(p + "x", z.x());
            yml.set(p + "z", z.z());
            yml.set(p + "radius", z.radius());
        }
        try {
            yml.save(file);
        } catch (IOException e) {
            logger.severe("Não consegui salvar zones.yml: " + e.getMessage());
        }
    }

    public static String normalize(String name) {
        return name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_-]", "_");
    }

    public void add(Zone zone) {
        zones.put(zone.name(), zone);
        save();
    }

    public boolean remove(String name) {
        boolean removed = zones.remove(normalize(name)) != null;
        if (removed) save();
        return removed;
    }

    public Collection<Zone> all() {
        return new ArrayList<>(zones.values());
    }

    public Zone intersecting(String worldName, int minX, int minZ, int maxX, int maxZ) {
        for (Zone z : zones.values()) {
            if (z.intersects(worldName, minX, minZ, maxX, maxZ)) return z;
        }
        return null;
    }
}
