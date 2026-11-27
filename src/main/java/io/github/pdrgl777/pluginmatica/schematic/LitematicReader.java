package io.github.pdrgl777.pluginmatica.schematic;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Lê arquivos .litematic (mod Litematica). Pode ter várias regiões; todas são juntadas numa
 * caixa só. Os estados dos blocos ficam num array de longs com bits "corridos" entre um long e outro
 * (formato próprio do Litematica, diferente do vanilla).
 */
final class LitematicReader {
    private static final String AIR = "minecraft:air";

    private record Region(int minX, int minY, int minZ, int sx, int sy, int sz, String[] palette, long[] states, int bits) {}

    private LitematicReader() {}

    static RawSchematic read(Path file, long maxVolume) throws IOException {
        Map<String, Object> root = NbtReader.readCompressed(file);
        if (!(root.get("Regions") instanceof Map<?, ?> regionsMap) || regionsMap.isEmpty()) {
            throw new IOException("litematic sem regiões");
        }

        List<Region> regions = new ArrayList<>();
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (Object value : regionsMap.values()) {
            if (!(value instanceof Map<?, ?> r)) continue;
            int[] pos = vec(r.get("Position"));
            int[] size = vec(r.get("Size"));
            // Tamanho negativo = a região cresce pro lado negativo a partir da posição.
            int rx = pos[0] + (size[0] < 0 ? size[0] + 1 : 0);
            int ry = pos[1] + (size[1] < 0 ? size[1] + 1 : 0);
            int rz = pos[2] + (size[2] < 0 ? size[2] + 1 : 0);
            int sx = Math.abs(size[0]), sy = Math.abs(size[1]), sz = Math.abs(size[2]);
            if (sx == 0 || sy == 0 || sz == 0) continue;
            if ((long) sx * sy * sz > maxVolume) {
                throw new IOException("região grande demais (" + sx + "x" + sy + "x" + sz + ")");
            }

            if (!(r.get("BlockStatePalette") instanceof List<?> palList) || palList.isEmpty()) {
                throw new IOException("região sem palette");
            }
            String[] palette = new String[palList.size()];
            for (int i = 0; i < palette.length; i++) {
                palette[i] = stateString(palList.get(i));
            }
            if (!(r.get("BlockStates") instanceof long[] states)) {
                throw new IOException("região sem blocos");
            }
            int bits = Math.max(2, Integer.SIZE - Integer.numberOfLeadingZeros(palette.length - 1));
            long needed = ((long) sx * sy * sz * bits + 63) / 64;
            if (states.length < needed) {
                throw new IOException("dados de blocos truncados");
            }
            regions.add(new Region(rx, ry, rz, sx, sy, sz, palette, states, bits));
            minX = Math.min(minX, rx);
            minY = Math.min(minY, ry);
            minZ = Math.min(minZ, rz);
            maxX = Math.max(maxX, rx + sx - 1);
            maxY = Math.max(maxY, ry + sy - 1);
            maxZ = Math.max(maxZ, rz + sz - 1);
        }
        if (regions.isEmpty()) {
            throw new IOException("litematic vazia");
        }

        int w = maxX - minX + 1, h = maxY - minY + 1, l = maxZ - minZ + 1;
        long volume = (long) w * h * l;
        if (volume > maxVolume) {
            throw new IOException("grande demais (" + w + "x" + h + "x" + l + "), limite max-volume=" + maxVolume);
        }

        List<String> palette = new ArrayList<>();
        Map<String, Integer> paletteIndex = new HashMap<>();
        palette.add(AIR);
        paletteIndex.put(AIR, 0);
        int[] blocks = new int[(int) volume];

        for (Region r : regions) {
            int[] local = new int[r.palette.length];
            for (int i = 0; i < r.palette.length; i++) {
                String st = r.palette[i];
                if (isAir(st)) {
                    local[i] = -1;
                } else {
                    local[i] = paletteIndex.computeIfAbsent(st, k -> {
                        palette.add(k);
                        return palette.size() - 1;
                    });
                }
            }
            long mask = (1L << r.bits) - 1;
            int ox = r.minX - minX, oy = r.minY - minY, oz = r.minZ - minZ;
            long index = 0;
            for (int y = 0; y < r.sy; y++) {
                for (int z = 0; z < r.sz; z++) {
                    for (int x = 0; x < r.sx; x++, index++) {
                        int v = (int) get(r.states, index, r.bits, mask);
                        if (v >= local.length) throw new IOException("índice de palette inválido: " + v);
                        int g = local[v];
                        if (g < 0) continue;
                        int dx = ox + x, dy = oy + y, dz = oz + z;
                        blocks[dx + dz * w + dy * w * l] = g;
                    }
                }
            }
        }
        return new RawSchematic(w, h, l, palette.toArray(new String[0]), blocks);
    }

    /** Mesmo algoritmo do LitematicaBitArray. */
    static long get(long[] data, long index, int bits, long mask) {
        long startOffset = index * bits;
        int start = (int) (startOffset >> 6);
        int end = (int) (((index + 1) * bits - 1) >> 6);
        int bitOffset = (int) (startOffset & 0x3F);
        if (start == end) {
            return (data[start] >>> bitOffset) & mask;
        }
        int endOffset = 64 - bitOffset;
        return ((data[start] >>> bitOffset) | (data[end] << endOffset)) & mask;
    }

    private static boolean isAir(String st) {
        return st.equals(AIR) || st.equals("minecraft:cave_air") || st.equals("minecraft:void_air");
    }

    private static String stateString(Object entry) throws IOException {
        if (!(entry instanceof Map<?, ?> m) || !(m.get("Name") instanceof String name)) {
            throw new IOException("entrada de palette inválida");
        }
        if (!(m.get("Properties") instanceof Map<?, ?> props) || props.isEmpty()) {
            return name;
        }
        StringBuilder sb = new StringBuilder(name).append('[');
        boolean first = true;
        for (Map.Entry<?, ?> e : new TreeMap<>(props).entrySet()) {
            if (!first) sb.append(',');
            sb.append(e.getKey()).append('=').append(e.getValue());
            first = false;
        }
        return sb.append(']').toString();
    }

    private static int[] vec(Object o) throws IOException {
        if (!(o instanceof Map<?, ?> m) || !(m.get("x") instanceof Number x)
                || !(m.get("y") instanceof Number y) || !(m.get("z") instanceof Number z)) {
            throw new IOException("vetor inválido");
        }
        return new int[] {x.intValue(), y.intValue(), z.intValue()};
    }
}
