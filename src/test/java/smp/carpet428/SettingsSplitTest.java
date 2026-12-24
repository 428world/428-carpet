package smp.carpet428;

import static org.junit.jupiter.api.Assertions.*;

import carpet.api.settings.Rule;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;

/** Reparto de las reglas en dos clases (piezas del mod y comportamiento de Minecraft), todas en la categoria 428. */
class SettingsSplitTest {
    private static final Set<String> DEL_MOD = Set.of(
        "syncmaticaSync", "tablero", "quickDock", "todoList", "joinMotd",
        "commandStats", "commandPerimeters", "commandProjects", "commandFinder", "commandActions",
        "commandGuide", "commandViewInventory", "commandWaypoints",
        "explorationManager", "mapShowAllPlayers", "mapSource");

    private static final Set<String> DE_JUEGO = Set.of(
        "instamineDeepslate", "allowUnlimitedPlayerSpeed", "naturalIceFormation", "phantomSpawning",
        "endermanGriefing", "updateSuppressionCrashFix", "stackableShulkersFixes",
        "reloadFakePlayers", "editBotInventory", "allowPlayerExploration",
        "commandHat", "commandHere", "commandDimension", "cameraMode", "carefulBreak", "unlockAllRecipes");

    private static Set<String> rules(Class<?> cls, String category) {
        Set<String> names = new TreeSet<>();
        for (Field f : cls.getDeclaredFields()) {
            Rule rule = f.getAnnotation(Rule.class);
            if (rule == null) continue;
            assertTrue(Modifier.isStatic(f.getModifiers()), f.getName());
            assertTrue(Arrays.asList(rule.categories()).contains(category),
                f.getName() + " deberia estar en la categoria " + category);
            assertFalse(Arrays.asList(rule.categories()).contains("CARPET428"),
                f.getName() + " no deberia estar en la categoria CARPET428");
            names.add(f.getName());
        }
        return names;
    }

    @Test
    void reglasDelModEstanEn428() {
        assertEquals(new TreeSet<>(DEL_MOD), rules(Settings428.class, "428"));
    }

    @Test
    void reglasDeJuegoEstanEn428() {
        assertEquals(new TreeSet<>(DE_JUEGO), rules(Carpet428Settings.class, "428"));
    }

    @Test
    void todasLasReglasTienenTraduccion() {
        Map<String, String> tr = new Carpet428Extension().canHasTranslations("en_us");
        assertTrue(tr.containsKey("carpet.category.428"));
        assertFalse(tr.containsKey("carpet.category.CARPET428"));
        Set<String> all = new TreeSet<>(DEL_MOD);
        all.addAll(DE_JUEGO);
        for (String name : all) {
            assertTrue(tr.containsKey("carpet.rule." + name + ".name"), name + ".name");
            assertTrue(tr.containsKey("carpet.rule." + name + ".desc"), name + ".desc");
        }
    }
}
