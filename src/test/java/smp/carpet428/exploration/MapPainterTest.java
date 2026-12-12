package smp.carpet428.exploration;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Map;
import net.minecraft.world.level.biome.Biome;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import smp.carpet428.TestMinecraft;

class MapPainterTest {
    @BeforeAll
    static void arrancarMinecraft() { TestMinecraft.boot(); }

    /** Chunk en el que cada columna tiene los mismos bloques (por altura); el resto es aire. */
    private static MapPainter.ChunkView chunk(Map<Integer, String> blocks) {
        int top = blocks.keySet().stream().max(Integer::compare).orElse(0);
        return new MapPainter.ChunkView() {
            public int baseX() { return 0; }
            public int baseZ() { return 0; }
            public int top(int x, int z) { return top; }
            public String block(int y, int x, int z) { return blocks.getOrDefault(y, "minecraft:air"); }
            public Biome biome(int x, int y, int z) { return null; }
            public MapPainter.Surface highest(int x, int z) { return new MapPainter.Surface(block(top, x, z), top); }
        };
    }

    @Test
    void laVistaDelTechoDelNetherEsDelNether() {
        assertEquals("minecraft:the_nether", MapPainter.realDimension("minecraft:the_nether" + MapPainter.ROOF));
        assertEquals("minecraft:overworld", MapPainter.realDimension("minecraft:overworld"));
        assertTrue(MapPainter.roofView("minecraft:the_nether#techo"));
        assertFalse(MapPainter.roofView("minecraft:the_nether"));
        assertFalse(MapPainter.roofView("minecraft:overworld#techo"), "solo el Nether tiene vista de techo");
    }

    @Test
    void elAguaYLasPlantasDeAguaCuentanComoAgua() {
        for (String b : new String[] {"minecraft:water", "minecraft:kelp", "minecraft:kelp_plant", "minecraft:seagrass", "minecraft:tall_seagrass", "minecraft:bubble_column"})
            assertTrue(MapPainter.isWater(b), b);
        assertFalse(MapPainter.isWater("minecraft:lava"));
        assertFalse(MapPainter.isWater("minecraft:ice"));
        assertTrue(MapPainter.air("minecraft:cave_air"));
        assertTrue(MapPainter.air("minecraft:void_air"));
        assertFalse(MapPainter.air("minecraft:stone"));
    }

    @Test
    void mezclarYEscalarColoresNoSeSalenDeRango() {
        assertEquals(0xFF0000, MapPainter.mix(0xFF0000, 0x0000FF, 0));
        assertEquals(0x0000FF, MapPainter.mix(0xFF0000, 0x0000FF, 1));
        assertEquals(0x800080, MapPainter.mix(0xFF0000, 0x0000FF, 0.5));
        assertEquals(0xFFFFFF, MapPainter.scale(0xC0C0C0, 3), "aclarar no pasa de blanco");
        assertEquals(0x000000, MapPainter.scale(0x123456, -1), "oscurecer no baja de negro");
        assertEquals(0x102030, MapPainter.scale(0x102030, 1));
    }

    @Test
    void unaColumnaDeTierraGuardaAlturaYColor() {
        MapPainter.Columns out = new MapPainter.Columns(16);
        MapPainter.paint(chunk(Map.of(70, "minecraft:stone", 69, "minecraft:stone")), "minecraft:overworld", out, 0, 0);
        assertEquals(70, out.heights[0]);
        assertEquals(MapPainter.PRESENT, out.flags[0]);
        assertNotEquals(0, out.colors[0]);
    }

    @Test
    void elAguaDejaVerElFondoYSeOscureceConLaProfundidad() {
        MapPainter.Columns shallow = new MapPainter.Columns(16), deep = new MapPainter.Columns(16);
        MapPainter.paint(chunk(Map.of(63, "minecraft:water", 62, "minecraft:sand")), "minecraft:overworld", shallow, 0, 0);
        java.util.Map<Integer, String> ocean = new java.util.HashMap<>();
        for (int y = 33; y <= 63; y++) ocean.put(y, "minecraft:water");
        ocean.put(32, "minecraft:sand");
        MapPainter.paint(chunk(ocean), "minecraft:overworld", deep, 0, 0);
        assertEquals(MapPainter.PRESENT | MapPainter.WATER, shallow.flags[0]);
        assertEquals(63, shallow.heights[0], "la altura es la de la superficie del agua");
        assertTrue(brightness(deep.colors[0]) < brightness(shallow.colors[0]), "el agua profunda se ve más oscura");
    }

    @Test
    void unaColumnaVaciaNoSePinta() {
        MapPainter.Columns out = new MapPainter.Columns(16);
        MapPainter.paint(chunk(Map.of()), "minecraft:overworld", out, 0, 0);
        assertEquals(0, out.flags[0]);
    }

    @Test
    void elRelieveIluminaLasLaderasQueMiranAlNoroeste() {
        int gray = 0x808080;
        MapPainter.Columns c = flat(3, 64, gray);
        int[] plano = MapPainter.relief(c, 1);
        assertEquals(0xFF000000 | gray, plano[4], "a nivel del mar y sin pendiente el color no cambia");

        c.heights[4] = 70; // el centro es más alto que su vecino oeste y norte
        int[] subida = MapPainter.relief(c, 1);
        assertTrue(brightness(subida[4]) > brightness(plano[4]));

        c.heights[4] = 58;
        assertTrue(brightness(MapPainter.relief(c, 1)[4]) < brightness(plano[4]));
    }

    @Test
    void enNivelesAlejadosLaPendienteSeSuaviza() {
        MapPainter.Columns c = flat(3, 64, 0x808080);
        c.heights[4] = 66;
        assertTrue(brightness(MapPainter.relief(c, 1)[4]) > brightness(MapPainter.relief(c, 4)[4]));
    }

    @Test
    void elAguaJuntoATierraAltaSeOscureceYLoVacioQuedaTransparente() {
        MapPainter.Columns c = flat(3, 62, 0x3F76E4);
        for (int i = 0; i < 9; i++) c.flags[i] = MapPainter.PRESENT | MapPainter.WATER;
        int abierta = MapPainter.relief(c, 1)[4];
        c.flags[1] = MapPainter.PRESENT;
        c.heights[1] = 70; // orilla al norte
        assertTrue(brightness(MapPainter.relief(c, 1)[4]) < brightness(abierta));
        c.flags[8] = 0;
        assertEquals(0, MapPainter.relief(c, 1)[8]);
    }

    private static MapPainter.Columns flat(int size, int h, int rgb) {
        MapPainter.Columns c = new MapPainter.Columns(size);
        for (int i = 0; i < size * size; i++) { c.heights[i] = (short) h; c.colors[i] = rgb; c.flags[i] = MapPainter.PRESENT; }
        return c;
    }

    private static int brightness(int rgb) { return (rgb >> 16 & 255) + (rgb >> 8 & 255) + (rgb & 255); }
}
