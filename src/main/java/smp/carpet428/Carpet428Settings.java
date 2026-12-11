package smp.carpet428;

import carpet.api.settings.Rule;
import carpet.api.settings.RuleCategory;

public class Carpet428Settings {
    @Rule(categories = {"CARPET428", RuleCategory.COMMAND})
    public static boolean explorationManager = true;

    @Rule(categories = {"CARPET428", RuleCategory.FEATURE})
    public static boolean allowPlayerExploration = true;

    @Rule(categories = {"CARPET428", RuleCategory.FEATURE})
    public static boolean mapShowAllPlayers = true;

    @Rule(categories = {"CARPET428", RuleCategory.FEATURE})
    public static boolean instamineDeepslate = false;

    @Rule(categories = {"CARPET428", RuleCategory.FEATURE})
    public static boolean allowUnlimitedPlayerSpeed = false;

    @Rule(categories = {"CARPET428", RuleCategory.FEATURE})
    public static boolean naturalIceFormation = true;

    @Rule(categories = {"CARPET428", RuleCategory.FEATURE}, options = {"vanilla", "mobcap", "disable"})
    public static String phantomSpawning = "vanilla";

    @Rule(categories = {"CARPET428", RuleCategory.FEATURE}, options = {"vanilla", "farm_only", "disable"})
    public static String endermanGriefing = "vanilla";

    @Rule(categories = {"CARPET428", RuleCategory.FEATURE})
    public static boolean todoList = true;

    @Rule(categories = {"CARPET428", RuleCategory.COMMAND})
    public static boolean commandPerimeters = true;

    @Rule(categories = {"CARPET428", RuleCategory.COMMAND})
    public static boolean commandFinder = true;

    @Rule(categories = {"CARPET428", RuleCategory.COMMAND})
    public static boolean commandActions = true;

    @Rule(categories = {"CARPET428", RuleCategory.FEATURE})
    public static boolean joinMotd = true;

    @Rule(categories = {"CARPET428", RuleCategory.FEATURE})
    public static boolean quickDock = true;

    @Rule(categories = {"CARPET428", RuleCategory.COMMAND})
    public static boolean commandGuide = true;

    @Rule(categories = {"CARPET428", RuleCategory.COMMAND})
    public static boolean commandProjects = true;

    @Rule(categories = {"CARPET428", RuleCategory.COMMAND})
    public static boolean commandDimension = true;

    @Rule(categories = {"CARPET428", RuleCategory.FEATURE})
    public static boolean editBotInventory = true;

    @Rule(categories = {"CARPET428", RuleCategory.FEATURE}, options = {"off", "on", "restrictive"})
    public static String cameraMode = "on";

    @Rule(categories = {"CARPET428", RuleCategory.COMMAND})
    public static boolean commandHat = true;

    @Rule(categories = {"CARPET428", RuleCategory.FEATURE, RuleCategory.COMMAND})
    public static boolean carefulBreak = true;

    @Rule(categories = {"CARPET428", RuleCategory.FEATURE})
    public static boolean reloadFakePlayers = true;

    @Rule(categories = {"CARPET428", RuleCategory.FEATURE}, options = {"false", "true", "silence"})
    public static String updateSuppressionCrashFix = "false";

    @Rule(categories = {"CARPET428", RuleCategory.COMMAND})
    public static boolean commandViewInventory = true;

    @Rule(categories = {"CARPET428", RuleCategory.COMMAND})
    public static boolean commandStats = true;

    @Rule(categories = {"CARPET428", RuleCategory.FEATURE})
    public static boolean aeStackableShulkersFixes = false;

    @Rule(categories = {"CARPET428", RuleCategory.COMMAND})
    public static boolean commandWaypoints = true;

}
