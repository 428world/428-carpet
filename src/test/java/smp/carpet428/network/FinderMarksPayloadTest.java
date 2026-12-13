package smp.carpet428.network;

import static org.junit.jupiter.api.Assertions.*;

import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import org.junit.jupiter.api.Test;

class FinderMarksPayloadTest {
    private static FinderMarksPayload roundTrip(FinderMarksPayload p) {
        RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        FinderMarksPayload.CODEC.encode(buf, p);
        FinderMarksPayload back = FinderMarksPayload.CODEC.decode(buf);
        assertEquals(0, buf.readableBytes());
        return back;
    }

    @Test
    void idaYVuelta() {
        FinderMarksPayload p = new FinderMarksPayload(List.of(new BlockPos(1, -64, 3), new BlockPos(-30000, 319, 30000)), 200);
        assertEquals(p, roundTrip(p));
    }

    @Test
    void recortaAlMaximo() {
        List<BlockPos> many = new ArrayList<>();
        for (int i = 0; i < FinderMarksPayload.MAX + 10; i++) many.add(new BlockPos(i, 0, 0));
        assertEquals(FinderMarksPayload.MAX, roundTrip(new FinderMarksPayload(many, 5)).positions().size());
    }
}
