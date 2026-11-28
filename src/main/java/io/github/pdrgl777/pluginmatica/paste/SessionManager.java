package io.github.pdrgl777.pluginmatica.paste;

import io.github.pdrgl777.pluginmatica.PluginConfig;
import io.github.pdrgl777.pluginmatica.PluginmaticaPlugin;
import io.github.pdrgl777.pluginmatica.schematic.Schematic;
import io.github.pdrgl777.pluginmatica.util.BlockKey;
import io.github.pdrgl777.pluginmatica.util.Msg;
import io.github.pdrgl777.pluginmatica.zone.ZoneManager;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.type.Chest;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Hanging;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Vehicle;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.BoundingBox;

/**
 * Cola e remove schematics. Tudo aqui roda na main thread.
 *
 * Regras de segurança:
 *  - modo não destrutivo: só ocupa ar e blocos substituíveis (grama alta, flores, neve fina...);
 *    qualquer outra coisa (inclusive baús e blocos com dados) é pulada;
 *  - bloco que já é igual ao da schematic é pulado e continua sendo do jogador;
 *  - nada é colocado antes do journal estar salvo no disco;
 *  - sem física: nada cai, escorre ou quebra ao colar/restaurar.
 */
public final class SessionManager {
    public record PasteResult(String error, int placed, int alreadyBuilt, int blocked) {
        static PasteResult fail(String error) {
            return new PasteResult(error, 0, 0, 0);
        }
    }

    private final PluginmaticaPlugin plugin;
    private final Path journalDir;
    private final Map<UUID, PasteSession> byOwner = new HashMap<>();
    private final Map<UUID, Map<Long, PasteSession>> index = new HashMap<>();
    private final Map<UUID, Long> lastPaste = new HashMap<>();
    private BukkitTask expiryTask;

    public SessionManager(PluginmaticaPlugin plugin) {
        this.plugin = plugin;
        this.journalDir = plugin.getDataFolder().toPath().resolve("sessions");
    }

    // ---------------------------------------------------------------- consultas

    /** Sessão dona deste bloco, ou null. Rápido o bastante pra eventos frequentes (física). */
    public PasteSession sessionAt(Block block) {
        if (index.isEmpty()) return null;
        Map<Long, PasteSession> m = index.get(block.getWorld().getUID());
        if (m == null) return null;
        return m.get(BlockKey.of(block.getX(), block.getY(), block.getZ()));
    }

    public boolean isProtected(Block block) {
        return sessionAt(block) != null;
    }

    public PasteSession sessionOf(UUID owner) {
        return byOwner.get(owner);
    }

    public Collection<PasteSession> all() {
        return new ArrayList<>(byOwner.values());
    }

    /** Mensagem de cooldown, ou null se o jogador já pode colar. */
    public String cooldownMessage(Player p) {
        if (p.hasPermission("pluginmatica.bypass")) return null;
        Long last = lastPaste.get(p.getUniqueId());
        long wait = last == null ? 0 : last + plugin.cfg().cooldownMillis() - System.currentTimeMillis();
        return wait > 0 ? "Espere <yellow>" + ((wait + 999) / 1000) + "s</yellow> pra colar de novo." : null;
    }

    // ---------------------------------------------------------------- colar

    public PasteResult paste(Player owner, Schematic s, Transform t, Block anchor) {
        PluginConfig cfg = plugin.cfg();
        boolean bypass = owner.hasPermission("pluginmatica.bypass");
        UUID ownerId = owner.getUniqueId();

        if (byOwner.containsKey(ownerId)) {
            return PasteResult.fail("Você já tem uma schematic colocada. Use <yellow>/sch undo</yellow> antes.");
        }
        if (!bypass) {
            if (byOwner.size() >= cfg.maxGlobalSessions()) {
                return PasteResult.fail("O servidor já tem schematics demais colocadas agora. Tente mais tarde.");
            }
            String cd = cooldownMessage(owner);
            if (cd != null) return PasteResult.fail(cd);
        }
        if (s.nonAir() > cfg.maxBlocks()) {
            return PasteResult.fail("Essa schematic tem " + s.nonAir() + " blocos; o limite é " + cfg.maxBlocks() + ".");
        }

        World world = anchor.getWorld();
        int w = s.width(), h = s.height(), l = s.length();
        int ax = anchor.getX(), az = anchor.getZ();
        int[] bounds = t.bounds(w, l);
        int baseX = ax + bounds[0];
        int baseY = anchor.getY();
        int baseZ = az + bounds[1];
        int maxX = ax + bounds[2], maxY = baseY + h - 1, maxZ = az + bounds[3];

        if (baseY < world.getMinHeight() || maxY >= world.getMaxHeight()) {
            return PasteResult.fail("A schematic não cabe na altura do mundo aqui.");
        }
        if (!bypass) {
            ZoneManager.Zone zone = plugin.zones().intersecting(world.getName(), baseX, baseZ, maxX, maxZ);
            if (zone != null) {
                return PasteResult.fail("Aqui é perto de uma área protegida (<yellow>" + Msg.esc(zone.name()) + "</yellow>).");
            }
        }
        double minDist = cfg.minPlayerDistance();
        for (Player other : world.getPlayers()) {
            if (other.equals(owner) || other.getGameMode() == GameMode.SPECTATOR) continue;
            Location lo = other.getLocation();
            double dx = outside(lo.getX(), baseX, maxX + 1);
            double dy = outside(lo.getY(), baseY, maxY + 1);
            double dz = outside(lo.getZ(), baseZ, maxZ + 1);
            if (dx * dx + dy * dy + dz * dz <= minDist * minDist) {
                return PasteResult.fail("<yellow>" + Msg.esc(other.getName()) + "</yellow> está perto demais da área.");
            }
        }

        // Calcula o que vai ser colocado (de baixo pra cima, pra apoios virem antes).
        BlockData[] palette = t.apply(s.palette());
        Map<Long, PasteSession> worldIndex = index.get(world.getUID());
        long[] keys = new long[s.nonAir()];
        BlockData[] original = new BlockData[s.nonAir()];
        BlockData[] placed = new BlockData[s.nonAir()];
        int n = 0, built = 0, blocked = 0;
        int[] cells = s.blocks();
        for (int y = 0; y < h; y++) {
            for (int z = 0; z < l; z++) {
                for (int x = 0; x < w; x++) {
                    BlockData target = palette[cells[x + z * w + y * w * l]];
                    if (target == null) continue;
                    int wx = ax + t.tx(x, z);
                    int wy = baseY + y;
                    int wz = az + t.tz(x, z);
                    long key = BlockKey.of(wx, wy, wz);
                    if (worldIndex != null) {
                        PasteSession other = worldIndex.get(key);
                        if (other != null) {
                            return PasteResult.fail("Ia ficar em cima da schematic de <yellow>" + Msg.esc(other.ownerName) + "</yellow>.");
                        }
                    }
                    Block b = world.getBlockAt(wx, wy, wz);
                    BlockData current = b.getBlockData();
                    if (current.equals(target)) {
                        built++;
                        continue;
                    }
                    if (!isFreeSpace(b)) {
                        blocked++;
                        continue;
                    }
                    keys[n] = key;
                    original[n] = current;
                    placed[n] = target;
                    n++;
                }
            }
        }
        if (n == 0) {
            return PasteResult.fail(built > 0
                    ? "Essa schematic já está toda construída aqui."
                    : "Não tem espaço livre aqui pra colocar nada da schematic.");
        }

        Map<Long, Integer> keyIndex = new HashMap<>(n * 2);
        for (int i = 0; i < n; i++) keyIndex.put(keys[i], i);
        fixLoneChestHalves(world, keys, placed, n, keyIndex);

        // Nenhuma entidade (bicho, jogador, armor stand, item frame, carrinho...) pode ficar dentro de um bloco novo.
        Set<Long> keySet = keyIndex.keySet();
        BoundingBox area = new BoundingBox(baseX, baseY, baseZ, maxX + 1, maxY + 1, maxZ + 1);
        for (Entity e : world.getNearbyEntities(area, SessionManager::isBlockingEntity)) {
            if (touches(e.getBoundingBox(), keySet)) {
                if (e.equals(owner)) {
                    return PasteResult.fail("Você está parado onde a schematic vai ficar. Saia da área "
                            + "(ela cresce a partir do bloco clicado) ou gire com <yellow>/sch rotate</yellow>.");
                }
                return PasteResult.fail("Tem <yellow>" + Msg.esc(e.getName()) + "</yellow> no caminho da schematic.");
            }
        }

        if (n < keys.length) {
            keys = Arrays.copyOf(keys, n);
            original = Arrays.copyOf(original, n);
            placed = Arrays.copyOf(placed, n);
        }
        PasteSession session = new PasteSession(UUID.randomUUID(), ownerId, owner.getName(), s.name(),
                world.getUID(), world.getName(), keys, original, placed,
                anchor.getX(), anchor.getY(), anchor.getZ(), t, System.currentTimeMillis());

        try {
            Journal.write(journalDir, session);
        } catch (IOException e) {
            plugin.getLogger().severe("Falha ao gravar backup da schematic de " + owner.getName() + ": " + e.getMessage());
            return PasteResult.fail("Erro ao salvar o backup, então nada foi colocado. Avise a staff.");
        }

        Map<Long, PasteSession> idx = index.computeIfAbsent(world.getUID(), k -> new HashMap<>());
        for (long k : keys) idx.put(k, session);
        byOwner.put(ownerId, session);
        lastPaste.put(ownerId, System.currentTimeMillis());
        startPlacing(session);

        plugin.actionLog().log("PASTE player=" + owner.getName() + " uuid=" + ownerId + " schem=" + s.name()
                + " world=" + world.getName() + " at=" + anchor.getX() + "," + anchor.getY() + "," + anchor.getZ()
                + " rot=" + t.degrees() + " mirror=" + t.mirror() + " blocks=" + n + " id=" + session.id);
        return new PasteResult(null, n, built, blocked);
    }

    private void startPlacing(PasteSession session) {
        int perTick = plugin.cfg().blocksPerTick();
        session.task = new BukkitRunnable() {
            @Override
            public void run() {
                World world = Bukkit.getWorld(session.worldId);
                if (world == null) {
                    cancel();
                    return;
                }
                int budget = perTick;
                while (budget-- > 0 && session.placedCount < session.keys.length) {
                    int i = session.placedCount++;
                    long k = session.keys[i];
                    world.getBlockAt(BlockKey.x(k), BlockKey.y(k), BlockKey.z(k)).setBlockData(session.placed[i], false);
                }
                if (session.placedCount >= session.keys.length) {
                    session.state = PasteSession.State.ACTIVE;
                    cancel();
                    Player p = Bukkit.getPlayer(session.owner);
                    if (p != null) Msg.send(p, "<green>Schematic <yellow>" + Msg.esc(session.schematic) + "</yellow> colocada.</green>");
                }
            }
        }.runTaskTimer(plugin, 1L, 1L);
    }

    // ---------------------------------------------------------------- remover / restaurar

    /** Volta tudo pro que existia antes e apaga o journal. */
    public void restore(PasteSession session, String reason) {
        if (session.task != null) session.task.cancel();
        World world = Bukkit.getWorld(session.worldId);
        if (world != null) {
            // Restaura todas as posições (inclusive as que ainda não tinham sido colocadas: é idempotente).
            for (int i = session.keys.length - 1; i >= 0; i--) {
                long k = session.keys[i];
                world.getBlockAt(BlockKey.x(k), BlockKey.y(k), BlockKey.z(k)).setBlockData(session.original[i], false);
            }
            Journal.delete(journalDir, session.id);
        } else {
            plugin.getLogger().warning("Mundo da schematic " + session.id + " não está carregado; o backup fica guardado pra quando ele carregar.");
        }
        Map<Long, PasteSession> idx = index.get(session.worldId);
        if (idx != null) {
            for (long k : session.keys) idx.remove(k, session);
            if (idx.isEmpty()) index.remove(session.worldId);
        }
        byOwner.remove(session.owner, session);
        plugin.actionLog().log("RESTORE player=" + session.ownerName + " schem=" + session.schematic
                + " world=" + session.worldName + " blocks=" + session.keys.length + " reason=" + reason + " id=" + session.id);
    }

    public int restoreAll(String reason) {
        List<PasteSession> list = new ArrayList<>(byOwner.values());
        for (PasteSession s : list) restore(s, reason);
        return list.size();
    }

    /**
     * Roda no boot (e quando um mundo carrega): qualquer journal que sobrou é de uma sessão que não foi
     * removida direito (crash, kill, queda de energia). Restaura o original; a schematic NÃO volta.
     */
    public void recoverJournals() {
        if (!Files.isDirectory(journalDir)) return;
        List<Path> files = new ArrayList<>();
        try (Stream<Path> s = Files.list(journalDir)) {
            s.forEach(files::add);
        } catch (IOException e) {
            plugin.getLogger().severe("Não consegui ler a pasta de backups: " + e.getMessage());
            return;
        }
        for (Path f : files) {
            String fileName = f.getFileName().toString();
            if (fileName.endsWith(".tmp")) {
                // Backup que não terminou de ser escrito: nenhum bloco chegou a ser colocado.
                try {
                    Files.deleteIfExists(f);
                } catch (IOException ignored) {
                    // tenta no próximo boot
                }
                continue;
            }
            if (!fileName.endsWith(Journal.EXT)) continue;
            Journal.Entry entry;
            try {
                entry = Journal.read(f);
            } catch (IOException e) {
                plugin.getLogger().severe("Backup corrompido: " + fileName + " (" + e.getMessage() + "). Renomeado pra .corrupt; verifique a área manualmente.");
                try {
                    Files.move(f, f.resolveSibling(fileName + ".corrupt"));
                } catch (IOException ignored) {
                    // mantém o arquivo
                }
                continue;
            }
            if (byOwnerContainsSession(entry.id())) continue;
            World world = Bukkit.getWorld(entry.worldId());
            if (world == null) world = Bukkit.getWorld(entry.worldName());
            if (world == null) {
                plugin.getLogger().warning("Backup " + fileName + " é do mundo '" + entry.worldName() + "', que não está carregado. Vai ser restaurado quando ele carregar.");
                continue;
            }
            for (int i = entry.keys().length - 1; i >= 0; i--) {
                long k = entry.keys()[i];
                BlockData data;
                try {
                    data = Bukkit.createBlockData(entry.original()[i]);
                } catch (IllegalArgumentException e) {
                    data = Material.AIR.createBlockData();
                }
                world.getBlockAt(BlockKey.x(k), BlockKey.y(k), BlockKey.z(k)).setBlockData(data, false);
            }
            Journal.delete(journalDir, entry.id());
            plugin.getLogger().info("Recuperação: área da schematic '" + entry.schematic() + "' de " + entry.ownerName()
                    + " restaurada (" + entry.keys().length + " blocos).");
            plugin.actionLog().log("RECOVER player=" + entry.ownerName() + " schem=" + entry.schematic()
                    + " world=" + entry.worldName() + " blocks=" + entry.keys().length + " id=" + entry.id());
        }
    }

    private boolean byOwnerContainsSession(UUID id) {
        for (PasteSession s : byOwner.values()) {
            if (s.id.equals(id)) return true;
        }
        return false;
    }

    // ---------------------------------------------------------------- dono saiu / voltou

    public void ownerQuit(UUID owner) {
        PasteSession s = byOwner.get(owner);
        if (s != null) s.ownerQuitAt = System.currentTimeMillis();
    }

    public void ownerJoined(UUID owner) {
        PasteSession s = byOwner.get(owner);
        if (s != null) s.ownerQuitAt = -1;
    }

    public void startExpiryTask() {
        expiryTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            long now = System.currentTimeMillis();
            long expire = plugin.cfg().expireMillis();
            for (PasteSession s : all()) {
                if (s.ownerQuitAt > 0 && now - s.ownerQuitAt >= expire) {
                    restore(s, "dono offline");
                }
            }
        }, 20L * 20, 20L * 20);
    }

    public void stopExpiryTask() {
        if (expiryTask != null) expiryTask.cancel();
    }

    // ---------------------------------------------------------------- utilitários

    /**
     * Metade de baú duplo cuja outra metade não vai existir (espaço ocupado) vira baú simples,
     * senão aparece "quebrado" pro cliente.
     */
    private static void fixLoneChestHalves(World world, long[] keys, BlockData[] placed, int n, Map<Long, Integer> keyIndex) {
        for (int i = 0; i < n; i++) {
            if (!(placed[i] instanceof Chest chest) || chest.getType() == Chest.Type.SINGLE) continue;
            BlockFace side = chest.getType() == Chest.Type.LEFT ? clockwise(chest.getFacing()) : clockwise(clockwise(clockwise(chest.getFacing())));
            if (side == null) continue;
            int px = BlockKey.x(keys[i]) + side.getModX(), py = BlockKey.y(keys[i]), pz = BlockKey.z(keys[i]) + side.getModZ();
            Integer j = keyIndex.get(BlockKey.of(px, py, pz));
            BlockData partner = j != null ? placed[j] : world.getBlockAt(px, py, pz).getBlockData();
            boolean paired = partner instanceof Chest other
                    && other.getMaterial() == chest.getMaterial()
                    && other.getFacing() == chest.getFacing()
                    && other.getType() != Chest.Type.SINGLE
                    && other.getType() != chest.getType();
            if (!paired) {
                Chest single = (Chest) chest.clone();
                single.setType(Chest.Type.SINGLE);
                placed[i] = single;
            }
        }
    }

    private static BlockFace clockwise(BlockFace f) {
        return switch (f) {
            case NORTH -> BlockFace.EAST;
            case EAST -> BlockFace.SOUTH;
            case SOUTH -> BlockFace.WEST;
            case WEST -> BlockFace.NORTH;
            default -> null;
        };
    }

    /** Espaço livre = ar ou bloco substituível que não é líquido. */
    public static boolean isFreeSpace(Block b) {
        Material m = b.getType();
        if (m.isAir()) return true;
        if (b.isLiquid()) return false;
        return b.isReplaceable();
    }

    private static boolean isBlockingEntity(Entity e) {
        if (e instanceof Player p && p.getGameMode() == GameMode.SPECTATOR) return false;
        return e instanceof LivingEntity || e instanceof Hanging || e instanceof Vehicle;
    }

    private static boolean touches(BoundingBox box, Set<Long> keys) {
        int x0 = (int) Math.floor(box.getMinX()), x1 = (int) Math.floor(box.getMaxX() - 1e-6);
        int y0 = (int) Math.floor(box.getMinY()), y1 = (int) Math.floor(box.getMaxY() - 1e-6);
        int z0 = (int) Math.floor(box.getMinZ()), z1 = (int) Math.floor(box.getMaxZ() - 1e-6);
        for (int x = x0; x <= x1; x++)
            for (int y = y0; y <= y1; y++)
                for (int z = z0; z <= z1; z++)
                    if (keys.contains(BlockKey.of(x, y, z))) return true;
        return false;
    }

    private static double outside(double v, double min, double max) {
        if (v < min) return min - v;
        if (v > max) return v - max;
        return 0;
    }
}
