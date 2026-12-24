package smp.carpet428.stats;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerScoreEntry;
import net.minecraft.world.scores.ScoreAccess;
import net.minecraft.world.scores.ScoreHolder;
import net.minecraft.world.scores.Scoreboard;
import smp.carpet428.Carpet428;

/** Pasa a {@link GeneratedObjectives#PREFIX} los objetivos automáticos que versiones anteriores creaban con {@code ae-}. */
public final class LegacyObjectiveConversion {
    private static final String LEGACY_PREFIX = "ae-";
    /** Para rechazar en el editor los nombres que cumplen {@link #isLegacy}. */
    public static final String RESERVED_MESSAGE = "El prefijo '" + LEGACY_PREFIX + "' está reservado.";

    private LegacyObjectiveConversion() {}

    /** {@code discarded}: los que se han borrado porque ya existía su equivalente con el prefijo nuevo. */
    public record Result(int converted, int discarded) {}

    /** Si {@link #convert} cambiaría ese objetivo: uno creado a mano se renombraría o se borraría en el siguiente arranque. */
    public static boolean isLegacy(String objectiveName) {
        return objectiveName.toLowerCase(Locale.ROOT).startsWith(LEGACY_PREFIX);
    }

    /** Necesita {@link ScoreboardConfigStore} cargado. Sin objetivos antiguos no hace nada. */
    public static Result convert(Scoreboard scoreboard) {
        // Si dos solo se distinguen en las mayúsculas del prefijo, manda el que va en minúsculas: el que mantiene el mod.
        List<Objective> legacy = scoreboard.getObjectives().stream()
            .filter(o -> isLegacy(o.getName()))
            .sorted(Comparator.comparing(Objective::getName).reversed())
            .toList();
        int converted = 0;
        for (Objective old : legacy) {
            String name = GeneratedObjectives.PREFIX + old.getName().substring(LEGACY_PREFIX.length());
            Objective target = scoreboard.getObjective(name);
            if (target == null) {
                target = scoreboard.addObjective(name, old.getCriteria(), old.getDisplayName(), old.getRenderType(),
                    old.displayAutoUpdate(), old.numberFormat());
                copyScores(scoreboard, old, target);
                ScoreboardConfigStore.rename(old.getName(), name);
                converted++;
            } else {
                ScoreboardConfigStore.remove(old.getName());
            }
            for (DisplaySlot slot : DisplaySlot.values()) {
                if (scoreboard.getDisplayObjective(slot) == old) scoreboard.setDisplayObjective(slot, target);
            }
            scoreboard.removeObjective(old);
        }
        Result result = new Result(converted, legacy.size() - converted);
        if (!legacy.isEmpty()) {
            Carpet428.LOGGER.info("[Stats] Objetivos {}* convertidos a {}*: {} ({} borrados porque ya existía el nuevo)",
                LEGACY_PREFIX, GeneratedObjectives.PREFIX, result.converted(), result.discarded());
        }
        return result;
    }

    private static void copyScores(Scoreboard scoreboard, Objective from, Objective to) {
        for (PlayerScoreEntry entry : scoreboard.listPlayerScores(from)) {
            ScoreHolder holder = ScoreHolders.safeScoreHolder(entry.owner());
            // true: también en los criterios de solo lectura, como la vida o la experiencia.
            ScoreAccess score = scoreboard.getOrCreatePlayerScore(holder, to, true);
            score.set(entry.value());
            // Después de set(), que con displayAutoUpdate cambia el texto.
            score.display(entry.display());
            score.numberFormatOverride(entry.numberFormatOverride());
            if (scoreboard.getPlayerScoreInfo(holder, from).isLocked()) score.lock();
            else score.unlock();
        }
    }
}
