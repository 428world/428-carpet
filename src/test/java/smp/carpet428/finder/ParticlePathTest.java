package smp.carpet428.finder;

import static org.junit.jupiter.api.Assertions.*;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

/** Ruta de partículas del buscador: tiene que esquivar paredes y no colarse por esquinas. */
class ParticlePathTest {
    private static Predicate<BlockPos> world(Set<BlockPos> solid) {
        return p -> !solid.contains(p) && p.getY() >= 0 && p.getY() < 10;
    }

    @Test
    void enAireLibreVaRecto() {
        List<BlockPos> path = ParticlePath.find(world(Set.of()), new BlockPos(0, 5, 0), new BlockPos(6, 5, 0), 5000, 32);
        assertFalse(path.isEmpty());
        assertEquals(new BlockPos(0, 5, 0), path.get(0));
        assertEquals(new BlockPos(5, 5, 0), path.get(path.size() - 1));
        assertEquals(6, path.size());
    }

    @Test
    void rodeaUnMuroSinAtravesarlo() {
        Set<BlockPos> solid = new HashSet<>();
        for (int y = 0; y < 10; y++) for (int z = -3; z <= 3; z++) solid.add(new BlockPos(3, y, z));
        Predicate<BlockPos> w = world(solid);
        List<BlockPos> path = ParticlePath.find(w, new BlockPos(0, 5, 0), new BlockPos(6, 5, 0), 20000, 32);
        assertFalse(path.isEmpty());
        for (BlockPos p : path) assertTrue(w.test(p), "pasa por un bloque sólido: " + p);
        assertTrue(path.get(path.size() - 1).distManhattan(new BlockPos(6, 5, 0)) == 1);
        for (BlockPos p : ParticlePath.smooth(w, path)) assertTrue(w.test(p));
    }

    @Test
    void sinCaminoDevuelveVacio() {
        Set<BlockPos> solid = new HashSet<>();
        BlockPos chest = new BlockPos(5, 5, 5);
        for (var d : net.minecraft.core.Direction.values()) solid.add(chest.relative(d));
        assertTrue(ParticlePath.find(world(solid), new BlockPos(0, 5, 0), chest, 20000, 32).isEmpty());
    }

    @Test
    void elOrigenDentroDeUnBloqueNoBusca() {
        Set<BlockPos> solid = Set.of(new BlockPos(0, 5, 0));
        assertTrue(ParticlePath.find(world(solid), new BlockPos(0, 5, 0), new BlockPos(4, 5, 0), 5000, 32).isEmpty());
    }

    @Test
    void suavizarQuitaPuntosEnLineaRecta() {
        Predicate<BlockPos> w = world(Set.of());
        List<BlockPos> path = ParticlePath.find(w, new BlockPos(0, 5, 0), new BlockPos(10, 5, 0), 5000, 32);
        assertEquals(List.of(new BlockPos(0, 5, 0), new BlockPos(9, 5, 0)), ParticlePath.smooth(w, path));
    }
}
