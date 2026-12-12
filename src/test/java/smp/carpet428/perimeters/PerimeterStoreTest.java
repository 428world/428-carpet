package smp.carpet428.perimeters;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterEach;
import smp.carpet428.TestDirs;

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

    @AfterEach
    void sinDatosDeOtrosTests() {
        PerimeterStore.loadFrom(TestDirs.fresh("perimetros-vacio"));
    }

    @Test
    void losPerimetrosYElHudFijadoSobrevivenAUnReinicio() {
        Path data = TestDirs.fresh("perimetros");
        PerimeterStore.loadFrom(data);
        UUID player = UUID.randomUUID();
        Perimeter p = perimeter("ps-r1", "Granja Slime");
        p.minX = -64; p.maxX = 63; p.minY = -64; p.maxY = 320;
        p.palette.add("minecraft:slime_block");
        p.complete = true;
        PerimeterStore.put(p);
        PerimeterStore.setPinnedHud(player, "ps-r1");

        PerimeterStore.loadFrom(data);
        Perimeter back = PerimeterStore.get("granja slime");
        assertNotNull(back);
        assertEquals(-64, back.minX);
        assertEquals(320, back.maxY);
        assertEquals(List.of("minecraft:slime_block"), back.palette);
        assertTrue(back.complete);
        assertEquals("ps-r1", PerimeterStore.getPinnedHud(player), "el HUD fijado se recuerda");
    }

    @Test
    void losEscaneosDelFormatoAntiguoSeMigranUnaVez() throws Exception {
        Path data = TestDirs.fresh("perimetros-antiguos");
        PerimeterPresetStore.loadFrom(data.resolve("carpet428_perimeter_presets.json"));
        TestDirs.write(data.resolve("carpet428_blockers.json"), """
            {"viejo": {"id": "viejo", "dimension": "minecraft:overworld",
                       "minX": 0, "minY": -64, "minZ": 0, "maxX": 31, "maxY": 320, "maxZ": 31,
                       "scannedChunks": 4, "totalChunks": 4, "complete": true, "matchedEntries": 17,
                       "createdAt": 1000, "requestedBy": "Steve"},
             "roto": {"dimension": "minecraft:overworld"}}""");
        PerimeterStore.loadFrom(data);
        Perimeter migrated = PerimeterStore.get("viejo");
        assertNotNull(migrated);
        assertEquals(31, migrated.maxZ);
        assertEquals(17, migrated.totalMatchedBlocks);
        assertTrue(migrated.complete);
        assertEquals(PerimeterPresetStore.get("World Eater"), migrated.palette, "se busca lo mismo que buscaba el escaneo antiguo");
        assertEquals(1, PerimeterStore.all().size(), "una entrada sin id se descarta");
        assertTrue(Files.exists(data.resolve("carpet428_perimeters.json")), "se guarda en el formato nuevo");

        PerimeterStore.remove("viejo");
        PerimeterStore.loadFrom(data);
        assertNull(PerimeterStore.get("viejo"), "una vez migrado, el archivo antiguo ya no se vuelve a leer");
    }
}
