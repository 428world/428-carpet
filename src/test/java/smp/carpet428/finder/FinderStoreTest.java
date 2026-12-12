package smp.carpet428.finder;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterEach;
import smp.carpet428.TestDirs;

class FinderStoreTest {
    @Test
    void losNombresDeLugarSonAlfanumericosDeHasta48() {
        assertTrue(FinderStore.isValidName("Almacen1"));
        assertTrue(FinderStore.isValidName("a".repeat(48)));
        assertFalse(FinderStore.isValidName("a".repeat(49)));
        assertFalse(FinderStore.isValidName(""));
        assertFalse(FinderStore.isValidName(null));
        assertFalse(FinderStore.isValidName("mi_almacen"), "el guion bajo no se admite");
        assertFalse(FinderStore.isValidName("almacén"));
        assertFalse(FinderStore.isValidName("dos palabras"));
    }

    @AfterEach
    void sinDatosDeOtrosTests() {
        FinderStore.loadFrom(TestDirs.fresh("finder-vacio").resolve("carpet428_finder.json"));
    }

    @Test
    void losLugaresSobrevivenAUnReinicio() {
        Path file = TestDirs.fresh("finder").resolve("carpet428_finder.json");
        FinderStore.loadFrom(file);
        FinderPlace place = new FinderPlace();
        place.name = "Almacen";
        place.dimension = "minecraft:overworld";
        place.minX = -5; place.maxX = 20; place.minY = 60; place.maxY = 70;
        place.excluded.add("minecraft:dirt");
        FinderStore.put(place);
        FinderPlace otro = new FinderPlace();
        otro.name = "Viejo";
        otro.dimension = "minecraft:overworld";
        FinderStore.put(otro);
        FinderStore.remove("viejo");

        FinderStore.loadFrom(file);
        FinderPlace back = FinderStore.get("ALMACEN");
        assertNotNull(back);
        assertEquals("Almacen", back.name);
        assertEquals(20, back.maxX);
        assertTrue(back.excluded.contains("minecraft:dirt"), "los bloques excluidos se recuerdan");
        assertNotNull(back.containers, "los cofres se vuelven a escanear, pero la lista existe");
        assertNull(FinderStore.get("viejo"));
    }

    @Test
    void unLugarConNombreInvalidoSeDescartaYSeLimpiaElArchivo() throws Exception {
        Path file = TestDirs.write(TestDirs.fresh("finder-sucio").resolve("carpet428_finder.json"), """
            {"almacen": {"name": "Almacen", "dimension": "minecraft:overworld"},
             "malo": {"name": "mal nombre", "dimension": "minecraft:overworld"}}""");
        FinderStore.loadFrom(file);
        assertNotNull(FinderStore.get("almacen"));
        assertEquals(1, FinderStore.all().size());
        assertFalse(Files.readString(file).contains("mal nombre"), "el archivo se reescribe sin el lugar inválido");
    }
}
