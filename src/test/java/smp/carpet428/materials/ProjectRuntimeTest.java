package smp.carpet428.materials;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CandleBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.properties.SlabType;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import smp.carpet428.TestMinecraft;

class ProjectRuntimeTest {
    @BeforeAll
    static void arrancarMinecraft() {
        TestMinecraft.boot();
    }

    @Test
    void laClaveLocalGuardaPosicionDentroDelChunkYAltura() {
        for (int y : new int[] {-2048, -64, 0, 319, 2047}) {
            int key = ProjectRuntime.packLocalKey(-17, y, 33);
            assertEquals(y, ProjectRuntime.unpackY(key));
            assertEquals(15, ProjectRuntime.unpackLocalX(key), "-17 cae en la columna 15 de su chunk");
            assertEquals(1, ProjectRuntime.unpackLocalZ(key));
        }
    }

    @Test
    void lasClavesOrdenanPrimeroPorAltura() {
        assertTrue(ProjectRuntime.packLocalKey(15, 10, 15) < ProjectRuntime.packLocalKey(0, 11, 0));
        assertTrue(ProjectRuntime.packLocalKey(0, -60, 0) < ProjectRuntime.packLocalKey(0, 0, 0));
    }

    @Test
    void unaLosaDobleSoloCuentaSiEsDoble() {
        var pe = new ProjectRuntime.PaletteEntry(Blocks.STONE_SLAB, 0, (byte) 2, ProjectRuntime.CHECK_DOUBLE_SLAB, (byte) 0);
        assertTrue(pe.matches(Blocks.STONE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.DOUBLE)));
        assertFalse(pe.matches(Blocks.STONE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM)));
        assertFalse(pe.matches(Blocks.STONE.defaultBlockState()));
        assertFalse(pe.matches(null));
    }

    @Test
    void lasVelasCuentanSiHayAlMenosLasPedidas() {
        var pe = new ProjectRuntime.PaletteEntry(Blocks.CANDLE, 0, (byte) 3, ProjectRuntime.CHECK_CANDLES, (byte) 3);
        assertFalse(pe.matches(Blocks.CANDLE.defaultBlockState().setValue(CandleBlock.CANDLES, 2)));
        assertTrue(pe.matches(Blocks.CANDLE.defaultBlockState().setValue(CandleBlock.CANDLES, 3)));
        assertTrue(pe.matches(Blocks.CANDLE.defaultBlockState().setValue(CandleBlock.CANDLES, 4)));
    }

    @Test
    void elAguaSoloCuentaSiEsFuente() {
        var pe = new ProjectRuntime.PaletteEntry(Blocks.WATER, -1, (byte) 0, ProjectRuntime.CHECK_FLUID_SOURCE, (byte) 0);
        assertTrue(pe.matches(Blocks.WATER.defaultBlockState()));
        assertFalse(pe.matches(Blocks.WATER.defaultBlockState().setValue(LiquidBlock.LEVEL, 2)));
    }

    private record Delta(int sub, int entry, int weight, int delta) {}

    @Test
    void ponerYQuitarUnBloqueActualizaElProgreso() {
        ProjectRuntime.PaletteEntry[] palette = {
            new ProjectRuntime.PaletteEntry(Blocks.STONE, 0, (byte) 1, ProjectRuntime.CHECK_BLOCK_ONLY, (byte) 0)
        };
        int key = ProjectRuntime.packLocalKey(3, 70, 4);
        var cb = new ProjectRuntime.ChunkBlueprint(0L, new int[] {key}, new short[] {0}, null);
        List<Delta> deltas = new ArrayList<>();
        ProjectRuntime.DeltaConsumer sink = (s, e, w, d) -> deltas.add(new Delta(s, e, w, d));

        assertEquals(1, cb.onBlockChanged(key, Blocks.STONE.defaultBlockState(), palette, sink));
        assertTrue(cb.isMatched(0));
        assertEquals(0, cb.onBlockChanged(key, Blocks.STONE.defaultBlockState(), palette, sink), "poner lo mismo otra vez no cuenta doble");
        assertEquals(1, cb.onBlockChanged(key, Blocks.AIR.defaultBlockState(), palette, sink));
        assertFalse(cb.isMatched(0));
        assertEquals(0, cb.onBlockChanged(ProjectRuntime.packLocalKey(0, 0, 0), Blocks.STONE.defaultBlockState(), palette, sink),
            "un bloque fuera del diseño no cambia nada");
        assertEquals(List.of(new Delta(0, 0, 1, 1), new Delta(0, 0, 1, -1)), deltas);
    }

    @Test
    void elProgresoGuardadoSeRecuperaIgual() {
        ProjectRuntime.PaletteEntry[] palette = {
            new ProjectRuntime.PaletteEntry(Blocks.STONE, 0, (byte) 1, ProjectRuntime.CHECK_BLOCK_ONLY, (byte) 0)
        };
        int n = 70;
        int[] keys = new int[n];
        for (int i = 0; i < n; i++) keys[i] = ProjectRuntime.packLocalKey(i % 16, i / 16, 0);
        var cb = new ProjectRuntime.ChunkBlueprint(0L, keys, new short[n], null);
        ProjectRuntime.DeltaConsumer ignore = (s, e, w, d) -> { };
        cb.onBlockChanged(keys[2], Blocks.STONE.defaultBlockState(), palette, ignore);
        cb.onBlockChanged(keys[65], Blocks.STONE.defaultBlockState(), palette, ignore);

        var copy = new ProjectRuntime.ChunkBlueprint(0L, keys, new short[n], null);
        int[] added = {0};
        copy.importBits(cb.exportBits(), palette, (s, e, w, d) -> added[0] += d);
        assertEquals(2, added[0]);
        for (int i = 0; i < n; i++) assertEquals(cb.isMatched(i), copy.isMatched(i), "bloque " + i);

        copy.clearMatches();
        assertFalse(copy.isMatched(2));
        assertFalse(copy.verified);
    }
}
