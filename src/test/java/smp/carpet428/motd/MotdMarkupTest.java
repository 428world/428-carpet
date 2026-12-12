package smp.carpet428.motd;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.TextColor;
import org.junit.jupiter.api.Test;

/** Marcas de las tareas del MOTD: \red, \bold, \reset… */
class MotdMarkupTest {
    @Test
    void lasMarcasNoSeVenYDanFormato() {
        Component c = MotdMarkup.parse("\\redHola \\boldmundo");
        assertEquals("Hola mundo", c.getString());
        List<Component> parts = c.getSiblings();
        assertEquals(2, parts.size());
        assertEquals(TextColor.fromLegacyFormat(ChatFormatting.RED), parts.get(0).getStyle().getColor());
        assertFalse(parts.get(0).getStyle().isBold());
        assertEquals(TextColor.fromLegacyFormat(ChatFormatting.RED), parts.get(1).getStyle().getColor(), "el color sigue");
        assertTrue(parts.get(1).getStyle().isBold());
    }

    @Test
    void ganaLaMarcaMasLarga() {
        // \dark_red no debe leerse como \dark… ni dejar «_red» a la vista.
        Component c = MotdMarkup.parse("\\dark_redX");
        assertEquals("X", c.getString());
        assertEquals(TextColor.fromLegacyFormat(ChatFormatting.DARK_RED), c.getSiblings().get(0).getStyle().getColor());
    }

    @Test
    void resetQuitaTodoElFormato() {
        Component c = MotdMarkup.parse("\\gold\\italicA\\resetB");
        Component b = c.getSiblings().get(1);
        assertEquals("B", b.getString());
        assertNull(b.getStyle().getColor());
        assertFalse(b.getStyle().isItalic());
    }

    @Test
    void unaBarraQueNoEsMarcaSeQueda() {
        assertEquals("C:\\carpeta \\foo", MotdMarkup.parse("C:\\carpeta \\foo").getString());
        assertEquals("", MotdMarkup.parse("").getString());
    }
}
