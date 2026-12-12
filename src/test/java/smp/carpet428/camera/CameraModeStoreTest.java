package smp.carpet428.camera;

import static org.junit.jupiter.api.Assertions.*;

import java.util.UUID;
import org.junit.jupiter.api.Test;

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
}
