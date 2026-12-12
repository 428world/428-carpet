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

    @Test
    void guardarOtraVezSustituyeLaPosicionAnterior() {
        UUID p = UUID.randomUUID();
        CameraModeStore.save(p, new CameraModeStore.SavedState("minecraft:overworld", 0, 0, 0, 0, 0, "survival"));
        CameraModeStore.save(p, new CameraModeStore.SavedState("minecraft:overworld", 9, 9, 9, 0, 0, "creative"));
        assertEquals("creative", CameraModeStore.pop(p).gameMode);
    }

    @Test
    void cadaJugadorTieneSuPosicion() {
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        CameraModeStore.save(a, new CameraModeStore.SavedState("minecraft:overworld", 1, 1, 1, 0, 0, "survival"));
        assertNull(CameraModeStore.pop(b));
        assertNotNull(CameraModeStore.pop(a));
    }
}
