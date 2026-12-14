package smp.carpet428.client;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLevelEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import com.google.gson.Gson;
import smp.carpet428.network.PerimeterDataPayload;
import smp.carpet428.network.PerimeterHudPayload;
import smp.carpet428.network.PerimeterNetworking.DataSnapshot;
import smp.carpet428.network.CommandPacksDataPayload;
import smp.carpet428.network.GuideDataPayload;
import smp.carpet428.network.ExplorationMapOpenPayload;
import smp.carpet428.network.ExplorationMapStatusPayload;
import smp.carpet428.network.ExplorationMapTilePayload;
import smp.carpet428.network.ExplorationMapTileUnchangedPayload;
import smp.carpet428.network.MaterialsDataPayload;
import smp.carpet428.network.MaterialsOverlayPayload;
import smp.carpet428.network.ProjectDownloadDataPayload;
import smp.carpet428.network.AreaContourPreviewPayload;
import smp.carpet428.network.CarpetRulesDataPayload;
import smp.carpet428.network.PlayerDetailPayload;
import smp.carpet428.network.ScoreboardDetailPayload;
import smp.carpet428.network.StatsDataPayload;
import smp.carpet428.network.DockStatePayload;
import smp.carpet428.network.BotOpenPayload;
import smp.carpet428.network.ClientHelloPayload;
import smp.carpet428.bot.BotOpenData;

public final class Carpet428Client implements ClientModInitializer {
    private static int pendingBotSyncId = -1;
    private static BotOpenData pendingBotData;

    public static synchronized void setPendingBotOpen(int syncId, BotOpenData data) {
        pendingBotSyncId = syncId;
        pendingBotData = data;
    }

    public static synchronized BotOpenData consumePendingBotOpen(int syncId) {
        if (pendingBotSyncId == syncId && pendingBotData != null) {
            BotOpenData data = pendingBotData;
            pendingBotSyncId = -1;
            pendingBotData = null;
            return data;
        }
        return null;
    }

    @Override
    public void onInitializeClient() {
        ClientPlayNetworking.registerGlobalReceiver(BotOpenPayload.ID, (payload, context) ->
            setPendingBotOpen(payload.syncId(), payload.data())
        );
        MaterialsHudOverlay.load();
        PerimeterGuide.register();
        ChestGuide.register();
        GuiScale428.load();
        LogoButton428.register();
        ScreenKeybinds.register();
        // Guides and list selections belong to this connection only, never to the next /server target.
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
            clearClientSession(client, false);
            if (ClientPlayNetworking.canSend(ClientHelloPayload.ID)) {
                ClientPlayNetworking.send(new ClientHelloPayload(ClientHelloPayload.CURRENT_PROTOCOL_VERSION));
            }
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> clearClientSession(client, false));
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientChunkEvents.CHUNK_LOAD.register(LocalMapChunks::onLoad);
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientChunkEvents.CHUNK_UNLOAD.register(LocalMapChunks::onUnload);
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.END_CLIENT_TICK.register(LocalMapChunks::tick);
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.END_CLIENT_TICK.register(MapPrefetcher::tick);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(LocalMapChunks::reset));
        ClientLevelEvents.AFTER_CLIENT_LEVEL_CHANGE.register((client, world) -> clearClientSession(client, true));
        final Gson perimeterGson = new Gson();
        ClientPlayNetworking.registerGlobalReceiver(PerimeterDataPayload.ID, (payload, context) ->
            context.client().execute(() -> {
                DataSnapshot snap = perimeterGson.fromJson(payload.json(), DataSnapshot.class);
                if (snap != null) PerimeterGuide.reconcile(snap.perimeters);
                if (context.client().gui.screen() instanceof PerimetersScreen screen) {
                    screen.replaceData(payload.json(), payload.canDelete());
                } else if (context.client().gui.screen() instanceof BlockPalettePickerScreen picker) {
                    picker.onServerSnapshot(payload.json(), payload.canDelete());
                } else if (payload.openScreen()) {
                    context.client().gui.setScreen(new PerimetersScreen(payload.json(), payload.canDelete()));
                }
            })
        );
        ClientPlayNetworking.registerGlobalReceiver(PerimeterHudPayload.ID, (payload, context) ->
            context.client().execute(() -> PerimeterHudOverlay.update(payload.json()))
        );
        ClientPlayNetworking.registerGlobalReceiver(CommandPacksDataPayload.ID, (payload, context) ->
            context.client().execute(() -> {
                if (context.client().gui.screen() instanceof CommandPacksScreen screen) screen.replaceData(payload.json(), payload.canEdit());
                else if (payload.openScreen()) context.client().gui.setScreen(new CommandPacksScreen(payload.json(), payload.canEdit()));
            })
        );
        ClientPlayNetworking.registerGlobalReceiver(GuideDataPayload.ID, (payload, context) -> context.client().execute(() -> {
            if (context.client().gui.screen() instanceof GuideScreen screen) screen.replaceData(payload.json(), payload.canEdit(), payload.lang());
            else if (payload.open()) context.client().gui.setScreen(new GuideScreen(payload.json(), payload.canEdit(), payload.lang()));
        }));
        ClientPlayNetworking.registerGlobalReceiver(ExplorationMapOpenPayload.ID, (payload, context) -> context.client().execute(() -> {
            if (context.client().gui.screen() instanceof ExplorationMapScreen screen) screen.replaceData(payload);
            else context.client().gui.setScreen(new ExplorationMapScreen(payload));
        }));
        ClientPlayNetworking.registerGlobalReceiver(ExplorationMapTilePayload.ID, (payload, context) -> context.client().execute(() -> { if (context.client().gui.screen() instanceof ExplorationMapScreen screen) screen.accept(payload); else MapPrefetcher.accept(payload); }));
        ClientPlayNetworking.registerGlobalReceiver(smp.carpet428.network.ExplorationMapRegionsPayload.ID, (payload, context) -> context.client().execute(() -> { if (context.client().gui.screen() instanceof ExplorationMapScreen screen) screen.acceptRegions(payload); else MapPrefetcher.acceptRegions(payload); }));
        ClientPlayNetworking.registerGlobalReceiver(ExplorationMapTileUnchangedPayload.ID, (payload, context) -> context.client().execute(() -> { if (context.client().gui.screen() instanceof ExplorationMapScreen screen) screen.acceptUnchanged(payload); else MapPrefetcher.acceptUnchanged(payload); }));
        ClientPlayNetworking.registerGlobalReceiver(ExplorationMapStatusPayload.ID, (payload, context) -> context.client().execute(() -> { if (context.client().gui.screen() instanceof ExplorationMapScreen screen) screen.acceptStatus(ExplorationMapScreen.statusDimension(), payload); }));
        ClientPlayNetworking.registerGlobalReceiver(smp.carpet428.network.MapSelectionResultPayload.ID, (payload, context) -> context.client().execute(() -> {
            if (context.client().gui.screen() instanceof ExplorationMapScreen screen) screen.acceptSelectionResult(payload);
            else if (context.client().player != null) context.client().player.sendSystemMessage(net.minecraft.network.chat.Component.literal(payload.message()));
        }));
        ClientPlayNetworking.registerGlobalReceiver(smp.carpet428.network.MapOverlaysPayload.ID, (payload, context) -> context.client().execute(() ->
            ExplorationMapScreen.setOverlays(payload.overlays())
        ));
        ClientPlayNetworking.registerGlobalReceiver(MaterialsDataPayload.ID, (payload, context) -> context.client().execute(() -> {
            if (context.client().gui.screen() instanceof MaterialsDetailScreen screen) screen.replaceFromJson(payload.json());
            else if (context.client().gui.screen() instanceof MaterialsScreen screen) screen.replaceData(payload.json());
            else if (payload.open()) context.client().gui.setScreen(new MaterialsScreen(payload.json()));
        }));
        ClientPlayNetworking.registerGlobalReceiver(MaterialsOverlayPayload.ID, (payload, context) -> context.client().execute(() ->
            MaterialsHudOverlay.update(context.client().player != null ? context.client().player.getName().getString() : "", payload.json())
        ));
        ClientPlayNetworking.registerGlobalReceiver(CarpetRulesDataPayload.ID, (payload, context) -> context.client().execute(() -> {
            if (context.client().gui.screen() instanceof CarpetRulesScreen screen) screen.replaceData(payload.json(), payload.statusMessage(), payload.statusError());
            else if (payload.openScreen()) context.client().gui.setScreen(new CarpetRulesScreen(payload.json()));
        }));
        ClientPlayNetworking.registerGlobalReceiver(StatsDataPayload.ID, (payload, context) -> context.client().execute(() -> {
            if (context.client().gui.screen() instanceof StatsScreen screen) screen.replaceData(payload.json(), payload.statusMessage(), payload.statusError());
            else if (context.client().gui.screen() instanceof RegistryScreen screen) screen.replaceData(payload.json(), payload.statusMessage(), payload.statusError());
            else if (context.client().gui.screen() instanceof InventoriesScreen screen && !payload.openScreen()) screen.acceptRegistry(payload.json());
            else if (payload.openScreen()) {
                context.client().gui.setScreen(RegistryScreen.consumeOpenNext() ? new RegistryScreen(payload.json()) : new StatsScreen(payload.json()));
            }
        }));
        ClientPlayNetworking.registerGlobalReceiver(ScoreboardDetailPayload.ID, (payload, context) -> context.client().execute(() -> {
            if (context.client().gui.screen() instanceof StatsScreen screen) {
                screen.replaceScoreboardDetail(payload.objectiveName(), payload.json());
            }
        }));
        ClientPlayNetworking.registerGlobalReceiver(AreaContourPreviewPayload.ID, (payload, context) -> context.client().execute(() -> {
            if (context.client().gui.screen() instanceof StatsScreen screen) {
                screen.acceptAreaContourPreview(payload);
            }
        }));
        ClientPlayNetworking.registerGlobalReceiver(PlayerDetailPayload.ID, (payload, context) -> context.client().execute(() -> {
            if (context.client().gui.screen() instanceof RegistryScreen screen) {
                screen.acceptPlayerDetail(payload.uuid(), payload.json());
            } else if (context.client().gui.screen() instanceof StatsScreen screen) {
                screen.acceptPlayerDetail(payload.uuid(), payload.json());
            }
        }));
        ClientPlayNetworking.registerGlobalReceiver(smp.carpet428.network.FinderMarksPayload.ID, (payload, context) -> context.client().execute(() ->
            ChestGuide.mark(payload.positions(), payload.ticks())
        ));
        ClientPlayNetworking.registerGlobalReceiver(smp.carpet428.network.FinderResultPayload.ID, (payload, context) -> context.client().execute(() -> {
            if (context.client().gui.screen() instanceof FinderScreen screen) {
                screen.acceptResult(payload.json());
            }
        }));
        ClientPlayNetworking.registerGlobalReceiver(ProjectDownloadDataPayload.ID, (payload, context) -> context.client().execute(() ->
            LitematicaBridge.handleDownload(payload)
        ));
        ClientPlayNetworking.registerGlobalReceiver(DockStatePayload.ID, (payload, context) -> context.client().execute(() -> {
            DockOverlay428.updateState(payload.json());
            if (context.client().gui.screen() instanceof MotdTasksScreen screen) {
                screen.syncFromServer(DockOverlay428.cachedTasks());
            }
        }));
    }

    private static void clearClientSession(net.minecraft.client.Minecraft client, boolean refreshDock) {
        PerimeterGuide.clear();
        if (!refreshDock) {
            TrelloSession428.clearCache();
            TrelloLogin428.cancel();
        }
        PerimeterHudOverlay.clear();
        MaterialsHudOverlay.clear();
        if (refreshDock) DockOverlay428.onWorldChange(client);
        else DockOverlay428.clearState();
    }
}
