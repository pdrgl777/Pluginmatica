package io.github.pdrgl777.pluginmatica;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

/** Garante que pt.yml e en.yml têm as mesmas chaves e que toda chave usada no código existe. */
class LangFilesTest {
    private static final Pattern KEY = Pattern.compile(
            "\"((?:prefix|lang|word|cmd|help|reload|restoreall|schem|list|select|tool|place|rotate|mirror|paste|undo|protect|info|build|layer|zone|materials|download|config)(?:\\.[a-z0-9-]+)+)\"");

    private static YamlConfiguration load(String code) {
        return YamlConfiguration.loadConfiguration(new InputStreamReader(
                LangFilesTest.class.getResourceAsStream("/lang/" + code + ".yml"), StandardCharsets.UTF_8));
    }

    private static Set<String> leaves(YamlConfiguration y) {
        Set<String> out = new TreeSet<>();
        for (String k : y.getKeys(true)) {
            if (!y.isConfigurationSection(k)) out.add(k);
        }
        return out;
    }

    @Test
    void bothLanguagesHaveTheSameKeys() {
        assertEquals(leaves(load("pt")), leaves(load("en")));
    }

    @Test
    void everyKeyUsedInCodeExists() throws IOException {
        Set<String> pt = leaves(load("pt"));
        Set<String> missing = new TreeSet<>();
        try (Stream<Path> files = Files.walk(Path.of("src/main/java"))) {
            for (Path f : files.filter(p -> p.toString().endsWith(".java"))
                    .filter(p -> !p.endsWith("PluginConfig.java")) // chaves da config.yml, não de idioma
                    .toList()) {
                Matcher m = KEY.matcher(Files.readString(f));
                while (m.find()) {
                    if (!pt.contains(m.group(1))) missing.add(m.group(1) + " (" + f.getFileName() + ")");
                }
            }
        }
        assertTrue(missing.isEmpty(), "chaves faltando: " + missing);
    }
}
