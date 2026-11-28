package io.github.pdrgl777.pluginmatica.paste;

import org.bukkit.Bukkit;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Directional;
import org.bukkit.block.data.type.Chest;
import org.bukkit.block.data.type.Door;
import org.bukkit.block.data.type.Stairs;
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

    /** Caminho inverso: posição relativa ao bloco clicado -> {x, z} dentro da schematic. */
    public int[] inverse(int dx, int dz) {
        int mx, z;
        switch (rotation) {
            case 1 -> { mx = dz; z = -dx; }
            case 2 -> { mx = -dx; z = -dz; }
            case 3 -> { mx = -dz; z = dx; }
            default -> { mx = dx; z = dz; }
        }
        return new int[] {mirror ? -mx : mx, z};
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
        Calibration c = calibration();
        BlockData copy = data.clone();
        if (mirror) {
            copy.mirror(c.mirrorX);
            if (c.fixHandedness) flipHandedness(copy);
        }
        switch (rotation) {
            case 1 -> copy.rotate(c.cw90);
            case 2 -> copy.rotate(StructureRotation.CLOCKWISE_180);
            case 3 -> copy.rotate(c.ccw90);
            default -> { }
        }
        return copy;
    }

    // ------------------------------------------------------------------ calibração
    //
    // As posições são espelhadas no eixo X e giradas no sentido horário (visto de cima). Os ESTADOS
    // (pra onde o bloco olha, lado esquerdo/direito do baú duplo, dobradiça da porta) precisam seguir
    // exatamente o mesmo eixo e sentido, senão baús duplos e camas quebram. Em vez de confiar no nome
    // das constantes da API, o plugin testa com blocos conhecidos ao ligar e escolhe a certa.

    private record Calibration(Mirror mirrorX, boolean fixHandedness,
                               StructureRotation cw90, StructureRotation ccw90) {}

    private static volatile Calibration calibration;

    private static Calibration calibration() {
        Calibration c = calibration;
        if (c == null) {
            c = calibrate();
            calibration = c;
        }
        return c;
    }

    /** Roda na main thread ao ligar; devolve uma linha pro console dizendo o que foi detectado. */
    public static String calibrateNow() {
        Calibration c = calibrate();
        calibration = c;
        return "espelho X = " + c.mirrorX + (c.fixHandedness ? " (corrigindo baú/porta/escada manualmente)" : "")
                + ", horário = " + c.cw90;
    }

    private static Calibration calibrate() {
        // Escada olhando pro leste, espelhada no eixo X, tem que olhar pro oeste.
        Directional stairs = (Directional) Bukkit.createBlockData("minecraft:oak_stairs[facing=east]");
        stairs.mirror(Mirror.FRONT_BACK);
        Mirror mirrorX = stairs.getFacing() == BlockFace.WEST ? Mirror.FRONT_BACK : Mirror.LEFT_RIGHT;

        // Baú duplo espelhado troca de lado (esquerdo <-> direito). Se a API não fizer isso, a gente faz.
        Chest chest = (Chest) Bukkit.createBlockData("minecraft:chest[facing=south,type=left]");
        chest.mirror(mirrorX);
        boolean fixHandedness = chest.getType() == Chest.Type.LEFT;

        // Norte girado 90° no sentido horário (visto de cima) vira leste.
        Directional probe = (Directional) Bukkit.createBlockData("minecraft:oak_stairs[facing=north]");
        probe.rotate(StructureRotation.CLOCKWISE_90);
        boolean cwOk = probe.getFacing() == BlockFace.EAST;
        return new Calibration(mirrorX, fixHandedness,
                cwOk ? StructureRotation.CLOCKWISE_90 : StructureRotation.COUNTERCLOCKWISE_90,
                cwOk ? StructureRotation.COUNTERCLOCKWISE_90 : StructureRotation.CLOCKWISE_90);
    }

    private static void flipHandedness(BlockData d) {
        if (d instanceof Chest chest) {
            switch (chest.getType()) {
                case LEFT -> chest.setType(Chest.Type.RIGHT);
                case RIGHT -> chest.setType(Chest.Type.LEFT);
                default -> { }
            }
        }
        if (d instanceof Door door) {
            door.setHinge(door.getHinge() == Door.Hinge.LEFT ? Door.Hinge.RIGHT : Door.Hinge.LEFT);
        }
        if (d instanceof Stairs stairs) {
            switch (stairs.getShape()) {
                case INNER_LEFT -> stairs.setShape(Stairs.Shape.INNER_RIGHT);
                case INNER_RIGHT -> stairs.setShape(Stairs.Shape.INNER_LEFT);
                case OUTER_LEFT -> stairs.setShape(Stairs.Shape.OUTER_RIGHT);
                case OUTER_RIGHT -> stairs.setShape(Stairs.Shape.OUTER_LEFT);
                default -> { }
            }
        }
    }
}
