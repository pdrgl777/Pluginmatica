package io.github.pdrgl777.pluginmatica.schematic;

import io.github.pdrgl777.pluginmatica.PluginmaticaPlugin;
import io.github.pdrgl777.pluginmatica.lang.Lang;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Locale;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;

/**
 * /sch baixar &lt;link&gt; [nome]: baixa uma schematic da internet pra pasta de schematics.
 *
 * <ul>
 *   <li>só aceita link http/https terminado em .schem ou .litematic (senão nem baixa);</li>
 *   <li>não acessa endereços da rede local/do próprio servidor (nem por redirecionamento);</li>
 *   <li>tem limite de tamanho, confere se o arquivo é mesmo uma schematic e só então põe na pasta.</li>
 * </ul>
 */
public final class Downloader {
    private static final int MAX_REDIRECTS = 5;

    /** Erro com chave de mensagem (lang). */
    private static final class Fail extends Exception {
        final String key;
        final Object[] args;

        Fail(String key, Object... args) {
            super(key);
            this.key = key;
            this.args = args;
        }
    }

    private final PluginmaticaPlugin plugin;
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NEVER) // seguimos na mão, conferindo cada endereço
            .build();

    public Downloader(PluginmaticaPlugin plugin) {
        this.plugin = plugin;
    }

    /** Extensão (.schem/.litematic) do link, olhando só o caminho (sem ?query), ou null. */
    static String extensionOf(URI uri) {
        String path = uri.getPath();
        if (path == null) return null;
        String lower = path.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".schem")) return ".schem";
        if (lower.endsWith(".litematic")) return ".litematic";
        return null;
    }

    public void download(CommandSender sender, String link, String nameArg) {
        Lang lang = plugin.lang();
        URI uri;
        try {
            uri = new URI(link.trim());
        } catch (URISyntaxException e) {
            lang.send(sender, "download.bad-url");
            return;
        }
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        if (!scheme.equals("http") && !scheme.equals("https") || uri.getHost() == null) {
            lang.send(sender, "download.bad-url");
            return;
        }
        String ext = extensionOf(uri);
        if (ext == null) {
            lang.send(sender, "download.bad-extension");
            return;
        }
        String base = nameArg != null ? nameArg : Path.of(uri.getPath()).getFileName().toString();
        String name = SchematicRegistry.keyOf(Path.of(base.toLowerCase(Locale.ROOT).endsWith(ext) ? base : base + ext));
        if (name.isBlank()) name = "download";
        Path folder = plugin.registry().folder();
        Path target = folder.resolve(name + ext);
        if (plugin.registry().get(name) != null || Files.exists(folder.resolve(name + ".schem"))
                || Files.exists(folder.resolve(name + ".litematic"))) {
            lang.send(sender, "download.exists", "name", name);
            return;
        }
        long maxBytes = plugin.cfg().downloadMaxBytes();
        long maxVolume = plugin.cfg().maxVolume();
        Path tmpDir = plugin.getDataFolder().toPath().resolve("downloads-tmp");
        String finalName = name;
        lang.send(sender, "download.started", "name", name);
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            Path tmp = null;
            try {
                Files.createDirectories(tmpDir);
                tmp = tmpDir.resolve(UUID.randomUUID() + ext);
                fetch(uri, tmp, maxBytes);
                try {
                    RawSchematic.load(tmp, maxVolume); // é mesmo uma schematic?
                } catch (IOException | RuntimeException e) {
                    throw new Fail("download.not-schematic", "error", String.valueOf(e.getMessage()));
                }
                try {
                    Files.move(tmp, target); // a pasta é vigiada: a schematic carrega sozinha
                } catch (FileAlreadyExistsException e) {
                    throw new Fail("download.exists", "name", finalName);
                }
                Bukkit.getScheduler().runTask(plugin, () -> {
                    plugin.actionLog().log("download " + finalName + ext + " de " + uri.getHost() + " por " + sender.getName());
                    lang.send(sender, "download.done", "name", finalName);
                });
            } catch (Fail f) {
                Bukkit.getScheduler().runTask(plugin, () -> lang.send(sender, f.key, f.args));
            } catch (IOException | InterruptedException | RuntimeException e) {
                if (e instanceof InterruptedException) Thread.currentThread().interrupt();
                String msg = e.getClass().getSimpleName() + (e.getMessage() == null ? "" : ": " + e.getMessage());
                Bukkit.getScheduler().runTask(plugin, () -> lang.send(sender, "download.failed", "error", msg));
            } finally {
                if (tmp != null) {
                    try {
                        Files.deleteIfExists(tmp);
                    } catch (IOException ignored) {
                        // fica pra próxima
                    }
                }
            }
        });
    }

    private void fetch(URI start, Path out, long maxBytes) throws Fail, IOException, InterruptedException {
        URI uri = start;
        for (int hop = 0; hop <= MAX_REDIRECTS; hop++) {
            checkHost(uri);
            HttpRequest req = HttpRequest.newBuilder(uri)
                    .timeout(Duration.ofSeconds(60))
                    .header("User-Agent", "Pluginmatica-Downloader")
                    .GET().build();
            HttpResponse<InputStream> res = http.send(req, HttpResponse.BodyHandlers.ofInputStream());
            int code = res.statusCode();
            if (code >= 300 && code < 400) {
                res.body().close();
                String loc = res.headers().firstValue("Location").orElseThrow(() -> new Fail("download.failed", "error", "HTTP " + code));
                uri = uri.resolve(loc);
                String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
                if (!scheme.equals("http") && !scheme.equals("https")) throw new Fail("download.bad-url");
                continue;
            }
            if (code != 200) {
                res.body().close();
                throw new Fail("download.failed", "error", "HTTP " + code);
            }
            long declared = res.headers().firstValueAsLong("Content-Length").orElse(-1);
            if (declared > maxBytes) {
                res.body().close();
                throw new Fail("download.too-big", "max", maxBytes / (1024 * 1024));
            }
            try (InputStream in = res.body(); OutputStream os = Files.newOutputStream(out)) {
                byte[] buf = new byte[16384];
                long total = 0;
                int first = -1, second = -1;
                int n;
                while ((n = in.read(buf)) > 0) {
                    if (total == 0) {
                        first = buf[0] & 0xFF;
                        second = n > 1 ? buf[1] & 0xFF : -1;
                    }
                    total += n;
                    if (total > maxBytes) throw new Fail("download.too-big", "max", maxBytes / (1024 * 1024));
                    os.write(buf, 0, n);
                }
                // .schem e .litematic são NBT compactado com gzip (começa com 1f 8b).
                if (first != 0x1F || second != 0x8B) throw new Fail("download.not-schematic", "error", "not gzip");
            }
            return;
        }
        throw new Fail("download.failed", "error", "too many redirects");
    }

    /** Recusa endereços locais/privados (o servidor não pode ser usado pra acessar a própria rede). */
    private static void checkHost(URI uri) throws Fail {
        String host = uri.getHost();
        if (host == null) throw new Fail("download.bad-url");
        InetAddress[] all;
        try {
            all = InetAddress.getAllByName(host);
        } catch (IOException e) {
            throw new Fail("download.failed", "error", "host " + host);
        }
        for (InetAddress a : all) {
            if (isPrivate(a)) throw new Fail("download.private-host");
        }
    }

    static boolean isPrivate(InetAddress a) {
        if (a.isAnyLocalAddress() || a.isLoopbackAddress() || a.isLinkLocalAddress()
                || a.isSiteLocalAddress() || a.isMulticastAddress()) return true;
        byte[] b = a.getAddress();
        if (a instanceof Inet4Address) {
            int b0 = b[0] & 0xFF, b1 = b[1] & 0xFF;
            return b0 == 0 || (b0 == 100 && b1 >= 64 && b1 < 128) // 100.64.0.0/10 (CGNAT)
                    || (b0 == 192 && b1 == 0 && (b[2] & 0xFF) == 0) || b0 >= 240;
        }
        if (a instanceof Inet6Address) {
            return (b[0] & 0xFE) == 0xFC; // fc00::/7 (rede local IPv6)
        }
        return false;
    }
}
