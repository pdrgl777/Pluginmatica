package io.github.pdrgl777.pluginmatica.zone;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Logger;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

/**
 * Zonas, do fundo do mundo até o céu:
 * <ul>
 *   <li><b>reino</b> (CLAIM): de um jogador. Só ele e os aliados carregam schematic ou usam o modo construir lá;</li>
 *   <li><b>reservada</b> (RESERVED): do admin (spawn etc.). Ninguém pega zona ali, e por padrão ninguém
 *       carrega schematic.</li>
 * </ul>
 * Formato: caixa (dois cantos) ou círculo (centro + raio, o formato das zonas antigas).
 */
public final class ZoneManager {
    public enum Kind { CLAIM, RESERVED }

    public static final class Zone {
        private final String name;
        private final Kind kind;
        private final String world;
        private final int minX, minZ, maxX, maxZ;
        /** 0 = caixa; maior que 0 = círculo com centro (cx, cz). */
        private final int radius, cx, cz;
        private final UUID owner;
        private final String ownerName;
        private final Map<UUID, String> allies = new LinkedHashMap<>();

        private Zone(String name, Kind kind, String world, int minX, int minZ, int maxX, int maxZ,
                     int radius, int cx, int cz, UUID owner, String ownerName) {
            this.name = name;
            this.kind = kind;
            this.world = world;
            this.minX = minX;
            this.minZ = minZ;
            this.maxX = maxX;
            this.maxZ = maxZ;
            this.radius = radius;
            this.cx = cx;
            this.cz = cz;
            this.owner = owner;
            this.ownerName = ownerName;
        }

        /** Caixa entre dois cantos (qualquer ordem), em todas as alturas. */
        public static Zone box(String name, Kind kind, String world, int x1, int z1, int x2, int z2, UUID owner, String ownerName) {
            return new Zone(name, kind, world, Math.min(x1, x2), Math.min(z1, z2), Math.max(x1, x2), Math.max(z1, z2),
                    0, 0, 0, owner, ownerName);
        }

        public static Zone circle(String name, Kind kind, String world, int x, int z, int radius, UUID owner, String ownerName) {
            return new Zone(name, kind, world, x - radius, z - radius, x + radius, z + radius, radius, x, z, owner, ownerName);
        }

        public String name() { return name; }
        public Kind kind() { return kind; }
        public String world() { return world; }
        public int minX() { return minX; }
        public int minZ() { return minZ; }
        public int maxX() { return maxX; }
        public int maxZ() { return maxZ; }
        public int radius() { return radius; }
        public int centerX() { return radius > 0 ? cx : (minX + maxX) / 2; }
        public int centerZ() { return radius > 0 ? cz : (minZ + maxZ) / 2; }
        public boolean isBox() { return radius == 0; }
        public int sizeX() { return maxX - minX + 1; }
        public int sizeZ() { return maxZ - minZ + 1; }
        public UUID owner() { return owner; }
        public String ownerName() { return ownerName; }
        public Map<UUID, String> allies() { return allies; }

        public boolean isMember(UUID player) {
            return player.equals(owner) || allies.containsKey(player);
        }

        public boolean contains(String worldName, int x, int z) {
            if (!world.equals(worldName)) return false;
            if (isBox()) return x >= minX && x <= maxX && z >= minZ && z <= maxZ;
            long dx = x - cx, dz = z - cz;
            return dx * dx + dz * dz <= (long) radius * radius;
        }

        /** Algum bloco do retângulo (em blocos, inclusivo) fica dentro da zona? */
        public boolean intersects(String worldName, int x1, int z1, int x2, int z2) {
            if (!world.equals(worldName)) return false;
            if (isBox()) return x1 <= maxX && x2 >= minX && z1 <= maxZ && z2 >= minZ;
            long dx = Math.max(Math.max(x1 - cx, 0), cx - x2);
            long dz = Math.max(Math.max(z1 - cz, 0), cz - z2);
            return dx * dx + dz * dz <= (long) radius * radius;
        }

        /** Quantos blocos livres ficam entre as bordas das duas zonas (negativo = se encostam ou cruzam). */
        public double gapTo(Zone o) {
            if (!world.equals(o.world)) return Double.MAX_VALUE;
            if (isBox() && o.isBox()) {
                int dx = Math.max(o.minX - maxX, minX - o.maxX) - 1;
                int dz = Math.max(o.minZ - maxZ, minZ - o.maxZ) - 1;
                if (dx < 0 && dz < 0) return -1; // se cruzam
                return Math.hypot(Math.max(dx, 0), Math.max(dz, 0));
            }
            if (!isBox() && !o.isBox()) {
                return Math.hypot(cx - o.cx, cz - o.cz) - radius - o.radius - 1;
            }
            Zone circle = isBox() ? o : this, box = isBox() ? this : o;
            double dx = Math.max(Math.max(box.minX - circle.cx, 0), circle.cx - box.maxX);
            double dz = Math.max(Math.max(box.minZ - circle.cz, 0), circle.cz - box.maxZ);
            return Math.hypot(dx, dz) - circle.radius - 1;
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
            // Zonas antigas (só centro e raio) viram áreas reservadas em círculo.
            Kind kind = "claim".equalsIgnoreCase(z.getString("kind")) ? Kind.CLAIM : Kind.RESERVED;
            String world = z.getString("world", "world");
            UUID owner = null;
            try {
                if (z.getString("owner") != null) owner = UUID.fromString(z.getString("owner"));
            } catch (IllegalArgumentException e) {
                logger.warning("Zona " + name + ": dono inválido em zones.yml");
            }
            if (kind == Kind.CLAIM && owner == null) kind = Kind.RESERVED;
            String ownerName = z.getString("owner-name", "?");
            Zone zone = z.contains("radius") && !z.contains("min-x")
                    ? Zone.circle(name, kind, world, z.getInt("x"), z.getInt("z"), Math.max(1, z.getInt("radius")), owner, ownerName)
                    : Zone.box(name, kind, world, z.getInt("min-x"), z.getInt("min-z"), z.getInt("max-x"), z.getInt("max-z"), owner, ownerName);
            ConfigurationSection al = z.getConfigurationSection("allies");
            if (al != null) {
                for (String id : al.getKeys(false)) {
                    try {
                        zone.allies.put(UUID.fromString(id), al.getString(id, "?"));
                    } catch (IllegalArgumentException ignored) {
                        // ignora linha estragada
                    }
                }
            }
            zones.put(name, zone);
        }
    }

    public void save() {
        YamlConfiguration yml = new YamlConfiguration();
        for (Zone z : zones.values()) {
            String p = "zones." + z.name + ".";
            yml.set(p + "kind", z.kind.name().toLowerCase(Locale.ROOT));
            yml.set(p + "world", z.world);
            if (z.isBox()) {
                yml.set(p + "min-x", z.minX);
                yml.set(p + "min-z", z.minZ);
                yml.set(p + "max-x", z.maxX);
                yml.set(p + "max-z", z.maxZ);
            } else {
                yml.set(p + "x", z.cx);
                yml.set(p + "z", z.cz);
                yml.set(p + "radius", z.radius);
            }
            if (z.owner != null) {
                yml.set(p + "owner", z.owner.toString());
                yml.set(p + "owner-name", z.ownerName);
            }
            for (Map.Entry<UUID, String> a : z.allies.entrySet()) {
                yml.set(p + "allies." + a.getKey(), a.getValue());
            }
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

    public Zone get(String name) {
        return zones.get(normalize(name));
    }

    public Collection<Zone> all() {
        return new ArrayList<>(zones.values());
    }

    public List<Zone> ownedBy(UUID player) {
        List<Zone> out = new ArrayList<>();
        for (Zone z : zones.values()) {
            if (z.kind == Kind.CLAIM && player.equals(z.owner)) out.add(z);
        }
        return out;
    }

    public Zone at(String world, int x, int z) {
        for (Zone zone : zones.values()) {
            if (zone.contains(world, x, z)) return zone;
        }
        return null;
    }

    /** Zonas perto demais (menos de "gap" blocos entre as bordas). Zona com o mesmo nome não conta. */
    public List<Zone> tooClose(Zone z, int gap) {
        List<Zone> out = new ArrayList<>();
        for (Zone o : zones.values()) {
            if (o.name().equals(z.name())) continue;
            if (z.gapTo(o) < gap) out.add(o);
        }
        return out;
    }

    /**
     * A zona que impede esse jogador de usar schematic no retângulo, ou null.
     * Reino: só dono e aliados. Reservada: ninguém, se reservedBlocks.
     */
    public Zone blocking(UUID player, String world, int x1, int z1, int x2, int z2, boolean reservedBlocks) {
        for (Zone z : zones.values()) {
            if (!z.intersects(world, x1, z1, x2, z2)) continue;
            if (z.kind == Kind.RESERVED ? reservedBlocks : !z.isMember(player)) return z;
        }
        return null;
    }
}
