package smp.carpet428.finder;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import smp.carpet428.Carpet428;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Queue;
import java.util.Set;
import java.util.UUID;

/** Native, incremental container scan. Inventory contents are snapshotted at scan time. */
public final class FinderScanner {
    private static final Queue<Job> JOBS = new ArrayDeque<>();
    private FinderScanner() { }
    public static boolean start(ServerLevel world, FinderPlace place, UUID requester) {
        if (JOBS.stream().anyMatch(j -> j.place.name.equals(place.name))) return false;
        JOBS.add(new Job(world, place, requester)); return true;
    }
    /** Fresh synchronous snapshot used for every /find and /count query. */
    public static void refreshNow(ServerLevel world, FinderPlace place) {
        place.containers.clear();
        for (int cz=Math.floorDiv(place.minZ,16);cz<=Math.floorDiv(place.maxZ,16);cz++)
            for (int cx=Math.floorDiv(place.minX,16);cx<=Math.floorDiv(place.maxX,16);cx++) scanChunk(world, place, cx, cz);
    }
    /** Ephemeral synchronous scan around a player without force-loading chunks. */
    public static FinderPlace scanAround(ServerLevel world, BlockPos center, int radius) {
        FinderPlace place = new FinderPlace("near_me", world.dimension(), center.offset(-radius, -radius, -radius), center.offset(radius, radius, radius));
        double maxDistSq = (double) radius * radius;
        for (int cz = Math.floorDiv(place.minZ, 16); cz <= Math.floorDiv(place.maxZ, 16); cz++) {
            for (int cx = Math.floorDiv(place.minX, 16); cx <= Math.floorDiv(place.maxX, 16); cx++) {
                LevelChunk chunk = world.getChunkSource().getChunk(cx, cz, false);
                if (chunk == null) continue;
                Set<BlockPos> seen = new HashSet<>();
                for (BlockEntity be : chunk.getBlockEntities().values()) {
                    if (!seen.add(be.getBlockPos()) || !(be instanceof Container inventory) || be.getBlockPos().distSqr(center) > maxDistSq) continue;
                    String block = BuiltInRegistries.BLOCK.getKey(be.getBlockState().getBlock()).toString();
                    if (!isStorage(block)) continue;
                    FinderContainer found = new FinderContainer(be.getBlockPos().getX(), be.getBlockPos().getY(), be.getBlockPos().getZ(), block);
                    for (int slot = 0; slot < inventory.getContainerSize(); slot++) snapshotStack(found, inventory.getItem(slot), 1);
                    place.containers.add(found);
                }
            }
        }
        return place;
    }
    private static void scanChunk(ServerLevel world, FinderPlace place, int chunkX, int chunkZ) {
        LevelChunk chunk=world.getChunkSource().getChunk(chunkX,chunkZ,true); Set<BlockPos> seen=new HashSet<>();
        for (BlockEntity be : chunk.getBlockEntities().values()) {
            if (!seen.add(be.getBlockPos()) || !(be instanceof Container inventory) || !place.contains(be.getBlockPos()) || place.excluded.contains(place.key(be.getBlockPos()))) continue;
            String block=BuiltInRegistries.BLOCK.getKey(be.getBlockState().getBlock()).toString(); if (!isStorage(block)) continue;
            FinderContainer found=new FinderContainer(be.getBlockPos().getX(),be.getBlockPos().getY(),be.getBlockPos().getZ(),block);
            for (int slot=0;slot<inventory.getContainerSize();slot++) snapshotStack(found,inventory.getItem(slot),1); place.containers.add(found);
        }
    }
    /** Shulker contents live on the item as a data component, including nested shulkers. */
    private static void snapshotStack(FinderContainer found, ItemStack stack, int copies) {
        if (stack.isEmpty() || copies <= 0) return;
        String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
        found.items.merge(id, Math.multiplyExact(stack.getCount(), copies), Integer::sum);
        found.stacks.merge(id, copies, Integer::sum);
        ItemContainerContents contents = stack.get(DataComponents.CONTAINER);
        if (contents == null) return;
        int nestedCopies = Math.multiplyExact(copies, stack.getCount());
        for (var nestedT : contents.nonEmptyItems()) snapshotStack(found, nestedT.create(), nestedCopies);
    }
    public static void tick(MinecraftServer server) {
        Job job = JOBS.peek(); if (job == null) return;
        try { if (job.tick()) { FinderStore.save(); JOBS.remove(); job.message(server, "Escaneo terminado: " + job.place.containers.size() + " contenedores en " + job.place.name + ".", ChatFormatting.GREEN); } else job.progress(server); }
        catch (RuntimeException e) { JOBS.remove(); Carpet428.LOGGER.error("Finder scan failed: {}", job.place.name, e); job.message(server, "El escaneo de " + job.place.name + " falló; revisa el log.", ChatFormatting.RED); }
    }
    private static final class Job {
        final ServerLevel world; final FinderPlace place; final UUID requester;
        final int minCX, maxCX, minCZ, maxCZ, total;
        int cx, cz, done; long lastProgress;
        Job(ServerLevel world, FinderPlace place, UUID requester) {
            this.world=world; this.place=place; this.requester=requester;
            minCX=Math.floorDiv(place.minX,16); maxCX=Math.floorDiv(place.maxX,16); minCZ=Math.floorDiv(place.minZ,16); maxCZ=Math.floorDiv(place.maxZ,16);
            cx=minCX; cz=minCZ; total=(maxCX-minCX+1)*(maxCZ-minCZ+1); place.containers.clear();
        }
        boolean tick() { // One full chunk per tick: bounded work and no permanent forceload.
            if (cz > maxCZ) return true;
            scanChunk(world,place,cx,cz);
            done++; if (++cx>maxCX) { cx=minCX; cz++; } return false;
        }

        void progress(MinecraftServer server) { if (System.currentTimeMillis()-lastProgress<2000) return; lastProgress=System.currentTimeMillis(); message(server,"Progreso " + done + "/" + total + " chunks (" + (done*100/total) + "%).",ChatFormatting.GRAY); }
        void message(MinecraftServer server,String message,ChatFormatting color) { ServerPlayer p=server.getPlayerList().getPlayer(requester); if(p!=null) p.sendSystemMessage(Component.empty().append(Component.literal("[Finder] ").withStyle(ChatFormatting.DARK_GRAY)).append(Component.literal(message).withStyle(color))); }
    }

    public static boolean isStorage(String id) { return id.equals("minecraft:chest") || id.equals("minecraft:trapped_chest") || id.equals("minecraft:barrel") || id.equals("minecraft:dispenser") || id.equals("minecraft:dropper") || id.endsWith("_shulker_box"); }
}
