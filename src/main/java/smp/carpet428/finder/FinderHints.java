package smp.carpet428.finder;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Display;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import smp.carpet428.network.FinderMarksPayload;
import net.minecraft.world.phys.Vec3;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;

/** Short-lived server particles replacing Finder's old RCON display entities. */
public final class FinderHints {
    private static final List<Hint> HINTS=new ArrayList<>();
    private FinderHints() { }
    public static void preview(ServerPlayer player,FinderPlace place){HINTS.removeIf(h->h.player.equals(player.getUUID())&&h.kind==Kind.PREVIEW);HINTS.add(new Hint(player.getUUID(),player.level(),edges(place),60,Kind.PREVIEW,ParticleTypes.END_ROD));}
    public static final int MARK_TICKS=200;
    /**
     * Con el mod en el cliente: cajas verdes a través de las paredes y ruta con pathfinding (ChestGuide).
     * Sin él: la ruta recta de partículas de siempre, desde el jugador a los cofres a menos de 128 bloques.
     */
    public static void mark(ServerPlayer player,FinderPlace place,List<BlockPos> found){HINTS.removeIf(h->h.player.equals(player.getUUID())&&h.kind==Kind.FOUND);if(ServerPlayNetworking.canSend(player,FinderMarksPayload.ID)){ServerPlayNetworking.send(player,new FinderMarksPayload(nearest(player.blockPosition(),found),MARK_TICKS));return;}List<Vec3> route=new ArrayList<>();Vec3 origin=player.position().add(0,.8,0);for(BlockPos target:found){if(target.distSqr(player.blockPosition())>128*128)continue;addLine(route,origin,Vec3.atCenterOf(target).add(0,.3,0),1);if(route.size()>2600)break;}if(!route.isEmpty())HINTS.add(new Hint(player.getUUID(),player.level(),route,160,Kind.FOUND,ParticleTypes.END_ROD));}
    /** Los {@link FinderMarksPayload#MAX} más cercanos a {@code at}. */
    static List<BlockPos> nearest(BlockPos at,List<BlockPos> found){List<BlockPos> sorted=new ArrayList<>(found);sorted.sort(java.util.Comparator.comparingDouble(p->p.distSqr(at)));return sorted.size()>FinderMarksPayload.MAX?sorted.subList(0,FinderMarksPayload.MAX):sorted;}
    public static void flash(ServerLevel world,ServerPlayer player,BlockPos pos,boolean good){if(player!=null)HINTS.add(new Hint(player.getUUID(),world,List.of(Vec3.atCenterOf(pos)),40,Kind.FLASH,good?ParticleTypes.HAPPY_VILLAGER:ParticleTypes.ANGRY_VILLAGER));}
    public static int clean(MinecraftServer server){HINTS.removeIf(h->h.kind==Kind.FOUND);int removed=0;for(ServerLevel world:server.getAllLevels()){for(Display.BlockDisplay entity:world.getEntities(net.minecraft.world.entity.EntityTypes.BLOCK_DISPLAY,e->true)){entity.discard();removed++;}}return removed;}
    public static void tick(MinecraftServer server){Iterator<Hint>it=HINTS.iterator();while(it.hasNext()){Hint h=it.next();ServerPlayer p=server.getPlayerList().getPlayer(h.player);if(p==null||p.level()!=h.world||--h.ticks<0){it.remove();continue;}int interval=h.kind==Kind.FOUND?40:5;if(h.ticks%interval!=0)continue;for(Vec3 pos:h.positions)h.world.sendParticles(p,h.particle,true,false,pos.x,pos.y,pos.z,1,h.kind==Kind.PREVIEW?.03:0,h.kind==Kind.PREVIEW?.03:0,h.kind==Kind.PREVIEW?.03:0,0);}}
    private static List<Vec3> edges(FinderPlace p){List<Vec3>out=new ArrayList<>();int step=Math.max(1,Math.max(Math.max(p.maxX-p.minX,p.maxY-p.minY),p.maxZ-p.minZ)/48);for(int x=p.minX;x<=p.maxX;x+=step)for(int y:new int[]{p.minY,p.maxY})for(int z:new int[]{p.minZ,p.maxZ})out.add(new Vec3(x,y,z));for(int y=p.minY;y<=p.maxY;y+=step)for(int x:new int[]{p.minX,p.maxX})for(int z:new int[]{p.minZ,p.maxZ})out.add(new Vec3(x,y,z));for(int z=p.minZ;z<=p.maxZ;z+=step)for(int x:new int[]{p.minX,p.maxX})for(int y:new int[]{p.minY,p.maxY})out.add(new Vec3(x,y,z));return out;}
    private static void addLine(List<Vec3>out,Vec3 from,Vec3 to,int step){double dx=to.x-from.x,dy=to.y-from.y,dz=to.z-from.z;int n=Math.max(1,(int)(Math.sqrt(dx*dx+dy*dy+dz*dz)/step));for(int i=0;i<=n;i++){double t=(double)i/n;out.add(new Vec3(from.x+dx*t,from.y+dy*t,from.z+dz*t));}}
    private enum Kind { PREVIEW, FOUND, FLASH }
    private static final class Hint {final UUID player;final ServerLevel world;final List<Vec3>positions;int ticks;final Kind kind;final net.minecraft.core.particles.ParticleOptions particle;Hint(UUID p,ServerLevel w,List<Vec3>ps,int t,Kind k,net.minecraft.core.particles.ParticleOptions e){player=p;world=w;positions=ps;ticks=t;kind=k;particle=e;}}
}
