package smp.carpet428.finder;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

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
}
