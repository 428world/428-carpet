package smp.carpet428.client;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import smp.carpet428.guides.GuideDocument;
import smp.carpet428.guides.GuideStore;

class GuideFilesTest {
    @TempDir Path dir;

    @Test
    void elNombreDelArchivoSeConvierteEnUnTituloQueElServidorAcepta() {
        assertEquals("Granja de hierro", GuideFiles.title("Granja de hierro.md"));
        assertEquals("Notas", GuideFiles.title("Notas.MARKDOWN"));
        assertEquals("a-b-c", GuideFiles.title("a/b\\c"));
        assertEquals("Hola mundo", GuideFiles.title("Hola*?  mundo.md"));
        assertEquals("oculto", GuideFiles.title("..oculto.md"));
        assertEquals("Guía importada", GuideFiles.title(".md"));
        assertEquals("Guía importada", GuideFiles.title("con.md"));
        assertEquals(64, GuideFiles.title("x".repeat(100) + ".md").length());
        for (String name : List.of("Granja de hierro.md", "a/b\\c", "..oculto.md", "x".repeat(100), "fin....md", "¿qué?.md"))
            assertTrue(GuideStore.valid(GuideFiles.title(name)), name);
    }

    @Test
    void importarQuitaElBomYLosFinalesDeLineaDeWindows() throws IOException {
        Path f = dir.resolve("Receta.md");
        Files.writeString(f, "\uFEFF# Hola\r\nlínea\r\n");
        GuideFiles.Imported imp = GuideFiles.read(f);
        assertNotNull(imp);
        assertEquals("Receta", imp.title());
        assertEquals("# Hola\nlínea\n", imp.markdown());
    }

    @Test
    void unArchivoDemasiadoGrandeNoSeImporta() throws IOException {
        Path f = dir.resolve("grande.md");
        Files.writeString(f, "x".repeat(GuideFiles.MAX_CHARS + 1));
        assertNull(GuideFiles.read(f));
        assertNull(GuideFiles.read(dir.resolve("no-existe.md")));
    }

    @Test
    void soloSeImportanTextosMarkdown() throws IOException {
        Path md = Files.writeString(dir.resolve("a.md"), "");
        Path txt = Files.writeString(dir.resolve("b.TXT"), "");
        Path png = Files.writeString(dir.resolve("c.png"), "");
        assertTrue(GuideFiles.isMarkdown(md));
        assertTrue(GuideFiles.isMarkdown(txt));
        assertFalse(GuideFiles.isMarkdown(png));
        assertFalse(GuideFiles.isMarkdown(dir), "una carpeta no es una guía");
    }

    @Test
    void exportarRespetaLasCarpetasSiSePide() throws IOException {
        List<GuideDocument> guides = List.of(new GuideDocument("", "Raíz", "r"), new GuideDocument("Granjas", "Hierro", "h"));
        GuideFiles.writeAll(dir.resolve("con"), guides, true);
        assertEquals("h", Files.readString(dir.resolve("con").resolve("Granjas").resolve("Hierro.md")));
        assertEquals("r", Files.readString(dir.resolve("con").resolve("Raíz.md")));
        GuideFiles.writeAll(dir.resolve("plano"), guides, false);
        assertTrue(Files.exists(dir.resolve("plano").resolve("Hierro.md")));
    }
}
