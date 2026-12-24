package smp.carpet428;

import carpet.api.settings.Rule;
import carpet.api.settings.RuleCategory;

/** Reglas que cambian el comportamiento de Minecraft. Las que activan piezas del mod van en {@link Settings428}. */
public class Carpet428Settings {
    @Rule(categories = {"428", RuleCategory.FEATURE})
    public static boolean allowPlayerExploration = true;

    @Rule(categories = {"428", RuleCategory.FEATURE})
    public static boolean instamineDeepslate = false;

    @Rule(categories = {"428", RuleCategory.FEATURE})
    public static boolean allowUnlimitedPlayerSpeed = false;

    @Rule(categories = {"428", RuleCategory.FEATURE})
    public static boolean naturalIceFormation = true;

    @Rule(categories = {"428", RuleCategory.FEATURE}, options = {"vanilla", "mobcap", "disable"})
    public static String phantomSpawning = "vanilla";

    @Rule(categories = {"428", RuleCategory.FEATURE}, options = {"vanilla", "farm_only", "disable"})
    public static String endermanGriefing = "vanilla";

    @Rule(categories = {"428", RuleCategory.COMMAND})
    public static boolean commandDimension = true;

    @Rule(categories = {"428", RuleCategory.FEATURE})
    public static boolean editBotInventory = true;

    @Rule(categories = {"428", RuleCategory.FEATURE}, options = {"off", "on", "restrictive"})
    public static String cameraMode = "on";

    @Rule(categories = {"428", RuleCategory.COMMAND})
    public static boolean commandHat = true;

    @Rule(categories = {"428", RuleCategory.COMMAND})
    public static boolean commandHere = true;

    @Rule(categories = {"428", RuleCategory.FEATURE, RuleCategory.COMMAND})
    public static boolean carefulBreak = true;

    @Rule(categories = {"428", RuleCategory.FEATURE})
    public static boolean reloadFakePlayers = true;

    @Rule(categories = {"428", RuleCategory.FEATURE}, options = {"false", "true", "silence"})
    public static String updateSuppressionCrashFix = "false";

    @Rule(categories = {"428", RuleCategory.FEATURE})
    public static boolean stackableShulkersFixes = false;

    @Rule(categories = {"428", RuleCategory.FEATURE})
    public static boolean unlockAllRecipes = false;

}
