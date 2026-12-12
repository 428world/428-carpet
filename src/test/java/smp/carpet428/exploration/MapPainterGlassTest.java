package smp.carpet428.exploration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;
import net.minecraft.world.level.biome.Biome;
import org.junit.jupiter.api.Test;

class MapPainterGlassTest {
    /** Columna con los bloques dados por altura; el resto es aire. */
    private static MapPainter.ChunkView column(Map<Integer, String> blocks) {
        return new MapPainter.ChunkView() {
            public int baseX() { return 0; }
            public int baseZ() { return 0; }
            public int top(int x, int z) { return blocks.keySet().stream().max(Integer::compare).orElse(0); }
            public String block(int y, int x, int z) { return blocks.getOrDefault(y, "minecraft:air"); }
            public Biome biome(int x, int y, int z) { return null; }
            public MapPainter.Surface highest(int x, int z) { return new MapPainter.Surface("minecraft:air", 0); }
            public boolean emptySection(int y) { return blocks.keySet().stream().noneMatch(b -> Math.floorDiv(b, 16) == Math.floorDiv(y, 16)); }
        };
    }

    @Test
    void glassDoesNotHideTheGround() {
        MapPainter.Surface s = MapPainter.topSurface(column(Map.of(300, "minecraft:glass", 70, "minecraft:grass_block")), 300, 0, 0);
        assertEquals("minecraft:grass_block", s.block());
        assertEquals(70, s.y());
        assertEquals(-1, s.tint());
    }

    @Test
    void tintedGlassHighAboveTheGroundTints() {
        MapPainter.Surface s = MapPainter.topSurface(column(Map.of(302, "minecraft:tinted_glass", 64, "minecraft:snow_block")), 302, 0, 0);
        assertEquals("minecraft:snow_block", s.block());
        assertEquals(64, s.y());
        assertTrue(s.tint() >= 0);
    }

    @Test
    void stainedGlassAndPanesAreSeeThrough() {
        assertTrue(MapPainter.isGlass("minecraft:red_stained_glass"));
        assertTrue(MapPainter.isGlass("minecraft:red_stained_glass_pane"));
        assertTrue(MapPainter.isGlass("minecraft:tinted_glass"));
        MapPainter.Surface s = MapPainter.topSurface(column(Map.of(100, "minecraft:glass_pane", 90, "minecraft:stone")), 100, 0, 0);
        assertEquals("minecraft:stone", s.block());
    }

    @Test
    void stainedGlassOverTheVoidPaintsTheGlass() {
        MapPainter.Surface s = MapPainter.topSurface(column(Map.of(60, "minecraft:tinted_glass")), 60, 0, 0);
        assertEquals("minecraft:tinted_glass", s.block());
        MapPainter.Surface clear = MapPainter.topSurface(column(Map.of(60, "minecraft:glass")), 60, 0, 0);
        assertTrue(MapPainter.air(clear.block()));
    }

    @Test
    void netherRoofIsSkipped() {
        Map<Integer, String> blocks = new java.util.HashMap<>();
        for (int y = 123; y <= 127; y++) blocks.put(y, "minecraft:bedrock");
        blocks.put(122, "minecraft:netherrack");
        blocks.put(70, "minecraft:soul_sand");
        MapPainter.ChunkView view = column(blocks);
        int start = MapPainter.belowRoof(view, new MapPainter.Surface("minecraft:bedrock", 127), 0, 0);
        assertEquals("minecraft:soul_sand", MapPainter.topSurface(view, start, 0, 0).block());
        assertEquals(90, MapPainter.belowRoof(view, new MapPainter.Surface("minecraft:cobblestone", 90), 0, 0));
    }
}
