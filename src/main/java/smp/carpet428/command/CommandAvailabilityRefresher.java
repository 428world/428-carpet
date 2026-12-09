package smp.carpet428.command;

import java.util.Objects;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import smp.carpet428.Carpet428Settings;
import smp.carpet428.network.ScreenOpenNetworking;
import smp.carpet428.stats.PlayerRegistryStore;

public final class CommandAvailabilityRefresher {
    private static boolean lastTodoEnabled;
    private static boolean lastExplorationManagerEnabled;
    private static boolean lastExplorationGuardEnabled;
    private static boolean lastPerimetersEnabled;
    private static boolean lastFinderEnabled;
    private static boolean lastActionsEnabled;
    private static boolean lastJoinMotdEnabled;
    private static boolean lastQuickDockEnabled;
    private static boolean lastGuideEnabled;
    private static boolean lastProjectsEnabled;
    private static boolean lastDimensionEnabled;
    private static boolean lastBotInventoryEnabled;
    private static String lastCameraMode;
    private static boolean lastHatEnabled;
    private static boolean lastCarefulBreakEnabled;
    private static boolean lastViewInventoryEnabled;
    private static boolean lastStatsEnabled;
    private static boolean lastWaypointsEnabled;

    private CommandAvailabilityRefresher() {
    }

    public static void initialize() {
        lastTodoEnabled = Carpet428Settings.todoList;
        lastExplorationManagerEnabled = Carpet428Settings.explorationManager;
        lastExplorationGuardEnabled = Carpet428Settings.allowPlayerExploration;
        lastPerimetersEnabled = Carpet428Settings.commandPerimeters;
        lastFinderEnabled = Carpet428Settings.commandFinder;
        lastActionsEnabled = Carpet428Settings.commandActions;
        lastJoinMotdEnabled = Carpet428Settings.joinMotd;
        lastQuickDockEnabled = Carpet428Settings.quickDock;
        lastGuideEnabled = Carpet428Settings.commandGuide;
        lastProjectsEnabled = Carpet428Settings.commandProjects;
        lastDimensionEnabled = Carpet428Settings.commandDimension;
        lastBotInventoryEnabled = Carpet428Settings.editBotInventory;
        lastCameraMode = Carpet428Settings.cameraMode;
        lastHatEnabled = Carpet428Settings.commandHat;
        lastCarefulBreakEnabled = Carpet428Settings.carefulBreak;
        lastViewInventoryEnabled = Carpet428Settings.commandViewInventory;
        lastStatsEnabled = Carpet428Settings.commandStats;
        lastWaypointsEnabled = Carpet428Settings.commandWaypoints;
    }

    public static void tick(MinecraftServer server) {
        boolean todoEnabled = Carpet428Settings.todoList;
        boolean explorationManagerEnabled = Carpet428Settings.explorationManager;
        boolean explorationGuardEnabled = Carpet428Settings.allowPlayerExploration;
        boolean perimetersEnabled = Carpet428Settings.commandPerimeters;
        boolean finderEnabled = Carpet428Settings.commandFinder;
        boolean actionsEnabled = Carpet428Settings.commandActions;
        boolean joinMotdEnabled = Carpet428Settings.joinMotd;
        boolean quickDockEnabled = Carpet428Settings.quickDock;
        boolean guideEnabled = Carpet428Settings.commandGuide;
        boolean projectsEnabled = Carpet428Settings.commandProjects;
        boolean dimensionEnabled = Carpet428Settings.commandDimension;
        boolean botInventoryEnabled = Carpet428Settings.editBotInventory;
        String cameraMode = Carpet428Settings.cameraMode;
        boolean hatEnabled = Carpet428Settings.commandHat;
        boolean carefulBreakEnabled = Carpet428Settings.carefulBreak;
        boolean viewInventoryEnabled = Carpet428Settings.commandViewInventory;
        boolean statsEnabled = Carpet428Settings.commandStats;
        boolean waypointsEnabled = Carpet428Settings.commandWaypoints;
        if (todoEnabled == lastTodoEnabled
            && explorationManagerEnabled == lastExplorationManagerEnabled
            && explorationGuardEnabled == lastExplorationGuardEnabled
            && perimetersEnabled == lastPerimetersEnabled && finderEnabled == lastFinderEnabled && actionsEnabled == lastActionsEnabled && joinMotdEnabled == lastJoinMotdEnabled && quickDockEnabled == lastQuickDockEnabled && guideEnabled == lastGuideEnabled && projectsEnabled == lastProjectsEnabled && dimensionEnabled == lastDimensionEnabled && botInventoryEnabled == lastBotInventoryEnabled && Objects.equals(cameraMode, lastCameraMode) && hatEnabled == lastHatEnabled && carefulBreakEnabled == lastCarefulBreakEnabled && viewInventoryEnabled == lastViewInventoryEnabled && statsEnabled == lastStatsEnabled && waypointsEnabled == lastWaypointsEnabled) {
            return;
        }

        boolean statsTurnedOn = !lastStatsEnabled && statsEnabled;
        lastTodoEnabled = todoEnabled;
        lastExplorationManagerEnabled = explorationManagerEnabled;
        lastExplorationGuardEnabled = explorationGuardEnabled;
        lastPerimetersEnabled = perimetersEnabled;
        lastFinderEnabled = finderEnabled;
        lastActionsEnabled = actionsEnabled;
        lastJoinMotdEnabled = joinMotdEnabled;
        lastQuickDockEnabled = quickDockEnabled;
        lastGuideEnabled = guideEnabled;
        lastProjectsEnabled = projectsEnabled;
        lastDimensionEnabled = dimensionEnabled;
        lastBotInventoryEnabled = botInventoryEnabled;
        lastCameraMode = cameraMode;
        lastHatEnabled = hatEnabled;
        lastCarefulBreakEnabled = carefulBreakEnabled;
        lastViewInventoryEnabled = viewInventoryEnabled;
        lastStatsEnabled = statsEnabled;
        lastWaypointsEnabled = waypointsEnabled;
        if (statsTurnedOn) {
            PlayerRegistryStore.scanFull(server);
        }
        for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
            server.getPlayerManager().sendCommandTree(player);
        }
        ScreenOpenNetworking.broadcastDockState(server);
    }
}
