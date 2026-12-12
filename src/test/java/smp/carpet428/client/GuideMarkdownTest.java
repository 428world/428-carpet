package smp.carpet428.client;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

/** Guías: texto para buscar/índice y los comandos que se pueden lanzar con un clic. */
class GuideMarkdownTest {
    @Test
    void textoPlanoSinMarcas() {
        assertEquals("Título negrita", GuideMarkdown.plain("## \\redTítulo **negrita**"));
        assertEquals("Hecho enlace", GuideMarkdown.plain("- [x] Hecho [enlace](https://x.y)"));
        assertEquals("cita con codigo", GuideMarkdown.plain("> cita con `codigo`"));
        assertEquals("Paso", GuideMarkdown.plain("12. Paso"));
    }

    @Test
    void encabezados() {
        assertTrue(GuideMarkdown.isHeading("# Uno"));
        assertTrue(GuideMarkdown.isHeading("###### Seis"));
        assertFalse(GuideMarkdown.isHeading("####### Siete"));
        assertFalse(GuideMarkdown.isHeading("#sin espacio"));
        assertTrue(GuideMarkdown.isHeading("\\gold\\boldTítulo antiguo"), "formato de guías heredado");
        assertFalse(GuideMarkdown.isHeading("texto normal"));
    }

    @Test
    void comandoEntreComillasInvertidas() {
        assertEquals("/tp 0 64 0", GuideMarkdown.command("Usa `/tp 0 64 0` para ir"));
        assertEquals("/spawn", GuideMarkdown.command("Escribe `\\red/spawn`"));
        assertEquals("/b", GuideMarkdown.command("`hola` y luego `/b`"), "el primer código que es comando");
    }

    @Test
    void lineaQueEmpiezaPorBarra() {
        assertEquals("/home", GuideMarkdown.command("/home — vuelve a casa"));
        assertEquals("/home set", GuideMarkdown.command("- /home set - guarda tu casa"));
    }

    @Test
    void sinComando() {
        assertNull(GuideMarkdown.command("Texto normal"));
        assertNull(GuideMarkdown.command("`/`"));
        assertNull(GuideMarkdown.command("/ 5 bloques"));
        assertNull(GuideMarkdown.command("1/2 del stack"));
    }
}
