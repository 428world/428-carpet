package smp.carpet428.perimeters;

import static org.junit.jupiter.api.Assertions.*;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.Test;

class PerimeterTest {
    private static ResourceKey<Level> dim(String path) {
        return ResourceKey.create(Registries.DIMENSION, Identifier.fromNamespaceAndPath("minecraft", path));
    }

    @Test
    void lasEsquinasSeOrdenanYSeCuentanLosChunks() {
        Perimeter p = new Perimeter("id", "Base", dim("overworld"), new BlockPos(16, 70, 31), new BlockPos(-1, -10, -1));
        assertEquals("minecraft:overworld", p.dimension);
        assertEquals(-1, p.minX); assertEquals(16, p.maxX);
        assertEquals(-10, p.minY); assertEquals(70, p.maxY);
        // X: chunks -1..1, Z: chunks -1..1
        assertEquals(9, p.totalChunks);
    }

    @Test
    void elFondoDelWorldEaterDependeDeLaDimension() {
        assertEquals(-55, new Perimeter("a", "a", dim("overworld"), BlockPos.ZERO, BlockPos.ZERO).weTargetLowY);
        assertEquals(8, new Perimeter("a", "a", dim("the_nether"), BlockPos.ZERO, BlockPos.ZERO).weTargetLowY);
        assertEquals(4, new Perimeter("a", "a", dim("the_end"), BlockPos.ZERO, BlockPos.ZERO).weTargetLowY);
    }

    @Test
    void sinFondoGuardadoSeUsaElDeLaDimension() {
        Perimeter p = new Perimeter();
        p.dimension = "minecraft:the_nether";
        assertEquals(8, p.effectiveTargetLowY());
        p.weTargetLowY = 20;
        assertEquals(20, p.effectiveTargetLowY());
    }

    @Test
    void moverLasEsquinasConservaLasOriginalesYInvalidaElConteo() {
        Perimeter p = new Perimeter("id", "Base", dim("overworld"), BlockPos.ZERO, new BlockPos(10, 10, 10));
        p.solidBlocks = 500; p.solidCounted = true; p.composition.put("minecraft:stone", 500L);
        p.setBounds(dim("overworld"), new BlockPos(-50, 0, -50), new BlockPos(50, 10, 50));
        assertEquals(-50, p.minX);
        assertEquals(0, p.origMinX);
        assertEquals(10, p.origMaxX);
        assertFalse(p.solidCounted);
        assertEquals(0, p.solidBlocks);
        assertTrue(p.composition.isEmpty());
    }

    @Test
    void cambiarDeDimensionNoPisaUnFondoYaElegido() {
        Perimeter p = new Perimeter("id", "Base", dim("overworld"), BlockPos.ZERO, BlockPos.ZERO);
        p.weTargetLowY = -30;
        p.setBounds(dim("the_nether"), BlockPos.ZERO, BlockPos.ZERO);
        assertEquals(-30, p.weTargetLowY);
    }

    @Test
    void soloElDuenoOUnGamemasterPuedenBorrarUnPerimetro() {
        Perimeter p = new Perimeter("id", "Base", dim("overworld"), BlockPos.ZERO, BlockPos.ZERO);
        p.requestedBy = "dueno";
        assertTrue(p.canEdit("dueno", false), "el dueño puede");
        assertTrue(p.canEdit("otro", true), "un gamemaster puede");
        assertFalse(p.canEdit("otro", false), "otro jugador no puede");
        assertFalse(p.canEdit(null, false), "sin jugador no se puede");

        p.requestedBy = null;
        assertFalse(p.canEdit("otro", false), "un perímetro sin dueño solo lo cambia un gamemaster");
        assertTrue(p.canEdit("otro", true));
    }

    @Test
    void unPerimetroFinoYLargoPasaDelTopeDeChunks() {
        // Un bloque de alto y de ancho: cabe en el límite de volumen pero son millones de chunks.
        Perimeter fino = new Perimeter("fino", "Fino", dim("overworld"), new BlockPos(0, 64, 0), new BlockPos(100_000_000, 64, 0));
        assertNotNull(fino.chunkLimitError());

        assertNull(Perimeter.chunkLimitError(0, 0, 1023, 1023), "64×64 chunks justos caben");
        assertNotNull(Perimeter.chunkLimitError(0, 0, 1024, 0), "65 chunks de largo no");
        assertNotNull(Perimeter.chunkLimitError(0, -1, 0, 1023), "cruzar el cero también cuenta el chunk -1");
        assertNotNull(Perimeter.chunkLimitError(-30_000_000, 0, 30_000_000, 0), "las esquinas extremas no desbordan");
    }
}
