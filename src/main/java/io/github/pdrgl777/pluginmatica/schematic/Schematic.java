package io.github.pdrgl777.pluginmatica.schematic;

import java.util.Map;
import java.util.Set;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Waterlogged;

/**
 * Schematic pronta pra uso. Posições com palette null (ar, structure void, blacklist ou bloco
 * desconhecido) nunca são colocadas. Índice = x + z*width + y*width*length.
 */
public record Schematic(String name, int width, int height, int length,
                        BlockData[] palette, int[] blocks, int nonAir, int unknownStates) {

    /** Tem que rodar na main thread (usa Bukkit.createBlockData). */
    static Schematic resolve(String name, RawSchematic raw, Set<Material> blacklist) {
        BlockData[] palette = new BlockData[raw.palette().length];
        int unknown = 0;
        for (int i = 0; i < palette.length; i++) {
            String state = raw.palette()[i];
            if (state == null) continue;
            BlockData data = parse(state);
            if (data == null) {
                unknown++;
                continue;
            }
            Material m = data.getMaterial();
            if (m.isAir() || m == Material.STRUCTURE_VOID || blacklist.contains(m)) continue;
            if (data instanceof Waterlogged wl && wl.isWaterlogged()) {
                wl.setWaterlogged(false);
            }
            palette[i] = data;
        }
        int nonAir = 0;
        for (int idx : raw.blocks()) {
            if (palette[idx] != null) nonAir++;
        }
        return new Schematic(name, raw.width(), raw.height(), raw.length(), palette, raw.blocks(), nonAir, unknown);
    }

    /** Blocos que mudaram de nome entre versões (schematics feitas em versões antigas). */
    private static final Map<String, String> RENAMED = Map.of(
            "minecraft:grass", "minecraft:short_grass",
            "minecraft:chain", "minecraft:iron_chain");

    private static BlockData parse(String state) {
        try {
            return Bukkit.createBlockData(state);
        } catch (IllegalArgumentException e) {
            int bracket = state.indexOf('[');
            String id = bracket < 0 ? state : state.substring(0, bracket);
            String renamed = RENAMED.get(id);
            if (renamed == null) return null;
            try {
                return Bukkit.createBlockData(renamed + (bracket < 0 ? "" : state.substring(bracket)));
            } catch (IllegalArgumentException e2) {
                return null;
            }
        }
    }

    public String dimensions() {
        return width + "x" + height + "x" + length;
    }
}
