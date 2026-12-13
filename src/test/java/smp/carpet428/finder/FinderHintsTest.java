package smp.carpet428.finder;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;
import smp.carpet428.network.FinderMarksPayload;

class FinderHintsTest {
    @Test
    void mandaLosMasCercanosHastaElMaximo() {
        List<BlockPos> found = new ArrayList<>();
        for (int i = FinderMarksPayload.MAX + 50; i > 0; i--) found.add(new BlockPos(i, 0, 0));
        List<BlockPos> sent = FinderHints.nearest(BlockPos.ZERO, found);
        assertEquals(FinderMarksPayload.MAX, sent.size());
        assertEquals(new BlockPos(1, 0, 0), sent.get(0));
        assertEquals(new BlockPos(FinderMarksPayload.MAX, 0, 0), sent.get(sent.size() - 1));
    }
}
