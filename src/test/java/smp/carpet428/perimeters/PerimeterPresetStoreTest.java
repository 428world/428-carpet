package smp.carpet428.perimeters;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import smp.carpet428.TestDirs;

class PerimeterPresetStoreTest {
    @AfterEach
    void sinDatosDeOtrosTests() {
        PerimeterPresetStore.loadFrom(TestDirs.write(TestDirs.fresh("presets-vacio").resolve("carpet428_perimeter_presets.json"), "{}"));
    }

    @Test
    void elPrimerArranqueTraeElPresetDeWorldEater() {
        Path file = TestDirs.fresh("presets").resolve("carpet428_perimeter_presets.json");
        PerimeterPresetStore.loadFrom(file);
        List<String> we = PerimeterPresetStore.get("world eater");
        assertNotNull(we, "se busca sin distinguir mayúsculas");
        assertTrue(we.contains("minecraft:ancient_debris"));
        assertTrue(Files.exists(file));
    }

    @Test
    void losPresetsSobrevivenAUnReinicioYUnoBorradoNoReaparece() {
        Path file = TestDirs.fresh("presets-propios").resolve("carpet428_perimeter_presets.json");
        PerimeterPresetStore.loadFrom(file);
        PerimeterPresetStore.put("  Mesa  ", List.of("minecraft:sand", "minecraft:gravel"));
        assertTrue(PerimeterPresetStore.remove("World Eater"));

        PerimeterPresetStore.loadFrom(file);
        assertEquals(List.of("minecraft:sand", "minecraft:gravel"), PerimeterPresetStore.get("Mesa"));
        assertNull(PerimeterPresetStore.get("World Eater"), "si el admin lo borró, no se vuelve a crear");
    }

    @Test
    void unArchivoRotoNoImpideArrancarElServidor() {
        Path file = TestDirs.write(TestDirs.fresh("presets-roto").resolve("carpet428_perimeter_presets.json"), "{\"a\": [");
        assertDoesNotThrow(() -> PerimeterPresetStore.loadFrom(file));
    }
}
