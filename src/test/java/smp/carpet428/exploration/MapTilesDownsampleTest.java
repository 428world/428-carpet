package smp.carpet428.exploration;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class MapTilesDownsampleTest {
    @Test
    void cadaNivelDuplicaLosBloquesDeUnaTesela() {
        assertEquals(128, MapTiles.blocks(0));
        assertEquals(512, MapTiles.blocks(2), "el nivel 2 es exactamente una región");
        assertEquals(4096, MapTiles.blocks(MapTiles.MAX_LEVEL));
    }

    @Test
    void lasCoordenadasEmpaquetadasConservanElSigno() {
        for (int[] p : new int[][] {{0, 0}, {-1, 1}, {Integer.MIN_VALUE, Integer.MAX_VALUE}, {12345, -67890}}) {
            long v = MapTiles.pack(p[0], p[1]);
            assertEquals(p[0], MapTiles.unpackX(v));
            assertEquals(p[1], MapTiles.unpackZ(v));
        }
        assertNotEquals(MapTiles.pack(1, 2), MapTiles.pack(2, 1));
    }

    @Test
    void reducirTomaElPixelCentralDeCadaBloque() {
        MapPainter.Columns src = new MapPainter.Columns(MapTiles.SIZE);
        for (int z = 0; z < src.size; z++) for (int x = 0; x < src.size; x++) {
            int i = z * src.size + x;
            src.colors[i] = x << 8 | z;
            src.heights[i] = (short) (x + z);
            src.flags[i] = MapPainter.PRESENT;
        }
        MapPainter.Columns dst = new MapPainter.Columns(MapTiles.SIZE);
        // Una tesela reducida a la mitad ocupa un cuarto de la de arriba: aquí, el de abajo a la derecha
        MapTiles.downsample(src, 2, dst, 64, 64);
        int d = 64 * dst.size + 64;
        assertEquals(1 << 8 | 1, dst.colors[d], "el píxel (0,0) reducido viene del (1,1)");
        int last = 127 * dst.size + 127;
        assertEquals(127 << 8 | 127, dst.colors[last]);
        assertEquals(254, dst.heights[last]);
        assertEquals(0, dst.flags[0], "fuera del cuarto destino no se toca nada");
    }

    @Test
    void datosCorruptosNoSeDescodifican() {
        assertNull(MapTiles.decode(new byte[] {1, 2, 3, 4}));
        assertNull(MapTiles.decode(new byte[0]));
        byte[] good = MapTiles.encode(new MapPainter.Columns(MapTiles.SIZE));
        assertNull(MapTiles.decode(java.util.Arrays.copyOf(good, good.length / 2)), "una tesela a medias no vale");
    }
}
