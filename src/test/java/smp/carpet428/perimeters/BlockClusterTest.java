package smp.carpet428.perimeters;

import static org.junit.jupiter.api.Assertions.*;

import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

/** Grupo de bloques encontrados en un perímetro: al romper uno, la caja y el centro se ajustan. */
class BlockClusterTest {
    private static BlockCluster cluster(BlockPos... ps) {
        long[] packed = new long[ps.length];
        for (int i = 0; i < ps.length; i++) packed[i] = ps[i].asLong();
        return new BlockCluster(null, "minecraft:diamond_ore", 0, 0, 0, 10, 10, 10, 5, 5, 5, ps.length, packed);
    }

    @Test
    void romperUnBloqueEncogeLaCaja() {
        BlockCluster c = cluster(new BlockPos(0, 0, 0), new BlockPos(2, 4, 6), new BlockPos(10, 10, 10));
        assertTrue(c.removeExact(new BlockPos(10, 10, 10).asLong()));
        assertEquals(2, c.count);
        assertEquals(2, c.maxX); assertEquals(4, c.maxY); assertEquals(6, c.maxZ);
        assertEquals(1, c.centerX); assertEquals(2, c.centerY); assertEquals(3, c.centerZ);
        assertEquals(3L * 5 * 7, c.volume());
    }

    @Test
    void romperUnBloqueAjenoNoCambiaNada() {
        BlockCluster c = cluster(new BlockPos(0, 0, 0));
        assertFalse(c.removeExact(new BlockPos(1, 0, 0).asLong()));
        assertEquals(1, c.count);
        BlockCluster sinPosiciones = c.copyForNetwork();
        assertNull(sinPosiciones.positions, "al cliente no se mandan las posiciones");
        assertFalse(sinPosiciones.removeExact(BlockPos.ZERO.asLong()));
    }

    @Test
    void elUltimoBloqueDejaElGrupoVacio() {
        BlockCluster c = cluster(new BlockPos(3, 3, 3));
        assertTrue(c.removeExact(new BlockPos(3, 3, 3).asLong()));
        assertEquals(0, c.count);
        assertEquals(0, c.positions.length);
    }

    @Test
    void contieneIncluyeLosBordes() {
        BlockCluster c = cluster(new BlockPos(0, 0, 0));
        assertTrue(c.contains(new BlockPos(10, 0, 10)));
        assertFalse(c.contains(new BlockPos(11, 0, 0)));
    }

    @Test
    void laClaveEsElUidSiLoHay() {
        BlockCluster c = cluster(new BlockPos(0, 0, 0));
        assertEquals("minecraft:diamond_ore:0,0,0:10,10,10", c.key());
        c.uid = "abc";
        assertEquals("abc", c.key());
    }
}
