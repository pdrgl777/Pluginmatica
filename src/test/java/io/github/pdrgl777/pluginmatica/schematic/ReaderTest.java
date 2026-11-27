package io.github.pdrgl777.pluginmatica.schematic;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ReaderTest {
    @TempDir
    Path tmp;

    // ------------------------------------------------------------ bit array do Litematica

    static long[] pack(int[] values, int bits) {
        long[] out = new long[(int) (((long) values.length * bits + 63) / 64)];
        for (int i = 0; i < values.length; i++) {
            long start = (long) i * bits;
            int idx = (int) (start >> 6);
            int off = (int) (start & 63);
            out[idx] |= ((long) values[i]) << off;
            if (off + bits > 64) out[idx + 1] |= ((long) values[i]) >>> (64 - off);
        }
        return out;
    }

    @Test
    void bitArrayCrossesLongBoundaries() {
        int bits = 5;
        int[] values = new int[100];
        for (int i = 0; i < values.length; i++) values[i] = (i * 7) % 32;
        long[] data = pack(values, bits);
        for (int i = 0; i < values.length; i++) {
            assertEquals(values[i], LitematicReader.get(data, i, bits, (1L << bits) - 1), "índice " + i);
        }
    }

    // ------------------------------------------------------------ arquivo .litematic completo

    @Test
    void readsLitematicWithTwoRegionsAndNegativeSize() throws IOException {
        // Região A: 2x1x1 em (0,0,0): pedra, terra.
        Map<String, Object> a = region(vec(0, 0, 0), vec(2, 1, 1),
                List.of(block("minecraft:air"), block("minecraft:stone"), block("minecraft:dirt")),
                pack(new int[] {1, 2}, 2));
        // Região B: tamanho -1 em x a partir de (3,1,0) = só o bloco (3,1,0): escada com propriedades.
        Map<String, Object> stairs = new LinkedHashMap<>();
        stairs.put("Name", "minecraft:oak_stairs");
        stairs.put("Properties", Map.of("facing", "east", "half", "bottom"));
        Map<String, Object> b = region(vec(3, 1, 0), vec(-1, 1, 1),
                List.of(block("minecraft:air"), stairs), pack(new int[] {1}, 2));

        Map<String, Object> regions = new LinkedHashMap<>();
        regions.put("A", a);
        regions.put("B", b);
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("Version", 6);
        root.put("Regions", regions);
        Path file = tmp.resolve("casa.litematic");
        writeNbt(file, root);

        RawSchematic raw = RawSchematic.load(file, 1_000_000);
        assertEquals(4, raw.width());
        assertEquals(2, raw.height());
        assertEquals(1, raw.length());
        assertEquals("minecraft:stone", at(raw, 0, 0, 0));
        assertEquals("minecraft:dirt", at(raw, 1, 0, 0));
        assertEquals("minecraft:air", at(raw, 2, 0, 0));
        assertEquals("minecraft:oak_stairs[facing=east,half=bottom]", at(raw, 3, 1, 0));
    }

    @Test
    void readsSpongeV3() throws IOException {
        Map<String, Object> palette = new LinkedHashMap<>();
        palette.put("minecraft:air", 0);
        palette.put("minecraft:stone", 1);
        Map<String, Object> blocks = new LinkedHashMap<>();
        blocks.put("Palette", palette);
        blocks.put("Data", new byte[] {1, 0, 0, 1}); // varints de 1 byte
        Map<String, Object> s = new LinkedHashMap<>();
        s.put("Version", 3);
        s.put("Width", (short) 2);
        s.put("Height", (short) 2);
        s.put("Length", (short) 1);
        s.put("Blocks", blocks);
        Path file = tmp.resolve("torre.schem");
        writeNbt(file, Map.of("Schematic", s));

        RawSchematic raw = RawSchematic.load(file, 1_000_000);
        assertEquals("minecraft:stone", at(raw, 0, 0, 0));
        assertEquals("minecraft:air", at(raw, 1, 0, 0));
        assertEquals("minecraft:air", at(raw, 0, 1, 0));
        assertEquals("minecraft:stone", at(raw, 1, 1, 0));
    }

    private static String at(RawSchematic r, int x, int y, int z) {
        return r.palette()[r.blocks()[x + z * r.width() + y * r.width() * r.length()]];
    }

    private static Map<String, Object> region(Map<String, Object> pos, Map<String, Object> size,
                                              List<Map<String, Object>> palette, long[] states) {
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("Position", pos);
        r.put("Size", size);
        r.put("BlockStatePalette", palette);
        r.put("BlockStates", states);
        return r;
    }

    private static Map<String, Object> vec(int x, int y, int z) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("x", x);
        m.put("y", y);
        m.put("z", z);
        return m;
    }

    private static Map<String, Object> block(String name) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("Name", name);
        return m;
    }

    // ------------------------------------------------------------ escritor NBT mínimo (só pro teste)

    private static void writeNbt(Path file, Map<String, Object> root) throws IOException {
        try (DataOutputStream out = new DataOutputStream(new GZIPOutputStream(Files.newOutputStream(file)))) {
            out.writeByte(10);
            out.writeUTF("");
            writeCompound(out, root);
        }
    }

    private static void writeCompound(DataOutputStream out, Map<?, ?> map) throws IOException {
        for (Map.Entry<?, ?> e : map.entrySet()) {
            out.writeByte(type(e.getValue()));
            out.writeUTF(e.getKey().toString());
            writePayload(out, e.getValue());
        }
        out.writeByte(0);
    }

    private static int type(Object v) {
        if (v instanceof Short) return 2;
        if (v instanceof Integer) return 3;
        if (v instanceof byte[]) return 7;
        if (v instanceof String) return 8;
        if (v instanceof List) return 9;
        if (v instanceof Map) return 10;
        if (v instanceof long[]) return 12;
        throw new IllegalArgumentException(String.valueOf(v));
    }

    private static void writePayload(DataOutputStream out, Object v) throws IOException {
        if (v instanceof Short s) out.writeShort(s);
        else if (v instanceof Integer i) out.writeInt(i);
        else if (v instanceof byte[] b) {
            out.writeInt(b.length);
            out.write(b);
        } else if (v instanceof String s) out.writeUTF(s);
        else if (v instanceof List<?> list) {
            out.writeByte(list.isEmpty() ? 0 : type(list.get(0)));
            out.writeInt(list.size());
            for (Object o : list) writePayload(out, o);
        } else if (v instanceof Map<?, ?> m) writeCompound(out, m);
        else if (v instanceof long[] l) {
            out.writeInt(l.length);
            for (long x : l) out.writeLong(x);
        }
    }
}
