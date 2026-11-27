package io.github.pdrgl777.pluginmatica.util;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;

/** Registro de tudo que foi colado/removido, pra staff conseguir apurar denúncias. */
public final class ActionLog {
    private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final Path file;
    private final Logger logger;
    private final ExecutorService writer = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "Pluginmatica-Log");
        t.setDaemon(true);
        return t;
    });

    public ActionLog(Path file, Logger logger) {
        this.file = file;
        this.logger = logger;
    }

    public void log(String line) {
        String text = LocalDateTime.now().format(FMT) + " " + line + System.lineSeparator();
        writer.execute(() -> {
            try {
                Files.createDirectories(file.getParent());
                Files.writeString(file, text, StandardCharsets.UTF_8,
                        StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            } catch (IOException e) {
                logger.warning("Não consegui escrever no log: " + e.getMessage());
            }
        });
    }

    public void close() {
        writer.shutdown();
        try {
            writer.awaitTermination(3, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
