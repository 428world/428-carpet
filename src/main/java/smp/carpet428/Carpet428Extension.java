package smp.carpet428;

import carpet.CarpetExtension;
import carpet.CarpetServer;

import java.util.Map;

import smp.carpet428.util.RecipeUnlocker;

public class Carpet428Extension implements CarpetExtension {
    @Override
    public void onGameStarted() {
        CarpetServer.settingsManager.parseSettingsClass(Carpet428Settings.class);
        CarpetServer.settingsManager.parseSettingsClass(Settings428.class);
        CarpetServer.settingsManager.registerRuleObserver((source, rule, value) -> {
            if (rule.name().equals("unlockAllRecipes") && Carpet428Settings.unlockAllRecipes) RecipeUnlocker.unlockAll(CarpetServer.minecraft_server);
        });
    }

    @Override
    public Map<String, String> canHasTranslations(String lang) {
        return Map.ofEntries(
            Map.entry("carpet.category.CARPET428", "Aeternum"),
            Map.entry("carpet.category.428", "428"),
            Map.entry("carpet.rule.syncmaticaSync.name", "Syncmatica Sync"),
            Map.entry("carpet.rule.syncmaticaSync.desc", "Two-way sync between Syncmatica placements and /projects: off, op (only operators' shares, moves and removals in Syncmatica reach Projects) or all."),
            Map.entry("carpet.rule.explorationManager.name", "Exploration Manager"),
            Map.entry("carpet.rule.explorationManager.desc", "Shows or hides the /exploration command. While enabled, exploration restrictions are not enforced."),
            Map.entry("carpet.rule.allowPlayerExploration.name", "Allow Player Exploration"),
            Map.entry("carpet.rule.allowPlayerExploration.desc", "When disabled, players are restricted to configured generation areas."),
            Map.entry("carpet.rule.mapShowAllPlayers.name", "Map Show All Players"),
            Map.entry("carpet.rule.mapShowAllPlayers.desc", "The exploration map shows every player in the dimension. When disabled, it only shows the players each client can already see."),
            Map.entry("carpet.rule.mapSource.name", "Map Source"),
            Map.entry("carpet.rule.mapSource.desc", "Where the exploration map gets its terrain: server (the server renders tiles from the saved world and players download them) or client (each player only sees the chunks their own client has loaded, with no map requests to the server)."),
            Map.entry("carpet.rule.instamineDeepslate.name", "Instamine Deepslate"),
            Map.entry("carpet.rule.instamineDeepslate.desc", "Allows instant mining of deepslate with a netherite pickaxe with Efficiency V and Haste II or higher."),
            Map.entry("carpet.rule.allowUnlimitedPlayerSpeed.name", "Allow Unlimited Player Speed"),
            Map.entry("carpet.rule.allowUnlimitedPlayerSpeed.desc", "Disables the vanilla server movement speed check that causes moved too quickly rubberbanding."),
            Map.entry("carpet.rule.naturalIceFormation.name", "Natural Ice Formation"),
            Map.entry("carpet.rule.naturalIceFormation.desc", "Controls whether water freezes into ice naturally."),
            Map.entry("carpet.rule.phantomSpawning.name", "Phantom Spawning"),
            Map.entry("carpet.rule.phantomSpawning.desc", "Controls phantom spawning behavior: vanilla, mobcap, or disable."),
            Map.entry("carpet.rule.endermanGriefing.name", "Enderman Griefing"),
            Map.entry("carpet.rule.endermanGriefing.desc", "Controls enderman block behavior: vanilla, farm_only (no placing; only picks up farm crops), or disable."),
            Map.entry("carpet.rule.todoList.name", "Todo List"),
            Map.entry("carpet.rule.todoList.desc", "Enables personal todo notes in the compact dock overlay widget and HUD pin."),
            Map.entry("carpet.rule.commandPerimeters.name", "Command Perimeters"),
            Map.entry("carpet.rule.commandPerimeters.desc", "Enables /perimeter region management, Axiom-style block palette scanning, 3D cluster guides, and HUD."),
            Map.entry("carpet.rule.commandFinder.name", "Command Finder"),
            Map.entry("carpet.rule.commandFinder.desc", "Enables the persistent /find and /count storage finder commands."),
            Map.entry("carpet.rule.tablero.name", "Tablero"),
            Map.entry("carpet.rule.tablero.desc", "Shows the server's Trello board in the 428 menu. Players read and change it with their own Trello account. Those who have not logged in see it read-only, through the server's account. Set trelloApiKey, trelloToken and tableroBoardId in carpet428.json."),
            Map.entry("carpet.rule.commandActions.name", "Command Actions"),
            Map.entry("carpet.rule.commandActions.desc", "Enables the in-game /actions editor for persistent server command automation."),
            Map.entry("carpet.rule.joinMotd.name", "Join MOTD"),
            Map.entry("carpet.rule.joinMotd.desc", "Shows the 428 MOTD banner on player join (5s) and in the dock overlay."),
            Map.entry("carpet.rule.quickDock.name", "Quick Dock"),
            Map.entry("carpet.rule.quickDock.desc", "Enables the quick access dock bar above the hotbar when holding the dock key (Left Alt by default)."),
            Map.entry("carpet.rule.commandGuide.name", "Command Guide"),
            Map.entry("carpet.rule.commandGuide.desc", "Enables the server-side markdown guide library through /guide."),
            Map.entry("carpet.rule.commandProjects.name", "Command Projects"),
            Map.entry("carpet.rule.commandProjects.desc", "Enables the /projects command for schematics, subregions, and project material collection."),
            Map.entry("carpet.rule.commandDimension.name", "Command Dimension"),
            Map.entry("carpet.rule.commandDimension.desc", "Enables /nether, /overworld, and /end dimension teleports strictly in Creative or Spectator mode."),
            Map.entry("carpet.rule.editBotInventory.name", "Edit Bot Inventory"),
            Map.entry("carpet.rule.editBotInventory.desc", "Allows opening and editing Carpet fake player inventories, armor, and hands by right-clicking them."),
            Map.entry("carpet.rule.cameraMode.name", "Camera Mode"),
            Map.entry("carpet.rule.cameraMode.desc", "Enables /cs survival-friendly spectator mode: off, on, or restrictive (blocks entering in danger)."),
            Map.entry("carpet.rule.commandHat.name", "Command Hat"),
            Map.entry("carpet.rule.commandHat.desc", "Allows equipping the held item onto the head slot using /hat."),
            Map.entry("carpet.rule.commandHere.name", "Command Here"),
            Map.entry("carpet.rule.commandHere.desc", "Enables /here, which makes the player glow for 20 seconds so others can find them. It does not share coordinates."),
            Map.entry("carpet.rule.carefulBreak.name", "Careful Break"),
            Map.entry("carpet.rule.carefulBreak.desc", "Enables /carefulbreak <off|sneak|always> so players can choose to collect mined block drops directly into their inventory."),
            Map.entry("carpet.rule.reloadFakePlayers.name", "Reload Fake Players"),
            Map.entry("carpet.rule.reloadFakePlayers.desc", "Automatically respawns Carpet fake players and resumes their actions 20 ticks after server start."),
            Map.entry("carpet.rule.updateSuppressionCrashFix.name", "Update Suppression Crash Fix"),
            Map.entry("carpet.rule.updateSuppressionCrashFix.desc", "Prevents update suppression crashes from stopping the server (false, true, or silence)."),
            Map.entry("carpet.rule.commandViewInventory.name", "Command View Inventory"),
            Map.entry("carpet.rule.commandViewInventory.desc", "Enables /viewinv <player> for OPs to inspect and edit inventories, ender chests, and gamemodes of online, bot, and offline players."),
            Map.entry("carpet.rule.commandStats.name", "Command Stats"),
            Map.entry("carpet.rule.commandStats.desc", "Enables /stats and the Quick Dock Stats button for OPs to manage the player/bot registry and statistics."),
            Map.entry("carpet.rule.aeStackableShulkersFixes.name", "AE Stackable Shulkers Fixes"),
            Map.entry("carpet.rule.aeStackableShulkersFixes.desc", "Companion fixes for Carpet's stackableShulkerBoxes: keeps hoppers transferring shulkers 1 by 1 and preserves non-stackable comparator signal when no slot has count > 1."),
            Map.entry("carpet.rule.unlockAllRecipes.name", "Unlock All Recipes"),
            Map.entry("carpet.rule.unlockAllRecipes.desc", "Gives every recipe to all players: those online when it is enabled, each player on join, and everyone after /reload. Carpet fake players are excluded. Disabling it does not take recipes away."),
            Map.entry("carpet.rule.commandWaypoints.name", "Command Waypoints"),
            Map.entry("carpet.rule.commandWaypoints.desc", "Enables /waypoints (list, add, del, tp) for global server waypoints. Teleporting (tp) only works in Creative mode.")
        );
    }
}
