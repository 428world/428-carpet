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
        assertFalse(ScoreboardConfigStore.hasAnyTracker(), "al quitar el último objetivo con tracker se deja de seguir");
    }

    @Test
    void laZonaDelObjetivoSeConserva() {
        ScoreboardConfigStore.ObjectiveConfig cfg = new ScoreboardConfigStore.ObjectiveConfig();
        cfg.area.mode = AreaRegion.Mode.RECTANGLE;
        cfg.area.x1 = -10; cfg.area.z1 = -10; cfg.area.x2 = 10; cfg.area.z2 = 10;
        ScoreboardConfigStore.put("test_obj_zona", cfg);
        try {
            AreaRegion back = ScoreboardConfigStore.getOrDefault("test_obj_zona").area;
            assertEquals(AreaRegion.Mode.RECTANGLE, back.mode);
            assertEquals(10, back.x2);
        } finally {
            ScoreboardConfigStore.remove("test_obj_zona");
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
        try {
            assertFalse(ScoreboardConfigStore.hasAnyTracker(), "un objetivo sin tracker no activa el seguimiento");
        } finally {
            ScoreboardConfigStore.remove("test_obj_d");
        }
    }

    @Test
    void unJugadorDesconocidoSoloCuentaSiSeIncluyenDesconocidos() {
        ScoreboardConfigStore.ObjectiveConfig cfg = new ScoreboardConfigStore.ObjectiveConfig();
        assertFalse(ScoreboardConfigStore.isOwnerIncluded(cfg, "NadieConocido"));
        cfg.totalUnknown = true;
        assertTrue(ScoreboardConfigStore.isOwnerIncluded(cfg, "NadieConocido"));
    }
}
