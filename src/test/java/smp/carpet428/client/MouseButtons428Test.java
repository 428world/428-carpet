package smp.carpet428.client;

import static org.junit.jupiter.api.Assertions.*;

import com.mojang.blaze3d.platform.InputConstants;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** Si Mojang vuelve a renumerar los botones del ratón, estos tests fallan antes de llegar al juego. */
class MouseButtons428Test {
    @Test
    void traduceLosBotonesDeMinecraftALaNumeracionClasica() {
        assertEquals(MouseButtons428.LEFT, MouseButtons428.classic(InputConstants.MOUSE_BUTTON_LEFT));
        assertEquals(MouseButtons428.RIGHT, MouseButtons428.classic(InputConstants.MOUSE_BUTTON_RIGHT));
        assertEquals(MouseButtons428.MIDDLE, MouseButtons428.classic(InputConstants.MOUSE_BUTTON_MIDDLE));
    }

    /** Ninguna pantalla debe leer event.button() directamente: siempre a través de MouseButtons428. */
    @Test
    void ningunaPantallaLeeElBotonSinTraducir() throws IOException {
        List<String> malos;
        try (Stream<Path> files = Files.walk(Path.of("src/main/java"))) {
            malos = files.filter(p -> p.toString().endsWith(".java"))
                .filter(p -> !p.endsWith("MouseButtons428.java") && !p.endsWith("MouseMixin.java"))
                .filter(p -> { try { return Files.readString(p).contains(".button()"); } catch (IOException e) { return false; } })
                .map(Path::toString).toList();
        }
        assertTrue(malos.isEmpty(), "Usa MouseButtons428.classic(event) en: " + malos);
    }
}
