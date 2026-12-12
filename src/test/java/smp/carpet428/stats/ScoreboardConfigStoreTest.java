package smp.carpet428.stats;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class ScoreboardConfigStoreTest {
    @Test
    void losAliasSeNormalizan() {
        assertEquals("minado", ScoreboardConfigStore.normalizeAlias("  !!Minado "));
        assertEquals("bloquesminados", ScoreboardConfigStore.normalizeAlias("Bloques Minados"));
        assertEquals("", ScoreboardConfigStore.normalizeAlias(null));
        assertEquals("", ScoreboardConfigStore.normalizeAlias("!!!"));
    }

    @Test
    void unObjetivoSinConfigurarUsaLosValoresPorDefecto() {
        ScoreboardConfigStore.ObjectiveConfig cfg = ScoreboardConfigStore.getOrDefault("test_no_existe");
        assertFalse(cfg.totalEnabled);
        assertTrue(cfg.totalHumans, "por defecto el total cuenta a los humanos");
        assertFalse(cfg.totalBots);
        assertFalse(cfg.totalUnknown);
        assertEquals("", cfg.chatAlias);
        assertEquals(AreaRegion.Mode.NONE, cfg.area.mode);
    }

    @Test
    void alGuardarSeNormalizaElAliasYElTracker() {
        ScoreboardConfigStore.ObjectiveConfig cfg = new ScoreboardConfigStore.ObjectiveConfig();
        cfg.chatAlias = "!!Pico Total";
        cfg.tracker = "  carpet428:dig_all ";
        ScoreboardConfigStore.put("test_obj_a", cfg);
        try {
            ScoreboardConfigStore.ObjectiveConfig back = ScoreboardConfigStore.getOrDefault("test_obj_a");
            assertEquals("picototal", back.chatAlias);
            assertEquals(ScoreboardConfigStore.TRACKER_DIG_ALL, back.tracker);
            assertTrue(ScoreboardConfigStore.hasAnyTracker());
        } finally {
            ScoreboardConfigStore.remove("test_obj_a");
        }
    }

    @Test
    void getOrDefaultDevuelveUnaCopia() {
        ScoreboardConfigStore.ObjectiveConfig cfg = new ScoreboardConfigStore.ObjectiveConfig();
        cfg.chatAlias = "copia";
        ScoreboardConfigStore.put("test_obj_b", cfg);
        try {
            ScoreboardConfigStore.getOrDefault("test_obj_b").chatAlias = "cambiado";
            assertEquals("copia", ScoreboardConfigStore.getOrDefault("test_obj_b").chatAlias);
        } finally {
            ScoreboardConfigStore.remove("test_obj_b");
        }
    }

    @Test
    void dosObjetivosNoPuedenCompartirAlias() {
        ScoreboardConfigStore.ObjectiveConfig cfg = new ScoreboardConfigStore.ObjectiveConfig();
        cfg.chatAlias = "testmuertes";
        ScoreboardConfigStore.put("test_obj_c", cfg);
        try {
            assertEquals("test_obj_c", ScoreboardConfigStore.findAliasConflict("otro", "!!TestMuertes"));
            assertNull(ScoreboardConfigStore.findAliasConflict("test_obj_c", "testmuertes"), "el propio objetivo no choca consigo");
            assertNull(ScoreboardConfigStore.findAliasConflict("otro", "libre"));
            assertNull(ScoreboardConfigStore.findAliasConflict("otro", "  "));
        } finally {
            ScoreboardConfigStore.remove("test_obj_c");
        }
    }

    @Test
    void clearEstaReservadoParaLimpiarLaSidebar() {
        assertNotNull(ScoreboardConfigStore.findAliasConflict("cualquiera", "!!clear"));
    }

    @Test
    void sinTrackersNoSeActivaElSeguimiento() {
        ScoreboardConfigStore.ObjectiveConfig cfg = new ScoreboardConfigStore.ObjectiveConfig();
        ScoreboardConfigStore.put("test_obj_d", cfg);
        ScoreboardConfigStore.remove("test_obj_d");
        assertFalse(ScoreboardConfigStore.hasAnyTracker());
    }

    @Test
    void unJugadorDesconocidoSoloCuentaSiSeIncluyenDesconocidos() {
        ScoreboardConfigStore.ObjectiveConfig cfg = new ScoreboardConfigStore.ObjectiveConfig();
        assertFalse(ScoreboardConfigStore.isOwnerIncluded(cfg, "NadieConocido"));
        cfg.totalUnknown = true;
        assertTrue(ScoreboardConfigStore.isOwnerIncluded(cfg, "NadieConocido"));
    }
}
