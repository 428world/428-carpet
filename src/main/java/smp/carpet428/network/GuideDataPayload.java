package smp.carpet428.network;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import smp.carpet428.Carpet428;
public record GuideDataPayload(String json,boolean open,boolean canEdit,String lang) implements CustomPacketPayload{public static final Type<GuideDataPayload>ID=new Type<>(Carpet428.id("guide_data"));public static final StreamCodec<RegistryFriendlyByteBuf,GuideDataPayload>CODEC=StreamCodec.ofMember((p,b)->{b.writeUtf(p.json,1_000_000);b.writeBoolean(p.open);b.writeBoolean(p.canEdit);b.writeUtf(p.lang,8);},b->new GuideDataPayload(b.readUtf(1_000_000),b.readBoolean(),b.readBoolean(),b.readUtf(8)));@Override public Type<? extends CustomPacketPayload>type(){return ID;}}
