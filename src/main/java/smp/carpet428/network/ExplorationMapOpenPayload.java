package smp.carpet428.network;

import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import smp.carpet428.Carpet428;

/** Initial map state; the terrain itself streams in region-sized tiles. */
public record ExplorationMapOpenPayload(String dimension, int centerChunkX, int centerChunkZ, int maxRequests, List<Area> areas, float mspt) implements CustomPacketPayload {
    public static final Type<ExplorationMapOpenPayload> ID = new Type<>(Carpet428.id("exploration_map_open"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ExplorationMapOpenPayload> CODEC = StreamCodec.ofMember(
        (payload, buffer) -> { buffer.writeUtf(payload.dimension, 96); buffer.writeInt(payload.centerChunkX); buffer.writeInt(payload.centerChunkZ); buffer.writeVarInt(payload.maxRequests); buffer.writeFloat(payload.mspt); buffer.writeVarInt(payload.areas.size()); for (Area area : payload.areas) area.write(buffer); },
        buffer -> { String dimension=buffer.readUtf(96); int x=buffer.readInt(),z=buffer.readInt(),maxRequests=Math.clamp(buffer.readVarInt(),1,64); float mspt=buffer.readFloat(); int count=buffer.readVarInt(); java.util.ArrayList<Area> areas=new java.util.ArrayList<>(); for(int i=0;i<count&&i<512;i++) areas.add(Area.read(buffer)); return new ExplorationMapOpenPayload(dimension,x,z,maxRequests,List.copyOf(areas),mspt); });
    @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    public record Area(String name, String dimension, int minChunkX, int minChunkZ, int maxChunkX, int maxChunkZ) {
        void write(RegistryFriendlyByteBuf b){b.writeUtf(name,80);b.writeUtf(dimension,96);b.writeInt(minChunkX);b.writeInt(minChunkZ);b.writeInt(maxChunkX);b.writeInt(maxChunkZ);}
        static Area read(RegistryFriendlyByteBuf b){return new Area(b.readUtf(80),b.readUtf(96),b.readInt(),b.readInt(),b.readInt(),b.readInt());}
    }
}
