package io.github.pdrgl777.pluginmatica.schematic;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Map;

/**
 * Schematic lida do disco, ainda com a palette em texto. Pode ser criada fora da main thread.
 * Suporta o formato Sponge v2 e v3 (.schem do WorldEdit/FAWE).
 */
record RawSchematic(int width, int height, int length, String[] palette, int[] blocks) {

    /** Escolhe o leitor pela extensão: .litematic (Litematica) ou .schem (WorldEdit/Sponge). */
    static RawSchematic load(Path file, long maxVolume) throws IOException {
        String name = file.getFileName().toString().toLowerCase(java.util.Locale.ROOT);
        return name.endsWith(".litematic") ? LitematicReader.read(file, maxVolume) : readSponge(file, maxVolume);
    }

    static RawSchematic readSponge(Path file, long maxVolume) throws IOException {
        Map<String, Object> root = NbtReader.readCompressed(file);
        Map<String, Object> s = root.get("Schematic") instanceof Map<?, ?> inner ? cast(inner) : root;

        int version = s.get("Version") instanceof Number n ? n.intValue() : 2;
        int w = unsignedShort(s.get("Width"));
        int h = unsignedShort(s.get("Height"));
        int l = unsignedShort(s.get("Length"));
        long volume = (long) w * h * l;
        if (volume <= 0) {
            throw new IOException("dimensões inválidas");
        }
        if (volume > maxVolume) {
            throw new IOException("grande demais (" + w + "x" + h + "x" + l + "), limite max-volume=" + maxVolume);
        }

        Object paletteObj;
        Object dataObj;
        if (version >= 3) {
            if (!(s.get("Blocks") instanceof Map<?, ?> blocks)) {
                throw new IOException("schematic v3 sem blocos");
            }
            paletteObj = blocks.get("Palette");
            dataObj = blocks.get("Data");
        } else {
            paletteObj = s.get("Palette");
            dataObj = s.get("BlockData");
        }
        if (!(paletteObj instanceof Map<?, ?> paletteMap) || !(dataObj instanceof byte[] data)) {
            throw new IOException("formato não suportado (use .schem do WorldEdit/Sponge)");
        }

        int maxIndex = -1;
        for (Object v : paletteMap.values()) {
            if (v instanceof Number n) maxIndex = Math.max(maxIndex, n.intValue());
        }
        if (maxIndex < 0 || maxIndex > 1_000_000) {
            throw new IOException("palette inválida");
        }
        String[] palette = new String[maxIndex + 1];
        for (Map.Entry<?, ?> e : paletteMap.entrySet()) {
            if (e.getValue() instanceof Number n && n.intValue() >= 0) {
                palette[n.intValue()] = String.valueOf(e.getKey());
            }
        }

        int[] blocks = new int[(int) volume];
        int pos = 0;
        for (int i = 0; i < blocks.length; i++) {
            int value = 0;
            int shift = 0;
            byte b;
            do {
                if (pos >= data.length) {
                    throw new IOException("dados de blocos truncados");
                }
                b = data[pos++];
                value |= (b & 0x7F) << shift;
                shift += 7;
                if (shift > 35) {
                    throw new IOException("varint inválido");
                }
            } while ((b & 0x80) != 0);
            if (value < 0 || value > maxIndex) {
                throw new IOException("índice de palette inválido: " + value);
            }
            blocks[i] = value;
        }
        return new RawSchematic(w, h, l, palette, blocks);
    }

    private static int unsignedShort(Object o) throws IOException {
        if (!(o instanceof Number n)) {
            throw new IOException("dimensão ausente");
        }
        return n.intValue() & 0xFFFF;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> cast(Map<?, ?> m) {
        return (Map<String, Object>) m;
    }
}
