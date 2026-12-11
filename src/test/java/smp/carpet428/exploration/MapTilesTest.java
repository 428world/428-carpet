package smp.carpet428.exploration;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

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
}
