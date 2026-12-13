package smp.carpet428.exploration;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Map;
import org.junit.jupiter.api.Test;

class MapTilesTest {
    @Test
    void encodeDecodeRoundTrip() {
        MapPainter.Columns c = new MapPainter.Columns(MapTiles.SIZE);
        for (int i = 0; i < c.colors.length; i++) { c.colors[i] = (i * 2654435761L) > 0 ? i * 31 & 0xFFFFFF : 0; c.heights[i] = (short) (i % 700 - 64); c.flags[i] = (byte) (i % 3); }
        MapPainter.Columns d = MapTiles.decode(MapTiles.encode(c));
        assertNotNull(d);
        assertArrayEquals(c.colors, d.colors);
        assertArrayEquals(c.heights, d.heights);
        assertArrayEquals(c.flags, d.flags);
    }

    @Test
    void regionsCoveredByLevel() {
        assertEquals(-1, MapTiles.minRegion(0, -1));
        assertEquals(0, MapTiles.minRegion(0, 3));
        assertEquals(1, MapTiles.minRegion(0, 4));
        assertEquals(2, MapTiles.minRegion(3, 1));
        assertEquals(3, MapTiles.maxRegion(3, 1));
        assertEquals(-4, MapTiles.minRegion(4, -1));
        assertEquals(-1, MapTiles.maxRegion(4, -1));
    }

    @Test
    void versionFollowsRegionStamps() {
        Map<Long, Long> stamps = new java.util.HashMap<>(Map.of(MapTiles.pack(0, 0), 5L));
        long v = MapTiles.version(0, 1, 1, r -> stamps.getOrDefault(r, 0L));
        assertNotEquals(0, v);
        assertEquals(0, MapTiles.version(0, 9, 9, r -> stamps.getOrDefault(r, 0L)));
        stamps.put(MapTiles.pack(0, 0), 6L);
        assertNotEquals(v, MapTiles.version(0, 1, 1, r -> stamps.getOrDefault(r, 0L)));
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
