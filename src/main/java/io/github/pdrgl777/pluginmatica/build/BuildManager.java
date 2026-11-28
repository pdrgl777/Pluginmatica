package io.github.pdrgl777.pluginmatica.build;

import io.github.pdrgl777.pluginmatica.PluginConfig;
import io.github.pdrgl777.pluginmatica.PluginmaticaPlugin;
import io.github.pdrgl777.pluginmatica.lang.Lang;
import io.github.pdrgl777.pluginmatica.paste.SessionManager;
import io.github.pdrgl777.pluginmatica.paste.Transform;
import io.github.pdrgl777.pluginmatica.player.PlayerActions;
import io.github.pdrgl777.pluginmatica.schematic.Schematic;
import io.github.pdrgl777.pluginmatica.util.BlockKey;
import io.github.pdrgl777.pluginmatica.zone.ZoneManager;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.Bisected;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Directional;
import org.bukkit.block.data.Orientable;
import org.bukkit.block.data.Rotatable;
import org.bukkit.block.data.type.Slab;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

/**
 * Modo construir: mostra a schematic só pro próprio jogador e compara com o mundo.
 *  - falta colocar:
 *      Java    -> bloco fantasma (BlockDisplay visível só pra ele, sem colisão, com modelo e cor certos);
 *      Bedrock -> com a extensão do Pluginmatica no Geyser: cubinho com as texturas do bloco, só no
 *                 cliente dele (ver GeyserGhosts); sem ela: pontinho azul, com limites bem menores;
 *  - bloco errado  -> Java: fantasma com contorno vermelho (o contorno aparece através do bloco errado);
 *                     Bedrock: pontinho vermelho na face virada pro jogador (fora do bloco);
 *  - virado errado -> o mesmo, em laranja;
 *  - certo         -> nada.
 * Nenhum bloco é colocado no mundo. A action bar mostra o bloco mirado e o que precisa ali.
 */
public final class BuildManager {
    public enum Mode { FULL, LAYER }

    private enum Status { OK, MISSING, WRONG, WRONG_STATE }

    private static final class View {
        UUID worldId;
        int ax, ay, az;
        Mode mode;
        int layer;
        Boolean bedrock;
        int missing, wrong;
        long nextRender;
        Schematic cachedFor;
        Transform cachedTransform;
        BlockData[] palette;
        boolean announcedComplete;
        final Map<Long, Ghost> ghosts = new HashMap<>();
        /** Fantasmas do Bedrock (entidades que só existem no cliente). id negativo = sem entidade (ver GeyserGhosts). */
        final Map<Long, BedrockGhost> bedrockGhosts = new HashMap<>();
    }

    private record BedrockGhost(long id, BlockData data) {}

    /** Onde o jogador parou de construir, pra /sch construir continuar. */
    private record Resume(UUID worldId, int ax, int ay, int az, Mode mode, int layer, String schematic) {}

    private record Ghost(BlockDisplay display, Status status) {}

    private record Mark(int x, int y, int z, Status status, BlockData target, double dist) {}

    private static final Particle.DustOptions BLUE = new Particle.DustOptions(Color.fromRGB(80, 190, 255), 0.8f);
    private static final Particle.DustOptions RED = new Particle.DustOptions(Color.fromRGB(255, 50, 50), 1.4f);
    private static final Particle.DustOptions ORANGE = new Particle.DustOptions(Color.fromRGB(255, 160, 30), 1.3f);
    private static final Color GLOW_WRONG = Color.fromRGB(255, 45, 45);
    private static final Color GLOW_WRONG_STATE = Color.fromRGB(255, 160, 30);
    private static final int TASK_PERIOD = 5;
    /** Quantos blocos fantasmas podem nascer por atualização (o resto vem nas próximas). */
    private static final int GHOST_SPAWNS_PER_UPDATE = 300;
    private static final int BEDROCK_SPAWNS_PER_UPDATE = 100;

    private final PluginmaticaPlugin plugin;
    private final NamespacedKey layerToolKey;
    private final Map<UUID, View> views = new HashMap<>();
    private final Map<UUID, Resume> resumes = new HashMap<>();
    private BukkitTask task;
    private long ticks;
    /** null = ainda não testou se o Geyser está aí. */
    private Boolean geyser;

    public BuildManager(PluginmaticaPlugin plugin) {
        this.plugin = plugin;
        this.layerToolKey = new NamespacedKey(plugin, "layer_tool");
    }

    public boolean isBuilding(Player p) {
        return views.containsKey(p.getUniqueId());
    }

    public Mode mode(Player p) {
        View v = views.get(p.getUniqueId());
        return v == null ? null : v.mode;
    }

    // ------------------------------------------------------------ começar / parar

    public void start(Player p, Block anchor, Mode mode) {
        start(p, anchor, mode, -1);
    }

    /** layer &lt; 0 = mantém a camada atual. */
    private void start(Player p, Block anchor, Mode mode, int layer) {
        Lang lang = plugin.lang();
        PlayerActions.Selection sel = plugin.actions().selection(p);
        Schematic s = plugin.registry().get(sel.schematic());
        if (s == null) {
            lang.send(p, sel.schematic() == null ? "select.first" : "select.missing", "name", String.valueOf(sel.schematic()));
            return;
        }
        View existing = views.get(p.getUniqueId());
        if (anchor == null && (existing == null || Bukkit.getWorld(existing.worldId) == null)) {
            lang.send(p, "build.look", "range", plugin.cfg().placeHereRange());
            return;
        }
        if (anchor != null && zoneBlocks(p, s, anchor)) return;
        View v = views.computeIfAbsent(p.getUniqueId(), k -> new View());
        if (anchor != null) setAnchor(v, anchor);
        v.mode = mode;
        if (layer >= 0) v.layer = layer;
        v.layer = Math.max(0, Math.min(v.layer, s.height() - 1));
        v.announcedComplete = false;
        sel.setLastAnchor(Bukkit.getWorld(v.worldId).getBlockAt(v.ax, v.ay, v.az));
        String modeName = lang.raw(p, mode == Mode.FULL ? "build.mode-full" : "build.mode-layer");
        lang.send(p, "build.started", "name", s.name(), "mode", modeName, "x", v.ax, "y", v.ay, "z", v.az);
        if (mode == Mode.LAYER) giveLayerTool(p);
        else removeLayerTools(p);
        render(p, v);
    }

    public void moveAnchor(Player p, Block anchor) {
        View v = views.get(p.getUniqueId());
        if (v == null) return;
        Schematic s = plugin.registry().get(plugin.actions().selection(p).schematic());
        if (s != null && zoneBlocks(p, s, anchor)) return;
        setAnchor(v, anchor);
        v.announcedComplete = false;
        plugin.actions().selection(p).setLastAnchor(anchor);
        plugin.lang().send(p, "build.anchor-moved", "x", v.ax, "y", v.ay, "z", v.az);
        render(p, v);
    }

    /** Zona de outro reino (ou reservada) no caminho? Manda a mensagem e devolve true. */
    private boolean zoneBlocks(Player p, Schematic s, Block anchor) {
        if (p.hasPermission("pluginmatica.bypass")) return false;
        int[] b = plugin.actions().selection(p).transform().bounds(s.width(), s.length());
        ZoneManager.Zone z = plugin.zones().blocking(p.getUniqueId(), anchor.getWorld().getName(),
                anchor.getX() + b[0], anchor.getZ() + b[1], anchor.getX() + b[2], anchor.getZ() + b[3],
                plugin.cfg().reservedBlocksSchematics());
        if (z == null) return false;
        if (z.kind() == ZoneManager.Kind.CLAIM) plugin.lang().send(p, "paste.zone-claim", "zone", z.name(), "owner", z.ownerName());
        else plugin.lang().send(p, "paste.zone", "zone", z.name());
        return true;
    }

    /** Depois de /sch config ou /sch recarregar: tira todos os fantasmas, que voltam com as opções novas. */
    public void reload() {
        geyser = null;
        for (Map.Entry<UUID, View> e : views.entrySet()) {
            clearGhosts(e.getKey(), e.getValue());
            e.getValue().nextRender = 0;
        }
    }

    private static void setAnchor(View v, Block anchor) {
        v.worldId = anchor.getWorld().getUID();
        v.ax = anchor.getX();
        v.ay = anchor.getY();
        v.az = anchor.getZ();
    }

    public void stop(Player p, boolean notify) {
        View v = views.remove(p.getUniqueId());
        if (v == null) {
            if (notify) plugin.lang().send(p, "build.not-building");
            return;
        }
        remember(p.getUniqueId(), v);
        clearGhosts(p.getUniqueId(), v);
        removeLayerTools(p);
        if (notify) plugin.lang().send(p, "build.stopped");
    }

    public void forget(UUID player) {
        View v = views.remove(player);
        if (v != null) {
            remember(player, v);
            clearGhosts(player, v);
        }
    }

    private void remember(UUID player, View v) {
        if (v.worldId == null || v.cachedFor == null) return;
        resumes.put(player, new Resume(v.worldId, v.ax, v.ay, v.az, v.mode, v.layer, v.cachedFor.name()));
    }

    /** /sch construir continuar: volta pra mesma schematic, lugar, modo e camada de quando parou. */
    public void resume(Player p) {
        Lang lang = plugin.lang();
        Resume r = resumes.get(p.getUniqueId());
        World world = r == null ? null : Bukkit.getWorld(r.worldId());
        if (world == null) {
            lang.send(p, "build.resume-none");
            return;
        }
        if (plugin.registry().get(r.schematic()) == null) {
            lang.send(p, "select.missing", "name", r.schematic());
            return;
        }
        plugin.actions().selection(p).setSchematic(r.schematic());
        if (r.mode() == Mode.LAYER) {
            lang.send(p, "build.resumed-layer", "layer", r.layer() + 1);
        }
        start(p, world.getBlockAt(r.ax(), r.ay(), r.az()), r.mode(), r.layer());
    }

    /** Ao desligar o plugin: some com todos os blocos fantasmas. */
    public void shutdown() {
        if (task != null) task.cancel();
        for (Map.Entry<UUID, View> e : views.entrySet()) clearGhosts(e.getKey(), e.getValue());
        views.clear();
    }

    /** Re-desenha na hora (ex.: depois de girar/espelhar/trocar de schematic). */
    public void refresh(Player p) {
        View v = views.get(p.getUniqueId());
        if (v != null) {
            v.announcedComplete = false;
            render(p, v);
        }
    }

    /**
     * O cliente do Bedrock apaga as entidades dele ao trocar de mundo, renascer ou se teletransportar longe.
     * Esquece os fantasmas que acha que mostrou e desenha de novo logo depois.
     */
    public void resetBedrockGhosts(Player p) {
        View v = views.get(p.getUniqueId());
        if (v == null || v.bedrockGhosts.isEmpty()) return;
        UUID id = p.getUniqueId();
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            View now = views.get(id);
            if (now == null) return;
            clearBedrockGhosts(id, now);
            now.nextRender = 0;
        }, 10L);
    }

    // ------------------------------------------------------------ camadas

    public void changeLayer(Player p, int delta) {
        View v = views.get(p.getUniqueId());
        if (v == null || v.mode != Mode.LAYER) {
            plugin.lang().send(p, "layer.only-layer-mode");
            return;
        }
        Schematic s = plugin.registry().get(plugin.actions().selection(p).schematic());
        if (s == null) return;
        v.layer = Math.max(0, Math.min(s.height() - 1, v.layer + delta));
        v.announcedComplete = false;
        plugin.lang().bar(p, "build.bar-layer-changed", "layer", v.layer + 1, "total", s.height(), "y", v.ay + v.layer);
        render(p, v);
    }

    public void setLayer(Player p, int oneBased) {
        View v = views.get(p.getUniqueId());
        if (v == null || v.mode != Mode.LAYER) {
            plugin.lang().send(p, "layer.only-layer-mode");
            return;
        }
        v.layer = oneBased - 1;
        changeLayer(p, 0);
    }

    public boolean isLayerTool(ItemStack item) {
        return PlayerActions.hasTag(item, layerToolKey);
    }

    private void giveLayerTool(Player p) {
        for (ItemStack it : p.getInventory().getContents()) {
            if (isLayerTool(it)) return;
        }
        ItemStack tool = PlayerActions.taggedItem(plugin, p, Material.AMETHYST_SHARD, layerToolKey, "layer.tool-name", "layer.tool-lore");
        if (p.getInventory().addItem(tool).isEmpty()) {
            plugin.lang().send(p, "layer.tool-given");
        } else {
            plugin.lang().send(p, "layer.tool-full");
        }
    }

    private void removeLayerTools(Player p) {
        ItemStack[] contents = p.getInventory().getContents();
        for (int i = 0; i < contents.length; i++) {
            if (isLayerTool(contents[i])) p.getInventory().setItem(i, null);
        }
    }

    // ------------------------------------------------------------ loop

    public void startTask() {
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, TASK_PERIOD, TASK_PERIOD);
    }

    private void tick() {
        if (views.isEmpty()) return;
        ticks += TASK_PERIOD;
        for (Map.Entry<UUID, View> e : new ArrayList<>(views.entrySet())) {
            Player p = Bukkit.getPlayer(e.getKey());
            View v = e.getValue();
            if (p == null) {
                forget(e.getKey());
                continue;
            }
            if (ticks >= v.nextRender) render(p, v);
            actionBar(p, v);
        }
    }

    /** Prepara a schematic/transformação atual (cache) ou devolve null se a schematic sumiu. */
    private Schematic prepare(Player p, View v) {
        PlayerActions.Selection sel = plugin.actions().selection(p);
        Schematic s = plugin.registry().get(sel.schematic());
        if (s == null) {
            stop(p, false);
            plugin.lang().send(p, "build.schematic-gone");
            return null;
        }
        Transform t = sel.transform();
        if (v.cachedFor != s || !t.equals(v.cachedTransform)) {
            v.palette = t.apply(s.palette());
            v.cachedFor = s;
            v.cachedTransform = t;
            v.layer = Math.max(0, Math.min(v.layer, s.height() - 1));
        }
        return s;
    }

    private void render(Player p, View v) {
        Schematic s = prepare(p, v);
        if (s == null) return;
        if (v.bedrock == null) v.bedrock = isBedrock(p);
        PluginConfig cfg = plugin.cfg();
        boolean bedrock = v.bedrock;
        v.nextRender = ticks + (bedrock ? cfg.bedrockRefreshTicks() : cfg.buildRefreshTicks());

        World world = p.getWorld();
        if (!world.getUID().equals(v.worldId)) {
            clearGhosts(p.getUniqueId(), v);
            return;
        }

        Transform t = v.cachedTransform;
        int w = s.width(), h = s.height(), l = s.length();
        int[] cells = s.blocks();
        Location loc = p.getLocation();
        double px = loc.getX(), py = loc.getY(), pz = loc.getZ();
        int radius = bedrock ? cfg.bedrockRadius() : cfg.buildRadius();
        double radius2 = (double) radius * radius;
        boolean layerMode = v.mode == Mode.LAYER;
        int y0 = layerMode ? v.layer : 0;
        int y1 = layerMode ? v.layer : h - 1;

        List<Mark> missingMarks = new ArrayList<>();
        List<Mark> wrongMarks = new ArrayList<>();
        Set<Long> missingKeys = new HashSet<>();
        int missing = 0, wrong = 0;
        for (int y = y0; y <= y1; y++) {
            for (int z = 0; z < l; z++) {
                for (int x = 0; x < w; x++) {
                    BlockData target = v.palette[cells[x + z * w + y * w * l]];
                    if (target == null) continue;
                    int wx = v.ax + t.tx(x, z), wy = v.ay + y, wz = v.az + t.tz(x, z);
                    double dx = wx + 0.5 - px, dy = wy + 0.5 - py, dz = wz + 0.5 - pz;
                    double d2 = dx * dx + dy * dy + dz * dz;
                    // No modo camada conta a camada inteira; no completo só o que está perto (desempenho).
                    if (d2 > radius2 && !layerMode) continue;
                    if (wy < world.getMinHeight() || wy >= world.getMaxHeight()) continue;
                    if (!world.isChunkLoaded(wx >> 4, wz >> 4)) continue;
                    Status st = classify(world.getBlockAt(wx, wy, wz), target);
                    if (st == Status.OK) continue;
                    if (st == Status.MISSING) {
                        missing++;
                        missingKeys.add(BlockKey.of(wx, wy, wz));
                        if (d2 <= radius2) missingMarks.add(new Mark(wx, wy, wz, st, target, d2));
                    } else {
                        wrong++;
                        if (d2 <= radius2) wrongMarks.add(new Mark(wx, wy, wz, st, target, d2));
                    }
                }
            }
        }
        v.missing = missing;
        v.wrong = wrong;

        // No modo completo, bloco que falta e está todo cercado por outros que faltam não aparece (fica escondido mesmo).
        if (!layerMode) {
            missingMarks.removeIf(m -> surrounded(m, missingKeys));
        }
        Comparator<Mark> nearest = Comparator.comparingDouble(Mark::dist);
        missingMarks.sort(nearest);
        wrongMarks.sort(nearest);

        Location eye = p.getEyeLocation();
        if (bedrock) {
            boolean bedrockGhosts = cfg.bedrockGhosts() && geyserReady();
            int budget = cfg.bedrockMaxParticles();
            for (Mark m : wrongMarks) {
                if (budget-- <= 0) break;
                wrongParticle(p, m, eye, 1, 0);
            }
            if (bedrockGhosts) {
                int max = cfg.bedrockMaxGhosts();
                List<Mark> wanted = missingMarks.size() > max ? missingMarks.subList(0, max) : missingMarks;
                syncBedrockGhosts(p, v, wanted);
                // Bloco sem textura no pacote: pontinho no lugar.
                for (Mark m : wanted) {
                    BedrockGhost g = v.bedrockGhosts.get(BlockKey.of(m.x, m.y, m.z));
                    if (g == null || g.id() != GeyserGhosts.NO_TEXTURE) continue;
                    if (budget-- <= 0) break;
                    p.spawnParticle(Particle.DUST, m.x + 0.5, m.y + 0.5, m.z + 0.5, 1, 0, 0, 0, 0, BLUE);
                }
            } else {
                for (Mark m : missingMarks) {
                    if (budget-- <= 0) break;
                    p.spawnParticle(Particle.DUST, m.x + 0.5, m.y + 0.5, m.z + 0.5, 1, 0, 0, 0, 0, BLUE);
                }
            }
        } else {
            // Bloco errado: um fantasma do bloco certo com contorno vermelho/laranja. O fantasma fica escondido
            // dentro do bloco errado, mas o contorno aparece através dele. Erros vêm primeiro na fila.
            boolean glow = cfg.ghostGlow();
            List<Mark> wanted = new ArrayList<>(wrongMarks.size() + missingMarks.size());
            if (glow) wanted.addAll(wrongMarks);
            wanted.addAll(missingMarks);
            int max = cfg.ghostMax();
            syncGhosts(p, v, world, wanted.size() > max ? wanted.subList(0, max) : wanted);
            if (!glow) {
                int budget = cfg.buildMaxParticles();
                for (Mark m : wrongMarks) {
                    if (budget-- <= 0) break;
                    wrongParticle(p, m, eye, 3, 0.15);
                }
            }
        }
    }

    /** Pontinho de bloco errado na face virada pro jogador, um pouco pra fora (dentro do bloco não aparece). */
    private static void wrongParticle(Player p, Mark m, Location eye, int count, double spread) {
        double cx = m.x + 0.5, cy = m.y + 0.5, cz = m.z + 0.5;
        double dx = eye.getX() - cx, dy = eye.getY() - cy, dz = eye.getZ() - cz;
        double ax = Math.abs(dx), ay = Math.abs(dy), az = Math.abs(dz);
        if (ax >= ay && ax >= az) cx += Math.signum(dx) * 0.6;
        else if (ay >= az) cy += Math.signum(dy) * 0.6;
        else cz += Math.signum(dz) * 0.6;
        p.spawnParticle(Particle.DUST, cx, cy, cz, count, spread, spread, spread, 0,
                m.status == Status.WRONG ? RED : ORANGE);
    }

    private static boolean surrounded(Mark m, Set<Long> missing) {
        return missing.contains(BlockKey.of(m.x + 1, m.y, m.z)) && missing.contains(BlockKey.of(m.x - 1, m.y, m.z))
                && missing.contains(BlockKey.of(m.x, m.y + 1, m.z)) && missing.contains(BlockKey.of(m.x, m.y - 1, m.z))
                && missing.contains(BlockKey.of(m.x, m.y, m.z + 1)) && missing.contains(BlockKey.of(m.x, m.y, m.z - 1));
    }

    // ------------------------------------------------------------ blocos fantasmas (Java)

    /** Deixa exatamente os blocos fantasmas de "wanted" no mundo, criando/removendo só a diferença. */
    private void syncGhosts(Player p, View v, World world, List<Mark> wanted) {
        Set<Long> keep = new HashSet<>(wanted.size() * 2);
        int spawns = 0;
        for (Mark m : wanted) {
            long key = BlockKey.of(m.x, m.y, m.z);
            Ghost g = v.ghosts.get(key);
            if (g != null && g.status() == m.status && g.display().isValid() && g.display().getBlock().equals(m.target)) {
                keep.add(key);
                continue;
            }
            if (spawns >= GHOST_SPAWNS_PER_UPDATE) continue; // o resto aparece nas próximas atualizações
            if (g != null) g.display().remove();
            v.ghosts.put(key, new Ghost(spawnGhost(p, world, m), m.status));
            keep.add(key);
            spawns++;
        }
        Iterator<Map.Entry<Long, Ghost>> it = v.ghosts.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<Long, Ghost> e = it.next();
            if (!keep.contains(e.getKey()) || !e.getValue().display().isValid()) {
                e.getValue().display().remove();
                it.remove();
            }
        }
    }

    private BlockDisplay spawnGhost(Player p, World world, Mark m) {
        float s = plugin.cfg().ghostScale();
        float off = (1f - s) / 2f;
        BlockDisplay d = world.spawn(new Location(world, m.x, m.y, m.z), BlockDisplay.class, e -> {
            e.setBlock(m.target);
            e.setPersistent(false);          // nunca é salvo no mundo (crash/desligar não deixa lixo)
            e.setVisibleByDefault(false);    // invisível pra todo mundo...
            e.setTransformation(new Transformation(new Vector3f(off, off, off), new AxisAngle4f(),
                    new Vector3f(s, s, s), new AxisAngle4f()));
            // Contorno colorido: deixa claro que é fantasma (bloco de verdade nunca tem contorno).
            // Azul = falta colocar, vermelho = bloco errado, laranja = virado errado.
            if (plugin.cfg().ghostGlow()) {
                e.setGlowing(true);
                e.setGlowColorOverride(switch (m.status) {
                    case WRONG -> GLOW_WRONG;
                    case WRONG_STATE -> GLOW_WRONG_STATE;
                    default -> plugin.cfg().ghostGlowColor();
                });
            }
        });
        p.showEntity(plugin, d);             // ...menos pra quem está construindo
        return d;
    }

    private void clearGhosts(UUID player, View v) {
        for (Ghost g : v.ghosts.values()) g.display().remove();
        v.ghosts.clear();
        clearBedrockGhosts(player, v);
    }

    // ------------------------------------------------------------ blocos fantasmas (Bedrock, via Geyser)

    /** Testa uma vez se dá pra usar o Geyser pros fantasmas do Bedrock. */
    private boolean geyserReady() {
        if (geyser == null) {
            geyser = false;
            if (Bukkit.getPluginManager().getPlugin("Geyser-Spigot") != null) {
                try {
                    geyser = GeyserGhosts.ready();
                    if (geyser) {
                        plugin.getLogger().info("Extensão do Pluginmatica encontrada no Geyser: jogadores do Bedrock veem blocos fantasmas com textura.");
                    } else {
                        plugin.getLogger().info("Pra ter blocos fantasmas com textura no Bedrock, coloque Pluginmatica-Geyser.jar em "
                                + "plugins/Geyser-Spigot/extensions. Por enquanto o Bedrock usa pontinhos.");
                    }
                } catch (Throwable t) {
                    plugin.getLogger().warning("Geyser encontrado, mas essa versão não é compatível com os blocos fantasmas ("
                            + t + "). Bedrock usa pontinhos.");
                }
            }
        }
        return geyser;
    }

    /** Uma versão do Geyser que mudou algo por dentro: desliga e volta pros pontinhos, sem quebrar nada. */
    private void geyserFailed(Throwable t) {
        if (Boolean.TRUE.equals(geyser)) {
            plugin.getLogger().warning("Erro ao mostrar blocos fantasmas pelo Geyser (" + t + "). Bedrock volta a usar pontinhos.");
        }
        geyser = false;
        for (View v : views.values()) v.bedrockGhosts.clear();
    }

    private void syncBedrockGhosts(Player p, View v, List<Mark> wanted) {
        UUID id = p.getUniqueId();
        float scale = plugin.cfg().bedrockGhostScale();
        Set<Long> keep = new HashSet<>(wanted.size() * 2);
        List<Long> remove = new ArrayList<>();
        int spawns = 0;
        try {
            for (Mark m : wanted) {
                long key = BlockKey.of(m.x, m.y, m.z);
                BedrockGhost g = v.bedrockGhosts.get(key);
                if (g != null && g.data().equals(m.target)) {
                    keep.add(key);
                    continue;
                }
                if (spawns >= BEDROCK_SPAWNS_PER_UPDATE) continue; // o resto aparece nas próximas atualizações
                if (g != null && g.id() >= 0) remove.add(g.id());
                long eid = GeyserGhosts.spawn(id, m.x, m.y, m.z, m.target, scale);
                v.bedrockGhosts.put(key, new BedrockGhost(eid, m.target));
                keep.add(key);
                spawns++;
            }
            Iterator<Map.Entry<Long, BedrockGhost>> it = v.bedrockGhosts.entrySet().iterator();
            while (it.hasNext()) {
                Map.Entry<Long, BedrockGhost> e = it.next();
                if (!keep.contains(e.getKey())) {
                    if (e.getValue().id() >= 0) remove.add(e.getValue().id());
                    it.remove();
                }
            }
            GeyserGhosts.remove(id, remove);
        } catch (Throwable t) {
            geyserFailed(t);
        }
    }

    private void clearBedrockGhosts(UUID player, View v) {
        if (v.bedrockGhosts.isEmpty()) return;
        List<Long> ids = new ArrayList<>();
        for (BedrockGhost g : v.bedrockGhosts.values()) {
            if (g.id() >= 0) ids.add(g.id());
        }
        v.bedrockGhosts.clear();
        if (!Boolean.TRUE.equals(geyser)) return;
        try {
            GeyserGhosts.remove(player, ids);
        } catch (Throwable t) {
            geyserFailed(t);
        }
    }

    // ------------------------------------------------------------ action bar

    private void actionBar(Player p, View v) {
        Schematic s = prepare(p, v);
        if (s == null) return;
        Lang lang = plugin.lang();
        World world = p.getWorld();
        if (!world.getUID().equals(v.worldId)) {
            lang.bar(p, "build.bar-other-world");
            return;
        }
        // Anda pela linha de visão até achar um bloco da schematic ou um bloco sólido.
        Location eye = p.getEyeLocation();
        Vector dir = eye.getDirection();
        long last = Long.MIN_VALUE;
        for (double d = 0; d <= 12; d += 0.2) {
            int bx = (int) Math.floor(eye.getX() + dir.getX() * d);
            int by = (int) Math.floor(eye.getY() + dir.getY() * d);
            int bz = (int) Math.floor(eye.getZ() + dir.getZ() * d);
            long key = BlockKey.of(bx, by, bz);
            if (key == last) continue;
            last = key;
            if (by < world.getMinHeight() || by >= world.getMaxHeight()) break;
            Block b = world.getBlockAt(bx, by, bz);
            BlockData target = targetAt(v, s, bx, by, bz);
            if (target != null) {
                Component need = blockName(target.getMaterial());
                switch (classify(b, target)) {
                    case OK -> lang.bar(p, "build.bar-ok", "block", need);
                    case MISSING -> lang.bar(p, "build.bar-needs", "block", need);
                    case WRONG -> lang.bar(p, "build.bar-wrong", "block", blockName(b.getType()), "needs", need);
                    case WRONG_STATE -> lang.bar(p, "build.bar-wrong-state", "block", need);
                }
                return;
            }
            if (!SessionManager.isFreeSpace(b)) break;
        }
        if (v.missing == 0 && v.wrong == 0) {
            if (v.mode == Mode.LAYER) {
                lang.bar(p, "build.bar-layer-complete", "layer", v.layer + 1, "total", s.height());
            } else {
                lang.bar(p, "build.bar-complete");
                if (!v.announcedComplete) {
                    v.announcedComplete = true;
                    lang.send(p, "build.complete", "name", s.name());
                }
            }
        } else if (v.mode == Mode.LAYER) {
            lang.bar(p, "build.bar-layer", "layer", v.layer + 1, "total", s.height(), "missing", v.missing, "wrong", v.wrong);
        } else {
            lang.bar(p, "build.bar-full", "missing", v.missing, "wrong", v.wrong);
        }
    }

    /** Bloco da schematic naquela posição do mundo (null se fora dela, ar, ou fora da camada atual). */
    private static BlockData targetAt(View v, Schematic s, int wx, int wy, int wz) {
        int y = wy - v.ay;
        if (y < 0 || y >= s.height()) return null;
        if (v.mode == Mode.LAYER && y != v.layer) return null;
        int[] xz = v.cachedTransform.inverse(wx - v.ax, wz - v.az);
        int x = xz[0], z = xz[1];
        if (x < 0 || x >= s.width() || z < 0 || z >= s.length()) return null;
        return v.palette[s.blocks()[x + z * s.width() + y * s.width() * s.length()]];
    }

    private static Component blockName(Material m) {
        // Nome traduzido pelo próprio jogo, no idioma do cliente (Java e Bedrock).
        return Component.translatable(m.translationKey());
    }

    // ------------------------------------------------------------ comparação

    private static Status classify(Block b, BlockData target) {
        BlockData cur = b.getBlockData();
        if (cur.getMaterial() == target.getMaterial()) {
            return sameOrientation(cur, target) ? Status.OK : Status.WRONG_STATE;
        }
        return SessionManager.isFreeSpace(b) ? Status.MISSING : Status.WRONG;
    }

    /** Só compara o que o jogador controla ao colocar (pra onde vira, metade de cima/baixo, eixo). */
    private static boolean sameOrientation(BlockData a, BlockData b) {
        if (a instanceof Directional da && b instanceof Directional db && da.getFacing() != db.getFacing()) return false;
        if (a instanceof Rotatable ra && b instanceof Rotatable rb && ra.getRotation() != rb.getRotation()) return false;
        if (a instanceof Orientable oa && b instanceof Orientable ob && oa.getAxis() != ob.getAxis()) return false;
        if (a instanceof Slab sa && b instanceof Slab sb && sa.getType() != sb.getType()) return false;
        if (a instanceof Bisected ba && b instanceof Bisected bb && ba.getHalf() != bb.getHalf()) return false;
        return true;
    }

    // ------------------------------------------------------------ Bedrock

    /** Jogador do Bedrock (pelo Floodgate, ou pelo Geyser se não tiver Floodgate). */
    public static boolean isBedrock(Player p) {
        try {
            Class<?> api = Class.forName("org.geysermc.floodgate.api.FloodgateApi");
            Object instance = api.getMethod("getInstance").invoke(null);
            return (boolean) api.getMethod("isFloodgatePlayer", UUID.class).invoke(instance, p.getUniqueId());
        } catch (ReflectiveOperationException | LinkageError e) {
            // sem Floodgate: tenta o Geyser
        }
        if (Bukkit.getPluginManager().getPlugin("Geyser-Spigot") == null) return false;
        try {
            return GeyserGhosts.isBedrock(p.getUniqueId());
        } catch (Throwable t) {
            return false;
        }
    }
}
