package io.github.pdrgl777.pluginmatica;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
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
    void cornerAlwaysStaysOnTheClickedBlock() {
        for (int rot = 0; rot < 4; rot++) {
            for (boolean mirror : new boolean[] {false, true}) {
                Transform t = new Transform(rot, mirror);
                assertEquals(0, t.tx(0, 0), t.toString());
                assertEquals(0, t.tz(0, 0), t.toString());
            }
        }
    }

    @Test
    void everyTransformIsABijectionInsideItsBounds() {
        int w = 5, l = 3;
        for (int rot = 0; rot < 4; rot++) {
            for (boolean mirror : new boolean[] {false, true}) {
                Transform t = new Transform(rot, mirror);
                int[] b = t.bounds(w, l);
                Set<Long> seen = new HashSet<>();
                for (int x = 0; x < w; x++) {
                    for (int z = 0; z < l; z++) {
                        int tx = t.tx(x, z), tz = t.tz(x, z);
                        assertTrue(tx >= b[0] && tx <= b[2] && tz >= b[1] && tz <= b[3], "fora da área: " + t);
                        assertTrue(seen.add(BlockKey.of(tx, 0, tz)), "posição repetida: " + t);
                    }
                }
                assertEquals(w * l, (b[2] - b[0] + 1) * (b[3] - b[1] + 1), "área errada: " + t);
            }
        }
    }

    @Test
    void clockwiseTurnsSouthIntoWest() {
        // Um passo pro sul (+z), girado 90° no sentido horário (visto de cima), vira um passo pro oeste (-x).
        Transform cw = new Transform(1, false);
        assertEquals(-1, cw.tx(0, 1));
        assertEquals(0, cw.tz(0, 1));
        assertArrayEquals(new int[] {-2, 0, 0, 3}, cw.bounds(4, 3));
    }

    @Test
    void inverseUndoesEveryTransform() {
        for (int rot = 0; rot < 4; rot++) {
            for (boolean mirror : new boolean[] {false, true}) {
                Transform t = new Transform(rot, mirror);
                for (int x = 0; x < 6; x++) {
                    for (int z = 0; z < 4; z++) {
                        assertArrayEquals(new int[] {x, z}, t.inverse(t.tx(x, z), t.tz(x, z)), t + " em " + x + "," + z);
                    }
                }
            }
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
