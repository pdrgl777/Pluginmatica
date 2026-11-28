package io.github.pdrgl777.pluginmatica.lang;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.bukkit.Material;
import org.junit.jupiter.api.Test;

class ItemNameTest {
    @Test
    void englishNames() {
        assertEquals("Stone", Lang.englishName(Material.STONE));
        assertEquals("Oak Planks", Lang.englishName(Material.OAK_PLANKS));
        assertEquals("Grass Block", Lang.englishName(Material.GRASS_BLOCK));
        assertEquals("Jack o Lantern", Lang.englishName(Material.JACK_O_LANTERN));
    }
}
