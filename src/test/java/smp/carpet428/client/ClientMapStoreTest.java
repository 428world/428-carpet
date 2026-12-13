package smp.carpet428.client;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;
import smp.carpet428.exploration.MapPainter;
import smp.carpet428.exploration.MapTiles;

/** Copia de un chunk del cliente en las teselas guardadas de cada nivel. */
class ClientMapStoreTest {
    private static MapPainter.Columns chunk(int color) {
        MapPainter.Columns c = new MapPainter.Columns(16);
        for (int i = 0; i < 256; i++) { c.colors[i] = color + i; c.heights[i] = (short) i; c.flags[i] = MapPainter.PRESENT; }
        return c;
    }

    @Test
    void nivelCeroCopiaElChunkEnteroEnSuSitio() {
        MapPainter.Columns tile = new MapPainter.Columns(MapTiles.SIZE);
        ClientMapStore.overlay(tile, 0, 0, 0, MapTiles.pack(1, 2), chunk(1000));
        assertEquals(1000, tile.colors[32 * MapTiles.SIZE + 16]);
        assertEquals(1000 + 255, tile.colors[47 * MapTiles.SIZE + 31]);
        assertEquals(0, tile.flags[31 * MapTiles.SIZE + 16], "fuera del chunk no se toca");
    }

    @Test
    void coordenadasNegativasVanALaTeselaDeLaIzquierda() {
        MapPainter.Columns tile = new MapPainter.Columns(MapTiles.SIZE);
        ClientMapStore.overlay(tile, 0, -1, -1, MapTiles.pack(-1, -1), chunk(5));
        assertEquals(5, tile.colors[112 * MapTiles.SIZE + 112]);
        MapPainter.Columns other = new MapPainter.Columns(MapTiles.SIZE);
        ClientMapStore.overlay(other, 0, 0, 0, MapTiles.pack(-1, -1), chunk(5));
        for (byte f : other.flags) assertEquals(0, f);
    }

    @Test
    void nivelesAlejadosTomanElPixelCentral() {
        MapPainter.Columns tile = new MapPainter.Columns(MapTiles.SIZE);
        ClientMapStore.overlay(tile, 3, 0, 0, MapTiles.pack(0, 0), chunk(0));
        // Paso 8: los bloques 4 y 12 de cada eje (los centros) dan los píxeles 0 y 1.
        assertEquals(4 * 16 + 4, tile.colors[0]);
        assertEquals(4 * 16 + 12, tile.colors[1]);
        assertEquals(12 * 16 + 4, tile.colors[MapTiles.SIZE]);
        assertEquals(0, tile.flags[2]);
    }

    @Test
    void lasColumnasVaciasNoBorranLoGuardado() {
        MapPainter.Columns tile = new MapPainter.Columns(MapTiles.SIZE);
        ClientMapStore.overlay(tile, 0, 0, 0, MapTiles.pack(0, 0), chunk(7));
        MapPainter.Columns empty = new MapPainter.Columns(16);
        assertFalse(ClientMapStore.overlay(tile, 0, 0, 0, MapTiles.pack(0, 0), empty));
        assertEquals(7, tile.colors[0]);
    }

    @Test
    void diceSiCambioAlgoParaNoReescribirLoIgual() {
        MapPainter.Columns tile = new MapPainter.Columns(MapTiles.SIZE);
        assertTrue(ClientMapStore.overlay(tile, 0, 0, 0, MapTiles.pack(0, 0), chunk(7)));
        assertFalse(ClientMapStore.overlay(tile, 0, 0, 0, MapTiles.pack(0, 0), chunk(7)), "mismo chunk otra vez");
        assertFalse(ClientMapStore.overlay(tile, 0, 0, 0, MapTiles.pack(8, 8), chunk(7)), "chunk fuera de la tesela");
        assertTrue(ClientMapStore.overlay(tile, 0, 0, 0, MapTiles.pack(0, 0), chunk(8)));
    }
}
