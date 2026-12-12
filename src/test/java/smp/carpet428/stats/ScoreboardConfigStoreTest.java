package smp.carpet428.stats;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;
import java.nio.file.Path;
import java.util.List;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.AfterEach;
import smp.carpet428.TestDirs;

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

    @AfterEach
    void sinDatosDeOtrosTests() {
        ScoreboardConfigStore.loadFrom(TestDirs.fresh("scoreboard-vacio").resolve("scoreboard-config.json"));
    }

    @Test
    void laConfiguracionSobreviveAUnReinicio() {
        Path file = TestDirs.fresh("scoreboard").resolve("data").resolve("carpet428").resolve("scoreboard-config.json");
        ScoreboardConfigStore.loadFrom(file);
        ScoreboardConfigStore.ObjectiveConfig cfg = new ScoreboardConfigStore.ObjectiveConfig();
        cfg.totalEnabled = true;
        cfg.totalBots = true;
        cfg.chatAlias = "Pico";
        cfg.tracker = ScoreboardConfigStore.TRACKER_DIG_ALL;
        cfg.area.mode = AreaRegion.Mode.CUSTOM;
        cfg.area.spans.add(new int[] {0, -2, 2});
        ScoreboardConfigStore.put("test_obj_reinicio", cfg);

        ScoreboardConfigStore.loadFrom(file);
        ScoreboardConfigStore.ObjectiveConfig back = ScoreboardConfigStore.getOrDefault("test_obj_reinicio");
        assertTrue(back.totalEnabled);
        assertTrue(back.totalBots);
        assertEquals("pico", back.chatAlias);
        assertTrue(ScoreboardConfigStore.hasAnyTracker(), "tras reiniciar se sigue contando lo que había que contar");
        ResourceKey<net.minecraft.world.level.Level> overworld = ResourceKey.create(Registries.DIMENSION, Identifier.fromNamespaceAndPath("minecraft", "overworld"));
        assertTrue(back.area.contains(overworld, 1, 0), "la zona dibujada sigue funcionando");
        assertFalse(back.area.contains(overworld, 5, 0));

        ScoreboardConfigStore.remove("test_obj_reinicio");
        ScoreboardConfigStore.loadFrom(file);
        assertFalse(ScoreboardConfigStore.hasAnyTracker(), "lo quitado no vuelve");
    }

    @Test
    void unArchivoRotoNoImpideArrancarElServidor() {
        Path file = TestDirs.write(TestDirs.fresh("scoreboard-roto").resolve("scoreboard-config.json"), "{\"objectives\": {\"a\": [1, 2");
        assertDoesNotThrow(() -> ScoreboardConfigStore.loadFrom(file));
        assertFalse(ScoreboardConfigStore.hasAnyTracker());
    }

    @Test
    void unaConfiguracionEditadaAManoSeCargaNormalizada() {
        Path file = TestDirs.write(TestDirs.fresh("scoreboard-mano").resolve("scoreboard-config.json"),
            "{\"objectives\": {\"picos\": {\"chatAlias\": \"  !Pi Co \", \"tracker\": \" carpet428:dig_all \"}}}");
        ScoreboardConfigStore.loadFrom(file);
        ScoreboardConfigStore.ObjectiveConfig cfg = ScoreboardConfigStore.getOrDefault("picos");
        assertEquals("pico", cfg.chatAlias);
        assertEquals(ScoreboardConfigStore.TRACKER_DIG_ALL, cfg.tracker);
        assertTrue(ScoreboardConfigStore.hasAnyTracker(), "lo cargado del archivo empieza a contarse");
    }

    @Test
    void unMundoSinConfiguracionNoHeredaLosContadoresDelAnterior() {
        ScoreboardConfigStore.loadFrom(TestDirs.fresh("scoreboard-mundo1").resolve("scoreboard-config.json"));
        ScoreboardConfigStore.ObjectiveConfig cfg = new ScoreboardConfigStore.ObjectiveConfig();
        cfg.tracker = ScoreboardConfigStore.TRACKER_DIG_ALL;
        ScoreboardConfigStore.put("test_obj_mundo1", cfg);
        assertTrue(ScoreboardConfigStore.hasAnyTracker());

        ScoreboardConfigStore.loadFrom(TestDirs.fresh("scoreboard-mundo2").resolve("scoreboard-config.json"));
        assertFalse(ScoreboardConfigStore.hasAnyTracker());
    }
}
