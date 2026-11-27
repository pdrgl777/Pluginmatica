package io.github.pdrgl777.pluginmatica;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.pdrgl777.pluginmatica.paste.Transform;
import io.github.pdrgl777.pluginmatica.util.BlockKey;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

class GeometryTest {

    @Test
    void blockKeyRoundTrip() {
        int[][] cases = {{0, 0, 0}, {-1, -64, -1}, {30_000_000, 319, -30_000_000}, {-29_999_999, 2031, 12345}, {7, -2032, -7}};
        for (int[] c : cases) {
            long k = BlockKey.of(c[0], c[1], c[2]);
            assertEquals(c[0], BlockKey.x(k));
            assertEquals(c[1], BlockKey.y(k));
            assertEquals(c[2], BlockKey.z(k));
        }
    }

    @Test
    void everyTransformIsABijectionInsideTheNewFootprint() {
        int w = 5, l = 3;
        for (int rot = 0; rot < 4; rot++) {
            for (boolean mirror : new boolean[] {false, true}) {
                Transform t = new Transform(rot, mirror);
                int tw = t.width(w, l), tl = t.length(w, l);
                Set<Integer> seen = new HashSet<>();
                for (int x = 0; x < w; x++) {
                    for (int z = 0; z < l; z++) {
                        int tx = t.tx(x, z, w, l), tz = t.tz(x, z, w, l);
                        assertTrue(tx >= 0 && tx < tw && tz >= 0 && tz < tl, "fora da área: " + t);
                        assertTrue(seen.add(tx + tz * tw), "posição repetida: " + t);
                    }
                }
                assertEquals(w * l, seen.size());
            }
        }
    }

    @Test
    void clockwiseTurnsNorthIntoEast() {
        // Um bloco na borda norte (z = 0) tem que ir pra borda leste (x máximo) depois de girar 90° horário.
        Transform cw = new Transform(1, false);
        int w = 4, l = 6;
        for (int x = 0; x < w; x++) {
            assertEquals(cw.width(w, l) - 1, cw.tx(x, 0, w, l));
        }
    }

    @Test
    void fourRotationsComeBackToTheStart() {
        Transform t = Transform.NONE;
        for (int i = 0; i < 4; i++) t = t.rotated(1);
        assertEquals(Transform.NONE, t);
        assertEquals(new Transform(3, false), Transform.NONE.rotated(-1));
    }
}
