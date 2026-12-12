package smp.carpet428.network;

import java.util.List;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerPlayer;
import smp.carpet428.config.Carpet428Config;
import smp.carpet428.config.AllowedGenerationArea;
import smp.carpet428.exploration.ExplorationMapService;

public final class ExplorationMapNetworking {
    private ExplorationMapNetworking(){}
    public static void registerPayloads(){
        PayloadTypeRegistry.clientboundPlay().register(ExplorationMapOpenPayload.ID,ExplorationMapOpenPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(ExplorationMapTilePayload.ID,ExplorationMapTilePayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(ExplorationMapTileUnchangedPayload.ID,ExplorationMapTileUnchangedPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(ExplorationMapRegionsPayload.ID,ExplorationMapRegionsPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(ExplorationMapRegionsRequestPayload.ID,ExplorationMapRegionsRequestPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(ExplorationMapStatusPayload.ID,ExplorationMapStatusPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(ExplorationMapServerStatsPayload.ID,ExplorationMapServerStatsPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(ExplorationMapTileRequestPayload.ID,ExplorationMapTileRequestPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(ExplorationMapStatusRequestPayload.ID,ExplorationMapStatusRequestPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(ExplorationMapCreateRegionPayload.ID,ExplorationMapCreateRegionPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(ExplorationMapUpdateRegionPayload.ID,ExplorationMapUpdateRegionPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(ExplorationMapClearCachePayload.ID,ExplorationMapClearCachePayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(ExplorationMapMaxRequestsPayload.ID,ExplorationMapMaxRequestsPayload.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(ExplorationMapRegionsRequestPayload.ID,(payload,context)->ExplorationMapService.regions(context.server(),context.player(),payload.dimension()));
        ServerPlayNetworking.registerGlobalReceiver(ExplorationMapTileRequestPayload.ID,(payload,context)->ExplorationMapService.request(context.server(),context.player(),payload.dimension(),payload.level(),payload.x(),payload.z(),payload.knownVersion()));
        ServerPlayNetworking.registerGlobalReceiver(ExplorationMapStatusRequestPayload.ID,(payload,context)->smp.carpet428.exploration.MapStatus.answer(context.server(),context.player(),payload));
        ServerPlayNetworking.registerGlobalReceiver(ExplorationMapCreateRegionPayload.ID,(p,c)->{if(!valid(c.player(),p.name(),p.minChunkX(),p.minChunkZ(),p.maxChunkX(),p.maxChunkZ()))return;boolean added=Carpet428Config.addAllowedGenerationArea(new AllowedGenerationArea(p.name(),p.dimension(),p.minChunkX(),p.minChunkZ(),p.maxChunkX(),p.maxChunkZ()));if(added)open(c.player());});
        ServerPlayNetworking.registerGlobalReceiver(ExplorationMapUpdateRegionPayload.ID,(p,c)->{if(!c.player().permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER)||p.targetName().isBlank())return;boolean changed;if(p.delete())changed=Carpet428Config.removeAllowedGenerationAreaByName(p.targetName())!=null;else if(!valid(c.player(),p.name(),p.minChunkX(),p.minChunkZ(),p.maxChunkX(),p.maxChunkZ()))changed=false;else changed=Carpet428Config.replaceAllowedGenerationArea(p.targetName(),new AllowedGenerationArea(p.name(),p.dimension(),p.minChunkX(),p.minChunkZ(),p.maxChunkX(),p.maxChunkZ()));if(changed)open(c.player());});
        ServerPlayNetworking.registerGlobalReceiver(ExplorationMapClearCachePayload.ID,(p,c)->{if(!c.player().permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER))return;if(p.visibleOnly()){ExplorationMapService.clearRegions(c.server(),p.dimension(),p.tiles());}else{ExplorationMapService.clearCache(c.server(),p.dimension());}open(c.player());});
        ServerPlayNetworking.registerGlobalReceiver(ExplorationMapMaxRequestsPayload.ID,(p,c)->{if(!c.player().permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER))return;ExplorationMapNetworking.setMaxRequests(p.value());open(c.player());});
    }
    private static boolean valid(ServerPlayer player,String name,int minCX,int minCZ,int maxCX,int maxCZ){return player.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER)&&minCX<=maxCX&&minCZ<=maxCZ&&(maxCX-minCX)<=100000&&(maxCZ-minCZ)<=100000&&!name.isBlank();}
    public static void open(ServerPlayer player){String dimension=player.level().dimension().identifier().toString();List<ExplorationMapOpenPayload.Area> areas=Carpet428Config.getAllowedGenerationAreas().stream().map(ExplorationMapNetworking::area).toList();if(ServerPlayNetworking.canSend(player,ExplorationMapOpenPayload.ID))ServerPlayNetworking.send(player,new ExplorationMapOpenPayload(dimension,Math.floorDiv(player.getBlockX(),16),Math.floorDiv(player.getBlockZ(),16),Carpet428Config.getMapMaxRequests(),areas,player.level().getServer()==null?0f:player.level().getServer().getCurrentSmoothedTickTime()));}
    public static void setMaxRequests(int value){Carpet428Config.setMapMaxRequests(value);}
    public static int maxRequests(){return Carpet428Config.getMapMaxRequests();}
    private static ExplorationMapOpenPayload.Area area(AllowedGenerationArea a){return new ExplorationMapOpenPayload.Area(a.name(),a.normalizedDimension(),a.minChunkX(),a.minChunkZ(),a.maxChunkX(),a.maxChunkZ());}
}
