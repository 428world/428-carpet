package smp.carpet428.network;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import smp.carpet428.Carpet428;
public record ExplorationMapCreateRegionPayload(String name,String dimension,int minChunkX,int minChunkZ,int maxChunkX,int maxChunkZ) implements CustomPacketPayload {public static final Type<ExplorationMapCreateRegionPayload>ID=new Type<>(Carpet428.id("exploration_map_create_region"));public static final StreamCodec<RegistryFriendlyByteBuf,ExplorationMapCreateRegionPayload> CODEC=StreamCodec.ofMember((p,b)->{b.writeUtf(p.name,80);b.writeUtf(p.dimension,96);b.writeInt(p.minChunkX);b.writeInt(p.minChunkZ);b.writeInt(p.maxChunkX);b.writeInt(p.maxChunkZ);},b->new ExplorationMapCreateRegionPayload(b.readUtf(80),b.readUtf(96),b.readInt(),b.readInt(),b.readInt(),b.readInt()));@Override public Type<? extends CustomPacketPayload>type(){return ID;}}
