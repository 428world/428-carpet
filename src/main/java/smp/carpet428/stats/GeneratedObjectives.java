package smp.carpet428.stats;

/** Objetivos que crea el mod con {@code /stats scoreboard} y la API: los distingue el prefijo de su nombre. */
public final class GeneratedObjectives {
    public static final String PREFIX = "428-";
    /** Cómo se nombra el conjunto en los textos. */
    public static final String PATTERN = PREFIX + "*";

    private GeneratedObjectives() {}

    public static String nameFor(String category, String stat) {
        return PREFIX + category + "." + stat;
    }

    public static boolean isGenerated(String objectiveName) {
        return objectiveName != null && objectiveName.startsWith(PREFIX);
    }
}
