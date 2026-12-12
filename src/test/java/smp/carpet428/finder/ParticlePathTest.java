package smp.carpet428.finder;

import static org.junit.jupiter.api.Assertions.*;

import java.util.HashSet;
import java.util.List;
import java.util.Random;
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

    @Test
    void nuncaSeCuelaPorUnaEsquinaNiEnHorizontalNiEnVertical() {
        // Mundos con bloques sueltos al azar: cada paso en diagonal tiene que tener libres los pasos por cada eje.
        int found = 0;
        for (long seed = 1; seed <= 30; seed++) {
            Random rnd = new Random(seed);
            Set<BlockPos> solid = new HashSet<>();
            for (int x = -2; x <= 10; x++) for (int y = 0; y < 10; y++) for (int z = -6; z <= 6; z++)
                if (rnd.nextInt(100) < 30) solid.add(new BlockPos(x, y, z));
            BlockPos start = new BlockPos(0, 2, 0), target = new BlockPos(8, 7, 3);
            solid.remove(start);
            Predicate<BlockPos> w = world(solid);
            List<BlockPos> path = ParticlePath.find(w, start, target, 20000, 32);
            if (path.isEmpty()) continue;
            found++;
            for (int i = 1; i < path.size(); i++) {
                BlockPos a = path.get(i - 1), b = path.get(i);
                assertTrue(w.test(b), "pasa por un bloque sólido: " + b);
                if (b.getX() != a.getX()) assertTrue(w.test(new BlockPos(b.getX(), a.getY(), a.getZ())), "se cuela por una esquina en X: " + a + " -> " + b);
                if (b.getY() != a.getY()) assertTrue(w.test(new BlockPos(a.getX(), b.getY(), a.getZ())), "se cuela por una esquina en Y: " + a + " -> " + b);
                if (b.getZ() != a.getZ()) assertTrue(w.test(new BlockPos(a.getX(), a.getY(), b.getZ())), "se cuela por una esquina en Z: " + a + " -> " + b);
            }
        }
        assertTrue(found >= 10, "la prueba tiene que encontrar rutas para comprobar algo: " + found);
    }

    @Test
    void andandoSoloSeMarcanLasEsquinasYLosCambiosDeAltura() {
        BlockPos a = new BlockPos(0, 1, 0), b = new BlockPos(1, 1, 0), c = new BlockPos(2, 1, 0);
        BlockPos d = new BlockPos(2, 1, 1), e = new BlockPos(2, 1, 2), f = new BlockPos(2, 2, 3);
        assertEquals(List.of(a, c, e, f), ParticlePath.smoothWalking(List.of(a, b, c, d, e, f)),
            "se quitan los puntos en mitad de un tramo recto; el giro y el escalón se quedan");
    }

    @Test
    void elCofreSeAlcanzaDesdeUnBloqueMasAbajoHastaTresMasArriba() {
        BlockPos feet = new BlockPos(0, 64, 0);
        assertTrue(ParticlePath.reaches(feet, new BlockPos(1, 63, 0)));
        assertTrue(ParticlePath.reaches(feet, new BlockPos(0, 67, 1)));
        assertFalse(ParticlePath.reaches(feet, new BlockPos(1, 62, 0)));
        assertFalse(ParticlePath.reaches(feet, new BlockPos(1, 68, 0)));
        assertFalse(ParticlePath.reaches(feet, new BlockPos(1, 64, 1)), "en diagonal no se alcanza");
    }

    /** Suelo en y=0 en todo el mundo de prueba, más lo que se añada; se anda encima de lo sólido. */
    private static Predicate<BlockPos> supported(Set<BlockPos> solid) {
        return p -> p.getY() == 1 || solid.contains(p.below());
    }

    @Test
    void andandoNoVuelaHastaUnCofreAlto() {
        // Cofre a 6 de altura encima de una columna: por el aire iría recto; andando tiene que acabar en el suelo,
        // junto a la columna, y luego subir por una escalera de bloques.
        Set<BlockPos> solid = new HashSet<>();
        for (int y = 1; y <= 5; y++) solid.add(new BlockPos(6, y, 0));
        BlockPos chest = new BlockPos(6, 6, 0);
        solid.add(chest);
        for (int s = 1; s <= 5; s++) for (int y = 1; y <= s; y++) solid.add(new BlockPos(1 + s, y, 1));
        Predicate<BlockPos> w = world(solid), sup = supported(solid);
        List<BlockPos> path = ParticlePath.findWalking(w, sup, new BlockPos(0, 1, 0), chest, 20000, 32);
        assertFalse(path.isEmpty());
        for (BlockPos p : path) {
            assertTrue(w.test(p) && w.test(p.above()), "sin sitio para el jugador: " + p);
            assertTrue(sup.test(p), "flota en el aire: " + p);
        }
        assertTrue(ParticlePath.reaches(path.get(path.size() - 1), chest));
        for (int i = 1; i < path.size(); i++) {
            BlockPos a = path.get(i - 1), b = path.get(i);
            assertEquals(1, Math.abs(a.getX() - b.getX()) + Math.abs(a.getZ() - b.getZ()), "paso en diagonal: " + a + " -> " + b);
        }
        List<BlockPos> corners = ParticlePath.smoothWalking(path);
        assertEquals(path.get(0), corners.get(0));
        assertEquals(path.get(path.size() - 1), corners.get(corners.size() - 1));
        for (int i = 1; i < corners.size(); i++) {
            BlockPos a = corners.get(i - 1), b = corners.get(i);
            assertTrue(a.getX() == b.getX() || a.getZ() == b.getZ(), "tramo en diagonal: " + a + " -> " + b);
        }
    }

    @Test
    void andandoNoSaltaMasDeUnBloque() {
        // Muro de 2 de alto a lo ancho de todo el mundo: no se puede pasar a pie.
        Set<BlockPos> solid = new HashSet<>();
        for (int z = -40; z <= 40; z++) for (int y = 1; y <= 2; y++) solid.add(new BlockPos(3, y, z));
        List<BlockPos> path = ParticlePath.findWalking(world(solid), supported(solid), new BlockPos(0, 1, 0), new BlockPos(6, 1, 0), 20000, 32);
        assertTrue(path.isEmpty());
    }
}
