package smp.carpet428.exploration;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Map;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.material.MapColor;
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
    void enElNetherSePintaElSueloYNoElTechoDeBedrock() {
        java.util.Map<Integer, String> column = new java.util.HashMap<>();
        for (int y = 123; y <= 127; y++) column.put(y, "minecraft:bedrock");
        column.put(40, "minecraft:netherrack");
        MapPainter.Columns floor = new MapPainter.Columns(16), roof = new MapPainter.Columns(16);
        MapPainter.paint(chunk(column), "minecraft:the_nether", floor, 0, 0);
        MapPainter.paint(chunk(column), "minecraft:the_nether" + MapPainter.ROOF, roof, 0, 0);
        assertEquals(40, floor.heights[0]);
        assertEquals(127, roof.heights[0], "la vista de techo sí enseña el techo");
    }

    @Test
    void cadaBloqueSePintaConSuColor() {
        assertNear(MapColor.STONE.col, paintOne("minecraft:stone"));
        assertNear(MapColor.SAND.col, paintOne("minecraft:sand"));
        assertNear(0x6F6369, paintOne("minecraft:mycelium"), "el micelio se pinta gris violáceo, no morado");
        assertNear(0x4F7A4F, paintOne("minecraft:spruce_leaves"));
    }

    private static int paintOne(String block) {
        MapPainter.Columns out = new MapPainter.Columns(16);
        MapPainter.paint(chunk(Map.of(64, block)), "minecraft:overworld", out, 0, 0);
        return out.colors[0];
    }

    private static void assertNear(int expected, int actual) { assertNear(expected, actual, null); }

    /** Con un 5 % de margen: cada bloque lleva una pequeña variación para que las superficies no sean planas. */
    private static void assertNear(int expected, int actual, String message) {
        for (int shift = 0; shift <= 16; shift += 8) {
            int e = expected >> shift & 255, a = actual >> shift & 255;
            assertTrue(Math.abs(e - a) <= Math.max(3, e * 0.05), (message != null ? message + ": " : "") + String.format("esperado %06X, pintado %06X", expected, actual));
        }
    }

    @Test
    void unaColumnaVaciaNoSePinta() {
        MapPainter.Columns out = new MapPainter.Columns(16);
        MapPainter.paint(chunk(Map.of()), "minecraft:overworld", out, 0, 0);
        assertEquals(0, out.flags[0]);
    }

    private static int brightness(int rgb) { return (rgb >> 16 & 255) + (rgb >> 8 & 255) + (rgb & 255); }

    @Test
    void laVariacionDeBrilloEsSutilYNoFormaCuadricula() {
        int repetidos = 0, total = 0;
        for (int x = -64; x < 64; x++) for (int z = -64; z < 64; z++) {
            double g = MapPainter.grain(x, z);
            assertTrue(Math.abs(g - 1) <= 0.015, "como mucho ±1,5 % de brillo");
            total++;
            if (g == MapPainter.grain(x + 8, z) && g == MapPainter.grain(x, z + 8)) repetidos++;
        }
        assertTrue(repetidos < total / 4, "el dibujo no se repite cada 8 bloques: " + repetidos + "/" + total);
    }
}
