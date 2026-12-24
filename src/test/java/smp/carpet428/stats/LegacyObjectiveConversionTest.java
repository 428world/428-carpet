package smp.carpet428.stats;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.numbers.BlankFormat;
import net.minecraft.network.chat.numbers.FixedFormat;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerScoreEntry;
import net.minecraft.world.scores.ScoreHolder;
import net.minecraft.world.scores.Scoreboard;
import net.minecraft.world.scores.criteria.ObjectiveCriteria;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import smp.carpet428.TestDirs;
import smp.carpet428.TestMinecraft;
import smp.carpet428.stats.LegacyObjectiveConversion.Result;
import smp.carpet428.stats.ScoreboardConfigStore.ObjectiveConfig;

/** Los objetivos {@code ae-*} de versiones anteriores pasan a {@code 428-*} al arrancar. */
class LegacyObjectiveConversionTest {
    private final Scoreboard scoreboard = new Scoreboard();
    private Path configFile;

    @BeforeAll
    static void minecraft() {
        TestMinecraft.boot();
    }

    @BeforeEach
    void configuracionVacia() {
        configFile = TestDirs.fresh("conversion").resolve("scoreboard-config.json");
        ScoreboardConfigStore.loadFrom(configFile);
    }

    @AfterEach
    void sinDatosParaOtrosTests() {
        ScoreboardConfigStore.loadFrom(TestDirs.fresh("scoreboard-vacio").resolve("scoreboard-config.json"));
    }

    @Test
    void conservaLosDatosDelObjetivo() {
        ObjectiveCriteria criterio = ObjectiveCriteria.byName("minecraft.mined:minecraft.stone").orElseThrow();
        Objective viejo = scoreboard.addObjective("ae-mined.stone", criterio, Component.literal("Piedra"),
            ObjectiveCriteria.RenderType.HEARTS, true, BlankFormat.INSTANCE);
        puntuar(viejo, "Ana", 120);
        puntuar(viejo, "Luis", 7);
        FixedFormat formato = new FixedFormat(Component.literal("siete"));
        var luis = scoreboard.getOrCreatePlayerScore(ScoreHolder.forNameOnly("Luis"), viejo);
        luis.display(Component.literal("Luisito"));
        luis.numberFormatOverride(formato);

        assertEquals(new Result(1, 0), LegacyObjectiveConversion.convert(scoreboard));

        assertNull(scoreboard.getObjective("ae-mined.stone"));
        Objective nuevo = scoreboard.getObjective("428-mined.stone");
        assertSame(criterio, nuevo.getCriteria());
        assertEquals("Piedra", nuevo.getDisplayName().getString());
        assertEquals(ObjectiveCriteria.RenderType.HEARTS, nuevo.getRenderType());
        assertTrue(nuevo.displayAutoUpdate());
        assertEquals(BlankFormat.INSTANCE, nuevo.numberFormat());
        Map<String, PlayerScoreEntry> puntuaciones = puntuaciones(nuevo);
        assertEquals(2, puntuaciones.size());
        assertEquals(120, puntuaciones.get("Ana").value());
        assertEquals(new PlayerScoreEntry("Luis", 7, Component.literal("Luisito"), formato), puntuaciones.get("Luis"));
    }

    @Test
    void conservaLasPosicionesEnPantallaYLaConfiguracion() {
        Objective viejo = objetivo("ae-mined.stone");
        scoreboard.setDisplayObjective(DisplaySlot.SIDEBAR, viejo);
        scoreboard.setDisplayObjective(DisplaySlot.TEAM_RED, viejo);
        ObjectiveConfig cfg = new ObjectiveConfig();
        cfg.totalEnabled = true;
        cfg.totalHumans = false;
        cfg.totalBots = true;
        cfg.totalUnknown = true;
        cfg.chatAlias = "piedra";
        cfg.displayNameMarkup = "&aPiedra";
        cfg.tracker = ScoreboardConfigStore.TRACKER_DIG_ALL;
        cfg.area.mode = AreaRegion.Mode.RECTANGLE;
        cfg.area.x2 = 10;
        ScoreboardConfigStore.put("ae-mined.stone", cfg);

        LegacyObjectiveConversion.convert(scoreboard);

        Objective nuevo = scoreboard.getObjective("428-mined.stone");
        for (DisplaySlot slot : DisplaySlot.values()) {
            boolean enPantalla = slot == DisplaySlot.SIDEBAR || slot == DisplaySlot.TEAM_RED;
            assertSame(enPantalla ? nuevo : null, scoreboard.getDisplayObjective(slot), slot.name());
        }
        ScoreboardConfigStore.loadFrom(configFile);
        ObjectiveConfig guardada = ScoreboardConfigStore.getOrDefault("428-mined.stone");
        assertTrue(guardada.totalEnabled);
        assertFalse(guardada.totalHumans);
        assertTrue(guardada.totalBots);
        assertTrue(guardada.totalUnknown);
        assertEquals("piedra", guardada.chatAlias);
        assertEquals("&aPiedra", guardada.displayNameMarkup);
        assertEquals(ScoreboardConfigStore.TRACKER_DIG_ALL, guardada.tracker);
        assertEquals(AreaRegion.Mode.RECTANGLE, guardada.area.mode);
        assertEquals(10, guardada.area.x2);
        assertEquals("428-mined.stone", ScoreboardConfigStore.findAliasConflict("otro", "piedra"), "el alias ya no es del ae-*");
    }

    @Test
    void conservaLasPuntuacionesQueLosComandosNoPuedenCambiar() {
        Objective vida = objetivo("ae-vida", ObjectiveCriteria.HEALTH);
        puntuar(vida, "Ana", 20);
        Objective voto = objetivo("ae-voto", ObjectiveCriteria.TRIGGER);
        puntuar(voto, "Ana", 1);
        puntuar(voto, "Luis", 2);
        scoreboard.getOrCreatePlayerScore(ScoreHolder.forNameOnly("Ana"), voto).lock();
        scoreboard.getOrCreatePlayerScore(ScoreHolder.forNameOnly("Luis"), voto).unlock();

        LegacyObjectiveConversion.convert(scoreboard);

        assertEquals(20, puntuaciones(scoreboard.getObjective("428-vida")).get("Ana").value());
        Objective nuevo = scoreboard.getObjective("428-voto");
        assertTrue(scoreboard.getPlayerScoreInfo(ScoreHolder.forNameOnly("Ana"), nuevo).isLocked());
        assertFalse(scoreboard.getPlayerScoreInfo(ScoreHolder.forNameOnly("Luis"), nuevo).isLocked());
    }

    @Test
    void siYaExisteEl428SeConservaYOcupaElSitioDelViejo() {
        Objective viejo = objetivo("ae-mined.stone");
        puntuar(viejo, "Ana", 1);
        puntuar(viejo, "Luis", 5);
        scoreboard.setDisplayObjective(DisplaySlot.SIDEBAR, viejo);
        Objective actual = objetivo("428-mined.stone");
        puntuar(actual, "Ana", 50);
        scoreboard.setDisplayObjective(DisplaySlot.LIST, actual);
        ScoreboardConfigStore.put("ae-mined.stone", conAlias("viejo"));
        ScoreboardConfigStore.put("428-mined.stone", conAlias("actual"));

        assertEquals(new Result(0, 1), LegacyObjectiveConversion.convert(scoreboard));

        assertNull(scoreboard.getObjective("ae-mined.stone"));
        assertSame(actual, scoreboard.getObjective("428-mined.stone"));
        assertEquals(1, puntuaciones(actual).size());
        assertEquals(50, puntuaciones(actual).get("Ana").value());
        assertSame(actual, scoreboard.getDisplayObjective(DisplaySlot.SIDEBAR));
        assertSame(actual, scoreboard.getDisplayObjective(DisplaySlot.LIST));
        ScoreboardConfigStore.loadFrom(configFile);
        assertEquals("actual", ScoreboardConfigStore.getOrDefault("428-mined.stone").chatAlias);
        assertNull(ScoreboardConfigStore.findAliasConflict("otro", "viejo"), "el alias del ae-* queda libre");
    }

    @Test
    void reconoceElPrefijoViejoSinDistinguirMayusculas() {
        puntuar(objetivo("AE-custom.jump"), "Ana", 3);
        puntuar(objetivo("AE-mined.dirt"), "Ana", 1);
        puntuar(objetivo("ae-mined.dirt"), "Ana", 9);

        assertEquals(new Result(2, 1), LegacyObjectiveConversion.convert(scoreboard));

        assertEquals(Set.of("428-custom.jump", "428-mined.dirt"), Set.copyOf(scoreboard.getObjectiveNames()));
        assertEquals(9, puntuaciones(scoreboard.getObjective("428-mined.dirt")).get("Ana").value(),
            "entre dos que solo cambian en mayúsculas queda el que mantenía el mod");
    }

    @Test
    void noTocaLosDemasObjetivos() {
        Objective ajeno = objetivo("aeropuerto");
        puntuar(ajeno, "Ana", 4);
        scoreboard.setDisplayObjective(DisplaySlot.SIDEBAR, ajeno);
        ScoreboardConfigStore.put("aeropuerto", conAlias("vuelos"));
        Objective conPrefijoDentro = objetivo("mi_ae-mined");
        objetivo("ae-mined.stone");

        assertEquals(new Result(1, 0), LegacyObjectiveConversion.convert(scoreboard));

        assertSame(ajeno, scoreboard.getObjective("aeropuerto"));
        assertEquals(4, puntuaciones(ajeno).get("Ana").value());
        assertSame(ajeno, scoreboard.getDisplayObjective(DisplaySlot.SIDEBAR));
        assertEquals("vuelos", ScoreboardConfigStore.getOrDefault("aeropuerto").chatAlias);
        assertSame(conPrefijoDentro, scoreboard.getObjective("mi_ae-mined"));
    }

    @Test
    void unaSegundaEjecucionNoCambiaNada() throws IOException {
        puntuar(objetivo("ae-mined.stone"), "Ana", 12);
        ScoreboardConfigStore.put("ae-mined.stone", conAlias("piedra"));
        LegacyObjectiveConversion.convert(scoreboard);
        Objective convertido = scoreboard.getObjective("428-mined.stone");
        scoreboard.setDisplayObjective(DisplaySlot.SIDEBAR, convertido);
        String configuracion = Files.readString(configFile);

        assertEquals(new Result(0, 0), LegacyObjectiveConversion.convert(scoreboard));

        assertEquals(List.of(convertido), List.copyOf(scoreboard.getObjectives()));
        assertEquals(12, puntuaciones(convertido).get("Ana").value());
        assertSame(convertido, scoreboard.getDisplayObjective(DisplaySlot.SIDEBAR));
        assertEquals(configuracion, Files.readString(configFile));
    }

    @Test
    void siElServidorSeCortoAntesDeGuardarElMundoLaConfiguracionNoSePierde() {
        // La configuración se guarda al momento y el scoreboard con el mundo: puede volver el ae-* con ella ya convertida.
        objetivo("ae-mined.stone");
        ScoreboardConfigStore.put("428-mined.stone", conAlias("piedra"));

        LegacyObjectiveConversion.convert(scoreboard);

        assertEquals("piedra", ScoreboardConfigStore.getOrDefault("428-mined.stone").chatAlias);
    }

    private static ObjectiveConfig conAlias(String alias) {
        ObjectiveConfig cfg = new ObjectiveConfig();
        cfg.chatAlias = alias;
        return cfg;
    }

    private Objective objetivo(String nombre) {
        return objetivo(nombre, ObjectiveCriteria.DUMMY);
    }

    private Objective objetivo(String nombre, ObjectiveCriteria criterio) {
        return scoreboard.addObjective(nombre, criterio, Component.literal(nombre), criterio.getDefaultRenderType(), false, null);
    }

    private void puntuar(Objective objetivo, String jugador, int puntos) {
        scoreboard.getOrCreatePlayerScore(ScoreHolder.forNameOnly(jugador), objetivo, true).set(puntos);
    }

    private Map<String, PlayerScoreEntry> puntuaciones(Objective objetivo) {
        return scoreboard.listPlayerScores(objetivo).stream()
            .collect(Collectors.toMap(PlayerScoreEntry::owner, Function.identity()));
    }

    @Test
    void reconoceLosNombresQueSeConvertirianAlArrancar() {
        assertTrue(LegacyObjectiveConversion.isLegacy("ae-evento"));
        assertTrue(LegacyObjectiveConversion.isLegacy("AE-Evento"));
        assertFalse(LegacyObjectiveConversion.isLegacy("428-evento"));
        assertFalse(LegacyObjectiveConversion.isLegacy("mina_ae-x"));
        assertFalse(LegacyObjectiveConversion.isLegacy("aereo"));
    }
}
