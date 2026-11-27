package io.github.pdrgl777.pluginmatica.paste;

import org.bukkit.block.data.BlockData;
import org.bukkit.block.structure.Mirror;
import org.bukkit.block.structure.StructureRotation;

/**
 * Rotação (0..3 = 0°, 90°, 180°, 270° no sentido horário visto de cima) e espelho no eixo X.
 * Igual ao vanilla: primeiro espelha, depois gira. Gira as posições E os estados (escada, porta...).
 */
public record Transform(int rotation, boolean mirror) {
    public static final Transform NONE = new Transform(0, false);

    public Transform {
        rotation = Math.floorMod(rotation, 4);
    }

    public Transform rotated(int steps) {
        return new Transform(rotation + steps, mirror);
    }

    public Transform mirrored() {
        return new Transform(rotation, !mirror);
    }

    public int degrees() {
        return rotation * 90;
    }

    // Igual ao Litematica: o canto (0,0) da schematic fica sempre no bloco clicado e ela gira em volta dele.

    public int tx(int x, int z) {
        int mx = mirror ? -x : x;
        return switch (rotation) {
            case 1 -> -z;
            case 2 -> -mx;
            case 3 -> z;
            default -> mx;
        };
    }

    public int tz(int x, int z) {
        int mx = mirror ? -x : x;
        return switch (rotation) {
            case 1 -> mx;
            case 2 -> -z;
            case 3 -> -mx;
            default -> z;
        };
    }

    /** {minX, minZ, maxX, maxZ} da área ocupada, relativo ao bloco clicado. */
    public int[] bounds(int w, int l) {
        int minX = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (int x : new int[] {0, w - 1}) {
            for (int z : new int[] {0, l - 1}) {
                minX = Math.min(minX, tx(x, z));
                maxX = Math.max(maxX, tx(x, z));
                minZ = Math.min(minZ, tz(x, z));
                maxZ = Math.max(maxZ, tz(x, z));
            }
        }
        return new int[] {minX, minZ, maxX, maxZ};
    }

    public BlockData[] apply(BlockData[] palette) {
        BlockData[] out = new BlockData[palette.length];
        for (int i = 0; i < palette.length; i++) {
            out[i] = apply(palette[i]);
        }
        return out;
    }

    public BlockData apply(BlockData data) {
        if (data == null || (rotation == 0 && !mirror)) return data;
        BlockData copy = data.clone();
        if (mirror) copy.mirror(Mirror.FRONT_BACK);
        switch (rotation) {
            case 1 -> copy.rotate(StructureRotation.CLOCKWISE_90);
            case 2 -> copy.rotate(StructureRotation.CLOCKWISE_180);
            case 3 -> copy.rotate(StructureRotation.COUNTERCLOCKWISE_90);
            default -> { }
        }
        return copy;
    }
}
