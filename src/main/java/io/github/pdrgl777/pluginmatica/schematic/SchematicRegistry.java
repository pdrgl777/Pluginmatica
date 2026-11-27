package io.github.pdrgl777.pluginmatica.schematic;

import io.github.pdrgl777.pluginmatica.PluginmaticaPlugin;
import io.github.pdrgl777.pluginmatica.util.Msg;
import java.io.IOException;
import java.nio.file.ClosedWatchServiceException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardWatchEventKinds;
import java.nio.file.WatchEvent;
import java.nio.file.WatchKey;
import java.nio.file.WatchService;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

/**
 * Guarda as schematics da pasta e recarrega sozinho quando um arquivo muda (sem reiniciar o servidor).
 * O mapa só é alterado na main thread; leitura de disco acontece em thread assíncrona.
 */
public final class SchematicRegistry {
    private static final String[] EXTS = {".schem", ".litematic"};
    private static final long DEBOUNCE_MS = 1500;

    private final PluginmaticaPlugin plugin;
    private final Path folder;
    private final Map<String, Schematic> loaded = new HashMap<>();
    private final Map<String, Long> pending = new ConcurrentHashMap<>();
    private WatchService watcher;
    private Thread watchThread;
    private BukkitTask debounceTask;

    public SchematicRegistry(PluginmaticaPlugin plugin) {
        this.plugin = plugin;
        this.folder = plugin.getDataFolder().toPath().resolve("schematics");
    }

    public Path folder() {
        return folder;
    }

    public Schematic get(String name) {
        return name == null ? null : loaded.get(name.toLowerCase(Locale.ROOT));
    }

    public Collection<String> names() {
        return Collections.unmodifiableSet(new TreeSet<>(loaded.keySet()));
    }

    public static String keyOf(Path file) {
        String n = file.getFileName().toString().toLowerCase(Locale.ROOT);
        for (String ext : EXTS) {
            if (n.endsWith(ext)) {
                n = n.substring(0, n.length() - ext.length());
                break;
            }
        }
        return n.replaceAll("[^a-z0-9_-]", "_");
    }

    private static boolean isSchem(Path p) {
        String n = p.getFileName().toString().toLowerCase(Locale.ROOT);
        for (String ext : EXTS) {
            if (n.endsWith(ext)) return true;
        }
        return false;
    }

    /** Recarrega a pasta inteira. O callback roda na main thread com quantas foram carregadas. */
    public void loadAll(Consumer<Integer> done) {
        try {
            Files.createDirectories(folder);
        } catch (IOException e) {
            plugin.getLogger().severe("Não consegui criar a pasta de schematics: " + e.getMessage());
        }
        long maxVolume = plugin.cfg().maxVolume();
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            List<Path> files = new ArrayList<>();
            try (Stream<Path> s = Files.list(folder)) {
                s.filter(Files::isRegularFile).filter(SchematicRegistry::isSchem).forEach(files::add);
            } catch (IOException e) {
                plugin.getLogger().warning("Não consegui listar a pasta de schematics: " + e.getMessage());
            }
            Map<String, RawSchematic> raws = new HashMap<>();
            for (Path f : files) {
                try {
                    raws.put(keyOf(f), RawSchematic.load(f, maxVolume));
                } catch (IOException | RuntimeException e) {
                    plugin.getLogger().warning("Schematic " + f.getFileName() + " ignorada: " + e.getMessage());
                }
            }
            Bukkit.getScheduler().runTask(plugin, () -> {
                loaded.clear();
                raws.forEach((name, raw) -> put(name, raw, false));
                done.accept(loaded.size());
            });
        });
    }

    private void put(String name, RawSchematic raw, boolean announce) {
        Schematic s = Schematic.resolve(name, raw, plugin.cfg().blacklist());
        loaded.put(name, s);
        if (s.unknownStates() > 0) {
            plugin.getLogger().warning("Schematic " + name + ": " + s.unknownStates()
                    + " tipo(s) de bloco desconhecido(s) nessa versão foram ignorados.");
        }
        if (announce) {
            notifyAdmins("<green>Schematic <yellow>" + Msg.esc(name) + "</yellow> (re)carregada: "
                    + s.dimensions() + ", " + s.nonAir() + " blocos.</green>");
        }
    }

    public void startWatching() {
        try {
            Files.createDirectories(folder);
            watcher = FileSystems.getDefault().newWatchService();
            folder.register(watcher, StandardWatchEventKinds.ENTRY_CREATE,
                    StandardWatchEventKinds.ENTRY_MODIFY, StandardWatchEventKinds.ENTRY_DELETE);
        } catch (IOException e) {
            plugin.getLogger().warning("Hot reload desativado (não consegui observar a pasta): " + e.getMessage());
            return;
        }
        watchThread = new Thread(this::watchLoop, "Pluginmatica-Watcher");
        watchThread.setDaemon(true);
        watchThread.start();
        // Espera o arquivo parar de mudar por um tempo antes de ler (cópia de arquivo grande dispara vários eventos).
        debounceTask = Bukkit.getScheduler().runTaskTimerAsynchronously(plugin, this::processPending, 20L, 20L);
    }

    private void watchLoop() {
        try {
            while (!Thread.currentThread().isInterrupted()) {
                WatchKey key = watcher.take();
                for (WatchEvent<?> ev : key.pollEvents()) {
                    if (ev.context() instanceof Path p && isSchem(p)) {
                        pending.put(p.getFileName().toString(), System.currentTimeMillis());
                    }
                }
                if (!key.reset()) break;
            }
        } catch (InterruptedException | ClosedWatchServiceException ignored) {
            // plugin desligando
        }
    }

    private void processPending() {
        long now = System.currentTimeMillis();
        Set<String> ready = new HashSet<>();
        pending.forEach((file, ts) -> {
            if (now - ts >= DEBOUNCE_MS) ready.add(file);
        });
        for (String file : ready) {
            Long ts = pending.get(file);
            if (ts == null || !pending.remove(file, ts)) continue;
            Path path = folder.resolve(file);
            String name = keyOf(path);
            if (!Files.exists(path)) {
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (loaded.remove(name) != null) {
                        notifyAdmins("<yellow>Schematic " + Msg.esc(name) + " removida da pasta.</yellow>");
                    }
                });
                continue;
            }
            try {
                RawSchematic raw = RawSchematic.load(path, plugin.cfg().maxVolume());
                Bukkit.getScheduler().runTask(plugin, () -> put(name, raw, true));
            } catch (IOException | RuntimeException e) {
                plugin.getLogger().warning("Schematic " + file + " ignorada: " + e.getMessage());
            }
        }
    }

    private void notifyAdmins(String miniMessage) {
        plugin.getLogger().info(stripTags(miniMessage));
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.hasPermission("pluginmatica.admin")) Msg.send(p, miniMessage);
        }
    }

    private static String stripTags(String mm) {
        return net.kyori.adventure.text.minimessage.MiniMessage.miniMessage().stripTags(mm);
    }

    public void stopWatching() {
        if (debounceTask != null) debounceTask.cancel();
        if (watcher != null) {
            try {
                watcher.close();
            } catch (IOException ignored) {
                // nada a fazer
            }
        }
        if (watchThread != null) watchThread.interrupt();
    }
}
