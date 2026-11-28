package io.github.pdrgl777.pluginmatica.schematic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.InetAddress;
import java.net.URI;
import org.junit.jupiter.api.Test;

class DownloaderTest {
    @Test
    void onlySchematicLinks() {
        assertEquals(".schem", Downloader.extensionOf(URI.create("https://example.com/a/Casa.SCHEM")));
        assertEquals(".litematic", Downloader.extensionOf(URI.create("https://example.com/casa.litematic?dl=1")));
        assertNull(Downloader.extensionOf(URI.create("https://example.com/casa.zip")));
        assertNull(Downloader.extensionOf(URI.create("https://example.com/download?file=casa.schem")));
    }

    @Test
    void refusesLocalAddresses() throws Exception {
        for (String ip : new String[] {"127.0.0.1", "10.0.0.5", "192.168.1.10", "172.16.0.1", "169.254.1.1",
                "100.64.0.1", "0.0.0.0", "::1", "fd00::1"}) {
            assertTrue(Downloader.isPrivate(InetAddress.getByName(ip)), ip);
        }
        for (String ip : new String[] {"8.8.8.8", "140.82.112.3", "2606:4700::1111"}) {
            assertFalse(Downloader.isPrivate(InetAddress.getByName(ip)), ip);
        }
    }
}
