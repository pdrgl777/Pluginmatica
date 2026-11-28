package io.github.pdrgl777.pluginmatica;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** A tabela do plugin (bedrock_ghosts.txt) e o pacote da extensão do Geyser têm que bater. */
class BedrockPackTest {
    private static final Path PACK = Path.of("geyser-extension/src/main/pack");

    private static JsonObject json(String rel) throws IOException {
        return JsonParser.parseString(Files.readString(PACK.resolve(rel))).getAsJsonObject();
    }

    @Test
    void tableAndPackMatch() throws IOException {
        Map<String, Integer> table = new HashMap<>();
        for (String line : Files.readAllLines(Path.of("src/main/resources/bedrock_ghosts.txt"))) {
            if (line.isBlank() || line.startsWith("#")) continue;
            String[] parts = line.split(" ");
            table.put(parts[0], Integer.parseInt(parts[1]));
        }
        assertFalse(table.isEmpty());
        for (String common : List.of("stone", "grass_block", "oak_planks", "oak_log", "cobblestone", "glass", "oak_stairs")) {
            assertTrue(table.containsKey(common), "sem textura: " + common);
        }

        JsonObject desc = json("entity/pluginmatica_ghost.entity.json")
                .getAsJsonObject("minecraft:client_entity").getAsJsonObject("description");
        assertEquals("pluginmatica:ghost", desc.get("identifier").getAsString());
        JsonObject textures = desc.getAsJsonObject("textures");

        JsonObject controllers = json("render_controllers/pluginmatica_ghost.render_controllers.json")
                .getAsJsonObject("render_controllers");
        int size = -1;
        for (String face : List.of("up", "down", "side")) {
            JsonArray arr = controllers.getAsJsonObject("controller.render.pluginmatica.ghost_" + face)
                    .getAsJsonObject("arrays").getAsJsonObject("textures").getAsJsonArray("Array." + face);
            if (size < 0) size = arr.size();
            assertEquals(size, arr.size(), "faces com tamanhos diferentes");
            for (var e : arr) {
                String name = e.getAsString().substring("Texture.".length());
                assertTrue(textures.has(name), "textura não definida: " + name);
            }
        }
        int max = table.values().stream().mapToInt(Integer::intValue).max().orElseThrow();
        assertTrue(max < size, "índice " + max + " fora do pacote (" + size + ")");
        assertTrue(json("manifest.json").has("header"));
    }
}
