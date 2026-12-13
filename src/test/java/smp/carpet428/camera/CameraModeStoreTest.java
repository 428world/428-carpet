package smp.carpet428.camera;

import static org.junit.jupiter.api.Assertions.*;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import java.nio.file.Path;
import smp.carpet428.TestDirs;

class CameraModeStoreTest {
    @Test
    void alSalirDeCamaraSeRecuperaLaPosicionUnaSolaVez() {
        UUID p = UUID.randomUUID();
        CameraModeStore.save(p, new CameraModeStore.SavedState("minecraft:the_nether", 1.5, 64, -3, 90f, 10f, "survival"));
        CameraModeStore.SavedState back = CameraModeStore.pop(p);
        assertNotNull(back);
        assertEquals("minecraft:the_nether", back.dimension);
        assertEquals(64, back.y);
        assertEquals("survival", back.gameMode);
        assertNull(CameraModeStore.pop(p), "no se puede volver dos veces al mismo sitio");
    }

    @Test
    void siElServidorSeReiniciaEnModoCamaraSeVuelveAlSitio() {
        Path file = TestDirs.fresh("camara").resolve("carpet428_camera.json");
        CameraModeStore.loadFrom(file);
        UUID p = UUID.randomUUID();
        CameraModeStore.save(p, new CameraModeStore.SavedState("minecraft:the_end", 100.5, 50, 0, 0f, 0f, "survival"));

        CameraModeStore.loadFrom(file);
        CameraModeStore.SavedState back = CameraModeStore.pop(p);
        assertNotNull(back);
        assertEquals("minecraft:the_end", back.dimension);
        assertEquals(100.5, back.x);
        assertEquals("survival", back.gameMode);

        CameraModeStore.loadFrom(file);
        assertNull(CameraModeStore.pop(p), "tras volver, otro reinicio no te devuelve otra vez");
    }
}
