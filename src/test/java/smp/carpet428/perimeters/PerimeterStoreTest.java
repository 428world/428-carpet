package smp.carpet428.perimeters;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PerimeterStoreTest {
    private static Perimeter perimeter(String id, String name) {
        Perimeter p = new Perimeter();
        p.id = id;
        p.name = name;
        p.dimension = "minecraft:overworld";
        return p;
    }

    @Test
    void seEncuentraPorIdONombreSinDistinguirMayusculas() {
        PerimeterStore.put(perimeter("ps-a1", "Granja Slime"));
        try {
            assertNotNull(PerimeterStore.get("ps-a1"));
            assertNotNull(PerimeterStore.get("PS-A1"));
            assertNotNull(PerimeterStore.get("granja slime"));
            assertNull(PerimeterStore.get("otra"));
            assertNull(PerimeterStore.get(null));
        } finally {
            PerimeterStore.remove("ps-a1");
        }
    }

    @Test
    void borrarPorNombreQuitaElPerimetroYSuHudFijado() {
        UUID player = UUID.randomUUID();
        PerimeterStore.put(perimeter("ps-b1", "Mesa"));
        PerimeterStore.setPinnedHud(player, "ps-b1");
        assertEquals("ps-b1", PerimeterStore.getPinnedHud(player));
        assertTrue(PerimeterStore.remove("mesa"));
        assertNull(PerimeterStore.get("ps-b1"));
        assertNull(PerimeterStore.getPinnedHud(player));
        assertFalse(PerimeterStore.remove("mesa"));
    }

    @Test
    void unHudFijadoAUnPerimetroQueNoExisteNoSeMuestra() {
        UUID player = UUID.randomUUID();
        PerimeterStore.setPinnedHud(player, "no-existe");
        assertNull(PerimeterStore.getPinnedHud(player));
    }

    @Test
    void fijarVacioQuitaElHud() {
        UUID player = UUID.randomUUID();
        PerimeterStore.put(perimeter("ps-c1", "C"));
        try {
            PerimeterStore.setPinnedHud(player, "ps-c1");
            PerimeterStore.setPinnedHud(player, " ");
            assertNull(PerimeterStore.getPinnedHud(player));
        } finally {
            PerimeterStore.remove("ps-c1");
        }
    }

    @Test
    void lasPaletasGuardadasSeBuscanSinDistinguirMayusculas() {
        PerimeterPresetStore.put("  Test Paleta  ", List.of("minecraft:stone"));
        try {
            assertEquals(List.of("minecraft:stone"), PerimeterPresetStore.get("test paleta"));
            assertTrue(PerimeterPresetStore.all().containsKey("Test Paleta"), "el nombre se guarda sin espacios alrededor");
        } finally {
            assertTrue(PerimeterPresetStore.remove("TEST PALETA"));
        }
        assertNull(PerimeterPresetStore.get("test paleta"));
        assertFalse(PerimeterPresetStore.remove("test paleta"));
    }

    @Test
    void unaPaletaSinNombreNoSeGuarda() {
        int before = PerimeterPresetStore.all().size();
        PerimeterPresetStore.put("   ", List.of("minecraft:dirt"));
        PerimeterPresetStore.put(null, List.of("minecraft:dirt"));
        assertEquals(before, PerimeterPresetStore.all().size());
    }

    @Test
    void laCopiaDeLasPaletasNoSePuedeModificar() {
        PerimeterPresetStore.put("Test Copia", List.of("minecraft:stone"));
        try {
            List<String> copy = PerimeterPresetStore.all().get("Test Copia");
            assertThrows(UnsupportedOperationException.class, () -> copy.add("minecraft:dirt"));
        } finally {
            PerimeterPresetStore.remove("Test Copia");
        }
    }
}
