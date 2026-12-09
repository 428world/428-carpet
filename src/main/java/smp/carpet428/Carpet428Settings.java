package smp.carpet428;

import carpet.api.settings.Rule;
import carpet.api.settings.RuleCategory;

public class Carpet428Settings {
    @Rule(categories = {"CARPET428", RuleCategory.COMMAND})
    public static boolean explorationManager = false;

    @Rule(categories = {"CARPET428", RuleCategory.FEATURE})
    public static boolean allowPlayerExploration = true;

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
    public static boolean todoList = false;

    @Rule(categories = {"CARPET428", RuleCategory.COMMAND})
    public static boolean commandPerimeters = false;

    @Rule(categories = {"CARPET428", RuleCategory.COMMAND})
    public static boolean commandFinder = false;

    @Rule(categories = {"CARPET428", RuleCategory.COMMAND})
    public static boolean commandActions = false;

    @Rule(categories = {"CARPET428", RuleCategory.FEATURE})
    public static boolean joinMotd = false;

    @Rule(categories = {"CARPET428", RuleCategory.FEATURE})
    public static boolean quickDock = false;

    @Rule(categories = {"CARPET428", RuleCategory.COMMAND})
    public static boolean commandGuide = false;

    @Rule(categories = {"CARPET428", RuleCategory.COMMAND})
    public static boolean commandProjects = false;

    @Rule(categories = {"CARPET428", RuleCategory.COMMAND})
    public static boolean commandDimension = false;

    @Rule(categories = {"CARPET428", RuleCategory.FEATURE})
    public static boolean editBotInventory = false;

    @Rule(categories = {"CARPET428", RuleCategory.FEATURE}, options = {"off", "on", "restrictive"})
    public static String cameraMode = "off";

    @Rule(categories = {"CARPET428", RuleCategory.COMMAND})
    public static boolean commandHat = false;

    @Rule(categories = {"CARPET428", RuleCategory.FEATURE, RuleCategory.COMMAND})
    public static boolean carefulBreak = false;

    @Rule(categories = {"CARPET428", RuleCategory.FEATURE})
    public static boolean reloadFakePlayers = false;

    @Rule(categories = {"CARPET428", RuleCategory.FEATURE}, options = {"false", "true", "silence"})
    public static String updateSuppressionCrashFix = "false";

    @Rule(categories = {"CARPET428", RuleCategory.COMMAND})
    public static boolean commandViewInventory = false;

    @Rule(categories = {"CARPET428", RuleCategory.COMMAND})
    public static boolean commandStats = false;

    @Rule(categories = {"CARPET428", RuleCategory.FEATURE})
    public static boolean aeStackableShulkersFixes = false;

    @Rule(categories = {"CARPET428", RuleCategory.COMMAND})
    public static boolean commandWaypoints = false;

}
