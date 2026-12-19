package smp.carpet428.exploration;

import static org.junit.jupiter.api.Assertions.*;

import net.minecraft.core.registries.Registries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.world.level.FoliageColor;
import net.minecraft.world.level.GrassColor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import smp.carpet428.TestMinecraft;

/** Los tests corren como un servidor dedicado: sin texturas, las tablas de color de Minecraft están a cero. */
class BiomeColorTablesTest {
    private static Biome forest;

    @BeforeAll
    static void arrancarMinecraft() {
        TestMinecraft.boot();
        BiomeColorTables.install();
        forest = VanillaRegistries.createWorldLookup().lookupOrThrow(Registries.BIOME).getOrThrow(Biomes.FOREST).value();
    }

    @Test
    void elBosqueTieneLosColoresDelJuego() {
        assertNear(0x79C05A, forest.getGrassColor(0, 0));
        assertNear(0x59AE30, forest.getFoliageColor());
    }

    @Test
    void ningunClimaDaNegro() {
        for (int t = 0; t <= 20; t++) for (int r = 0; r <= 20; r++) {
            assertTrue((GrassColor.get(t / 20.0, r / 20.0) & 0xFF00) > 0x8000, "hierba " + t + "/" + r);
            assertTrue((FoliageColor.get(t / 20.0, r / 20.0) & 0xFF00) > 0x8000, "hojas " + t + "/" + r);
        }
    }

    @Test
    void elServidorNoPintaEnNegroLaHierbaNiLasHojas() {
        for (String block : new String[] {"minecraft:oak_leaves", "minecraft:grass_block"}) {
            MapPainter.Columns out = new MapPainter.Columns(16);
            MapPainter.paint(new MapPainter.ChunkView() {
                public int baseX() { return 0; }
                public int baseZ() { return 0; }
                public int top(int x, int z) { return 70; }
                public String block(int y, int x, int z) { return y == 70 ? block : "minecraft:air"; }
                public Biome biome(int x, int y, int z) { return forest; }
                public MapPainter.Surface highest(int x, int z) { return new MapPainter.Surface(block, 70); }
            }, "minecraft:overworld", out, 0, 0);
            assertTrue((out.colors[0] >> 8 & 255) > 100, block + String.format(" pintado %06X", out.colors[0]));
        }
    }

    private static void assertNear(int expected, int actual) {
        for (int s = 0; s < 24; s += 8) {
            assertTrue(Math.abs((expected >> s & 255) - (actual >> s & 255)) <= 3, String.format("esperado %06X, sale %06X", expected, actual & 0xFFFFFF));
        }
    }
}
