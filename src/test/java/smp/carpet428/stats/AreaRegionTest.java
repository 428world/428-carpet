package smp.carpet428.stats;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.Test;

/** Zona de las estadísticas: decide qué bloques cuentan. */
class AreaRegionTest {
    private static final ResourceKey<Level> OVERWORLD = ResourceKey.create(Registries.DIMENSION, Identifier.fromNamespaceAndPath("minecraft", "overworld"));
    private static final ResourceKey<Level> NETHER = ResourceKey.create(Registries.DIMENSION, Identifier.fromNamespaceAndPath("minecraft", "the_nether"));

    @Test
    void sinZonaCuentaTodo() {
        AreaRegion r = new AreaRegion();
        assertFalse(r.isActive());
        assertTrue(r.contains(NETHER, 123456, -99));
        assertTrue(r.contains(null, 0, 0));
    }

    @Test
    void rectanguloConEsquinasEnCualquierOrden() {
        AreaRegion r = new AreaRegion();
        r.mode = AreaRegion.Mode.RECTANGLE;
        r.x1 = 10; r.z1 = -5; r.x2 = -10; r.z2 = 5;
        assertTrue(r.contains(OVERWORLD, -10, 5));
        assertTrue(r.contains(OVERWORLD, 0, 0));
        assertFalse(r.contains(OVERWORLD, 11, 0));
        assertFalse(r.contains(NETHER, 0, 0), "otra dimensión no cuenta");
        assertFalse(r.contains(null, 0, 0));
    }

    @Test
    void formaLibrePorTramos() {
        AreaRegion r = new AreaRegion();
        r.mode = AreaRegion.Mode.CUSTOM;
        r.spans = new ArrayList<>(List.of(new int[] {0, 5, 1}, new int[] {0, 10, 12}, new int[] {1, 0, 0}));
        assertTrue(r.contains(OVERWORLD, 3, 0), "tramo con inicio y fin al revés");
        assertTrue(r.contains(OVERWORLD, 12, 0));
        assertFalse(r.contains(OVERWORLD, 7, 0), "hueco entre tramos de la misma fila");
        assertTrue(r.contains(OVERWORLD, 0, 1));
        assertFalse(r.contains(OVERWORLD, 1, 1));
        assertFalse(r.contains(OVERWORLD, 3, 2), "fila sin tramos");
    }

    @Test
    void cambiarLosTramosNecesitaReconstruirLaCache() {
        AreaRegion r = new AreaRegion();
        r.mode = AreaRegion.Mode.CUSTOM;
        r.spans.add(new int[] {0, 0, 0});
        assertFalse(r.contains(OVERWORLD, 5, 5));
        r.spans.add(new int[] {5, 5, 5});
        r.rebuildCache();
        assertTrue(r.contains(OVERWORLD, 5, 5));
    }

    @Test
    void copiaIndependiente() {
        AreaRegion r = new AreaRegion();
        r.mode = AreaRegion.Mode.CUSTOM;
        r.spans.add(new int[] {0, 0, 3});
        r.spans.add(new int[] {1, 2});  // corrupto: se descarta
        r.previewGrid = "#..#";
        AreaRegion c = r.copy();
        assertEquals("#..#", c.previewGrid, "la vista previa se copia");
        assertEquals(1, c.spans.size());
        c.spans.get(0)[2] = 100;
        assertEquals(3, r.spans.get(0)[2]);
    }

    @Test
    void copiaDeDatosAntiguosConNulos() {
        AreaRegion r = new AreaRegion();
        r.mode = null; r.dimension = null; r.spans = null; r.previewGrid = null; r.blockId = null;
        AreaRegion c = r.copy();
        assertEquals(AreaRegion.Mode.NONE, c.mode);
        assertEquals("minecraft:overworld", c.dimension);
        assertTrue(c.spans.isEmpty());
        assertEquals("", c.blockId);
    }

    @Test
    void empaquetarCoordenadasNegativas() {
        long p = AreaRegion.pack(-30_000_000, 29_999_999);
        assertEquals(-30_000_000, AreaRegion.unpackX(p));
        assertEquals(29_999_999, AreaRegion.unpackZ(p));
        assertEquals(-1, AreaRegion.unpackZ(AreaRegion.pack(7, -1)));
    }
}
