package io.github.pdrgl777.pluginmatica.command;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class WordsTest {
    @Test
    void newAndOldCommandNames() {
        assertEquals(Words.Sub.LOAD, Words.Sub.parse("carregar"));
        assertEquals(Words.Sub.LOAD, Words.Sub.parse("load"));
        assertEquals(Words.Sub.LOAD, Words.Sub.parse("colocar")); // nome antigo ainda funciona
        assertEquals(Words.Sub.UNLOAD, Words.Sub.parse("descarregar"));
        assertEquals(Words.Sub.UNLOAD, Words.Sub.parse("unload"));
        assertEquals(Words.Sub.UNLOAD, Words.Sub.parse("desfazer"));
        assertEquals(Words.Sub.MATERIALS, Words.Sub.parse("materiais"));
        assertEquals(Words.Sub.DOWNLOAD, Words.Sub.parse("baixar"));
        assertTrue(Words.is("stop", Words.OFF));
        assertTrue(Words.is("continuar", Words.RESUME));
        assertTrue(Words.is("resume", Words.RESUME));
    }
}
