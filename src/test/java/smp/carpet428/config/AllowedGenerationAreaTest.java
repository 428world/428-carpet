package smp.carpet428.config;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

/** Zonas donde se permite generar mundo: límites en chunks, ambos incluidos. */
class AllowedGenerationAreaTest {
    private final AllowedGenerationArea area = new AllowedGenerationArea("spawn", null, -2, -2, 1, 1);

    @Test
    void losBordesEstanDentro() {
        assertTrue(area.containsChunk(-2, -2));
        assertTrue(area.containsChunk(1, 1));
        assertFalse(area.containsChunk(2, 0));
        assertFalse(area.containsChunk(0, -3));
    }

    @Test
    void sinDimensionEsElOverworld() {
        assertTrue(area.matchesDimension("minecraft:overworld"));
        assertFalse(area.matchesDimension("minecraft:the_nether"));
        assertTrue(new AllowedGenerationArea("a", "  ", 0, 0, 0, 0).matchesDimension("minecraft:overworld"));
    }

    @Test
    void centroYRadio() {
        // Chunks -2..1 → bloques -32..31: el centro es el bloque 0.
        assertEquals(0, area.centerBlockX());
        assertEquals(0, area.centerChunkZ());
        assertEquals(3, area.sizeChunksX());
    }

    @Test
    void esquinasAlRevesNoSonValidas() {
        AllowedGenerationArea mala = new AllowedGenerationArea("x", null, 5, 0, 1, 0);
        assertFalse(mala.hasValidSize());
        assertTrue(new AllowedGenerationArea("uno", null, 4, 4, 4, 4).hasValidSize(), "un solo chunk es una zona válida");
        assertEquals(0, mala.sizeChunksX());
        assertFalse(mala.containsChunk(3, 0));
    }

    @Test
    void elFormatoAntiguoDeCentroYTamanoSeConvierte() {
        // Bloque (100, -1) → chunk (6, -1); tamaño 2 por cada lado.
        AllowedGenerationArea a = AllowedGenerationArea.fromCenter("old", "minecraft:the_end", 100, -1, 2);
        assertEquals(new AllowedGenerationArea("old", "minecraft:the_end", 4, -3, 8, 1), a);
        assertTrue(a.containsChunk(6, -1));
    }
}
