package smp.carpet428.guides;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class GuideStoreTest {
    @TempDir Path base;

    @BeforeEach
    void cargar() { GuideStore.loadFrom(base); }

    private static List<String> titles(String folder) {
        return GuideStore.library("es").guides.stream().filter(g -> g.folder.equals(folder)).map(g -> g.title).toList();
    }

    private static String markdown(String folder, String title) {
        return GuideStore.library("es").guides.stream().filter(g -> g.folder.equals(folder) && g.title.equals(title)).findFirst().orElseThrow().markdown;
    }

    @Test
    void losNombresTambienValenComoArchivoEnWindows() {
        assertTrue(GuideStore.valid("Granja de hierro (v2)"));
        assertTrue(GuideStore.valid("Ñandú & Cía."+"x"));
        assertFalse(GuideStore.valid(null));
        assertFalse(GuideStore.valid(""));
        assertFalse(GuideStore.valid("a/b"));
        assertFalse(GuideStore.valid("dos:puntos"));
        assertFalse(GuideStore.valid(".oculta"));
        assertFalse(GuideStore.valid("acaba en punto."));
        assertFalse(GuideStore.valid(" espacio"));
        assertFalse(GuideStore.valid("CON"));
        assertFalse(GuideStore.valid("lpt1"));
        assertFalse(GuideStore.valid("x".repeat(65)));
        assertTrue(GuideStore.valid("x".repeat(64)));
    }

    @Test
    void crearUnaGuiaConTituloRepetidoLeAnadeUnNumero() {
        assertTrue(GuideStore.create("es", "", "Hierro", ""));
        assertTrue(GuideStore.create("es", "", "Hierro", "texto"));
        assertEquals(List.of("Hierro", "Hierro 2"), titles(""));
        assertEquals("# Hierro\n\n", markdown("", "Hierro"), "una guía nueva vacía empieza con su título");
        assertEquals("texto", markdown("", "Hierro 2"));
    }

    @Test
    void losIdiomasSonIndependientesYUnoDesconocidoNoSeAdmite() {
        assertTrue(GuideStore.create("en", "", "Iron", ""));
        assertTrue(GuideStore.library("es").guides.isEmpty());
        assertFalse(GuideStore.create("fr", "", "Fer", ""));
        assertTrue(GuideStore.library("fr").guides.isEmpty());
    }

    @Test
    void guardarSobrescribeYRechazaTextosDemasiadoLargos() {
        GuideStore.create("es", "", "Notas", "uno");
        assertTrue(GuideStore.save("es", "", "Notas", "dos"));
        assertEquals("dos", markdown("", "Notas"));
        assertFalse(GuideStore.save("es", "", "Notas", "x".repeat(GuideStore.MAX_MARKDOWN + 1)));
        assertFalse(GuideStore.save("es", "No existe", "Notas", "x"), "no se puede guardar en una carpeta que no existe");
        assertFalse(GuideStore.save("es", "", "Notas", null));
    }

    @Test
    void lasGuiasNuevasVanAlFinalYSePuedenReordenar() {
        GuideStore.create("es", "", "C", "");
        GuideStore.create("es", "", "A", "");
        GuideStore.create("es", "", "B", "");
        assertEquals(List.of("C", "A", "B"), titles(""), "el orden de creación se respeta, no el alfabético");
        assertTrue(GuideStore.move("es", "", "B", -1));
        assertEquals(List.of("C", "B", "A"), titles(""));
        assertFalse(GuideStore.move("es", "", "C", -1), "la primera no puede subir más");
        assertFalse(GuideStore.move("es", "", "A", 1), "la última no puede bajar más");
        assertTrue(GuideStore.moveTo("es", "", "A", 0));
        assertEquals(List.of("A", "C", "B"), titles(""));
        assertFalse(GuideStore.moveTo("es", "", "A", 5));
    }

    @Test
    void lasGuiasCopiadasAMandoSeOrdenanAlfabeticamenteDetras() throws IOException {
        GuideStore.create("es", "", "Zeta", "");
        Files.writeString(base.resolve("es").resolve("beta.md"), "b");
        Files.writeString(base.resolve("es").resolve("Alfa.md"), "a");
        Files.writeString(base.resolve("es").resolve("no es guía.txt"), "x");
        GuideStore.reload();
        assertEquals(List.of("Zeta", "Alfa", "beta"), titles(""));
    }

    @Test
    void unaGuiaBorradaAManoDesapareceDelOrden() throws IOException {
        GuideStore.create("es", "", "A", "");
        GuideStore.create("es", "", "B", "");
        GuideStore.create("es", "", "C", "");
        Files.delete(base.resolve("es").resolve("B.md"));
        GuideStore.reload();
        assertEquals(List.of("A", "C"), titles(""));
    }

    @Test
    void renombrarMantieneLaPosicion() {
        GuideStore.create("es", "", "A", "");
        GuideStore.create("es", "", "B", "");
        GuideStore.create("es", "", "C", "");
        assertTrue(GuideStore.rename("es", "", "B", "Be"));
        assertEquals(List.of("A", "Be", "C"), titles(""));
        assertFalse(GuideStore.rename("es", "", "A", "C"), "no pisa otra guía");
        assertFalse(GuideStore.rename("es", "", "X", "Y"), "no existe");
    }

    @Test
    void borrarMandaLaGuiaALaPapelera() throws IOException {
        GuideStore.create("es", "", "Vieja", "contenido");
        assertTrue(GuideStore.delete("es", "", "Vieja"));
        assertEquals(List.of(), titles(""));
        Path trash = base.resolve("es").resolve(".papelera");
        try (var files = Files.list(trash)) {
            Path saved = files.findFirst().orElseThrow();
            assertTrue(saved.getFileName().toString().endsWith(" Vieja.md"));
            assertEquals("contenido", Files.readString(saved), "lo borrado se puede recuperar");
        }
        assertFalse(GuideStore.delete("es", "", "Vieja"));
    }

    @Test
    void lasCarpetasAgrupanGuiasYSePuedenMover() {
        assertTrue(GuideStore.createFolder("es", "Granjas"));
        assertTrue(GuideStore.createFolder("es", "granjas"), "un nombre repetido (sin importar mayúsculas) recibe número");
        assertEquals(List.of("Granjas", "granjas 2"), GuideStore.library("es").folders);

        GuideStore.create("es", "", "Hierro", "h");
        GuideStore.create("es", "Granjas", "Hierro", "otra");
        assertTrue(GuideStore.setFolder("es", "", "Hierro", "Granjas"));
        assertEquals(List.of(), titles(""));
        assertEquals(List.of("Hierro", "Hierro 2"), titles("Granjas"), "al moverla no pisa la que ya había");
        assertEquals("h", markdown("Granjas", "Hierro 2"));

        assertTrue(GuideStore.moveFolder("es", "granjas 2", -1));
        assertEquals(List.of("granjas 2", "Granjas"), GuideStore.library("es").folders);
    }

    @Test
    void renombrarYBorrarCarpetas() {
        GuideStore.createFolder("es", "Redstone");
        GuideStore.createFolder("es", "Granjas");
        GuideStore.create("es", "Redstone", "Puertas", "p");
        assertFalse(GuideStore.renameFolder("es", "Redstone", "granjas"), "no puede llamarse igual que otra");
        assertTrue(GuideStore.renameFolder("es", "Redstone", "Circuitos"));
        assertEquals(List.of("Circuitos", "Granjas"), GuideStore.library("es").folders);
        assertEquals(List.of("Puertas"), titles("Circuitos"));

        assertTrue(GuideStore.deleteFolder("es", "Circuitos"));
        assertEquals(List.of("Granjas"), GuideStore.library("es").folders);
        assertTrue(GuideStore.library("es").guides.isEmpty(), "sus guías se van con ella");
        assertFalse(GuideStore.deleteFolder("es", "Circuitos"));
    }
}
