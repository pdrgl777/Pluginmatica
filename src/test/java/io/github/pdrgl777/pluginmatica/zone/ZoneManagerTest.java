package io.github.pdrgl777.pluginmatica.zone;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.pdrgl777.pluginmatica.zone.ZoneManager.Kind;
import io.github.pdrgl777.pluginmatica.zone.ZoneManager.Zone;
import java.io.File;
import java.nio.file.Files;
import java.util.UUID;
import java.util.logging.Logger;
import org.junit.jupiter.api.Test;

class ZoneManagerTest {
    private static final UUID KING = UUID.randomUUID();
    private static final UUID ALLY = UUID.randomUUID();
    private static final UUID OTHER = UUID.randomUUID();

    @Test
    void bigKingdomZone() {
        // O exemplo do reino: de -2600 até -3400 e de -1080 até -340.
        Zone z = Zone.box("reino", Kind.CLAIM, "world", -2600, -1080, -3400, -340, KING, "Rei");
        assertEquals(801, z.sizeX());
        assertEquals(741, z.sizeZ());
        assertTrue(z.contains("world", -3000, -700));
        assertTrue(!z.contains("world", -2599, -700));
        assertTrue(!z.contains("world_nether", -3000, -700));
    }

    @Test
    void gapBetweenBorders() {
        Zone a = Zone.box("a", Kind.CLAIM, "world", 0, 0, 9, 9, KING, "Rei");
        Zone b = Zone.box("b", Kind.CLAIM, "world", 80, 0, 89, 9, OTHER, "Outro");
        assertEquals(70, a.gapTo(b), 1e-9); // blocos 10..79 livres no meio
        Zone c = Zone.box("c", Kind.CLAIM, "world", 5, 5, 20, 20, OTHER, "Outro");
        assertTrue(a.gapTo(c) < 0); // se cruzam
        Zone round = Zone.circle("spawn", Kind.RESERVED, "world", 200, 0, 50, null, null);
        assertEquals(200 - 50 - 89 - 1, b.gapTo(round), 1e-9);
    }

    @Test
    void whoCanLoadSchematics() throws Exception {
        File f = Files.createTempFile("zones", ".yml").toFile();
        f.deleteOnExit();
        ZoneManager zm = new ZoneManager(f, Logger.getAnonymousLogger());
        Zone kingdom = Zone.box("reino", Kind.CLAIM, "world", 0, 0, 99, 99, KING, "Rei");
        zm.add(kingdom);
        zm.add(Zone.box("spawn", Kind.RESERVED, "world", 500, 500, 600, 600, null, null));

        assertNull(zm.blocking(KING, "world", 10, 10, 20, 20, true));
        assertNotNull(zm.blocking(OTHER, "world", 90, 90, 110, 110, true)); // encosta na borda
        assertNotNull(zm.blocking(ALLY, "world", 10, 10, 20, 20, true));
        kingdom.allies().put(ALLY, "Aliado");
        zm.save();
        assertNull(zm.blocking(ALLY, "world", 10, 10, 20, 20, true));

        assertNotNull(zm.blocking(KING, "world", 550, 550, 560, 560, true));
        assertNull(zm.blocking(KING, "world", 550, 550, 560, 560, false));
        assertNull(zm.blocking(OTHER, "world", 200, 200, 210, 210, true));

        // salva e lê de novo (dono e aliados continuam)
        ZoneManager again = new ZoneManager(f, Logger.getAnonymousLogger());
        again.load();
        Zone back = again.get("reino");
        assertEquals(Kind.CLAIM, back.kind());
        assertEquals(KING, back.owner());
        assertTrue(back.allies().containsKey(ALLY));
        assertEquals(1, again.ownedBy(KING).size());
        assertEquals(Kind.RESERVED, again.get("spawn").kind());
    }

    @Test
    void oldZonesBecomeReservedCircles() throws Exception {
        File f = Files.createTempFile("zones-old", ".yml").toFile();
        f.deleteOnExit();
        Files.writeString(f.toPath(), "zones:\n  capitorio:\n    world: world\n    x: 100\n    z: 200\n    radius: 30\n");
        ZoneManager zm = new ZoneManager(f, Logger.getAnonymousLogger());
        zm.load();
        Zone z = zm.get("capitorio");
        assertEquals(Kind.RESERVED, z.kind());
        assertEquals(30, z.radius());
        assertTrue(z.contains("world", 110, 210));
    }
}
