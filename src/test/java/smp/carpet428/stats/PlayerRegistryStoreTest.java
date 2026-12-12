package smp.carpet428.stats;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class PlayerRegistryStoreTest {
    private static final String UUID = "0f3c2a1e-1234-4abc-8def-0123456789ab";

    @Test
    void seSacaElUuidDeLosFicherosDelMundo() {
        assertEquals(UUID, PlayerRegistryStore.extractUuidPrefix("playerdata/" + UUID + ".dat_old"));
        assertEquals(UUID, PlayerRegistryStore.extractUuidPrefix("stats/" + UUID + ".json.bak"));
        assertEquals(UUID, PlayerRegistryStore.extractUuidPrefix("advancements/" + UUID + "-copia/"));
        assertEquals(UUID, PlayerRegistryStore.extractUuidPrefix(UUID + ".dat"));
        assertEquals(UUID, PlayerRegistryStore.extractUuidPrefix("playerdata/" + UUID.toUpperCase() + ".dat"), "se devuelve en minúsculas");
    }

    @Test
    void ficherosQueNoEmpiezanPorUnUuidNoDanNada() {
        assertEquals("", PlayerRegistryStore.extractUuidPrefix(null));
        assertEquals("", PlayerRegistryStore.extractUuidPrefix("playerdata/basura.dat"));
        assertEquals("", PlayerRegistryStore.extractUuidPrefix("playerdata/" + UUID), "sin separador tras el uuid");
        assertEquals("", PlayerRegistryStore.extractUuidPrefix("playerdata/" + UUID + "_x"));
    }

    @Test
    void cambiarTipoONombreDeUnaEntradaQueNoExisteFalla() {
        assertFalse(PlayerRegistryStore.setType("no-existe", PlayerRegistryStore.EntryType.BOT));
        assertFalse(PlayerRegistryStore.setType(null, PlayerRegistryStore.EntryType.BOT));
        assertFalse(PlayerRegistryStore.setName(UUID, " "));
        assertFalse(PlayerRegistryStore.setName(UUID, "Nombre"));
    }

    @Test
    void unNombreSinRegistrarCuentaComoDesconocido() {
        assertTrue(PlayerRegistryStore.isNameIncluded("Fantasma", false, false, true));
        assertFalse(PlayerRegistryStore.isNameIncluded("Fantasma", true, true, false));
        assertTrue(PlayerRegistryStore.isNameIncluded(" ", false, false, true));
        assertFalse(PlayerRegistryStore.isNameIncluded(null, true, true, false));
    }

    @Test
    void faltaAlgunFicheroEsUnaAnomalia() {
        PlayerRegistryStore.Entry e = new PlayerRegistryStore.Entry();
        assertTrue(e.hasAnomaly());
        e.files = new PlayerRegistryStore.FilePresence(true, true, true);
        assertFalse(e.hasAnomaly());
        e.files = null;
        assertTrue(e.hasAnomaly());
    }
}
