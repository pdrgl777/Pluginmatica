package io.github.pdrgl777.pluginmatica.util;

/** Empacota uma posição de bloco num long (mesmo layout do BlockPos do vanilla: 26 bits X, 26 bits Z, 12 bits Y). */
public final class BlockKey {
    private BlockKey() {}

    public static long of(int x, int y, int z) {
        return ((long) (x & 0x3FFFFFF) << 38) | ((long) (z & 0x3FFFFFF) << 12) | (y & 0xFFF);
    }

    public static int x(long key) {
        return (int) (key >> 38);
    }

    public static int y(long key) {
        return (int) (key << 52 >> 52);
    }

    public static int z(long key) {
        return (int) (key << 26 >> 38);
    }
}
