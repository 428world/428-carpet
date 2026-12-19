package smp.carpet428.waypoint;

import java.util.function.IntPredicate;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.Heightmap;

/** Altura a la que dejar un waypoint puesto en el mapa, donde solo se elige X y Z. */
public final class WaypointSurface {
    /** Primer bloque por encima del techo de bedrock del Nether. */
    private static final int NETHER_ROOF = 128;

    private WaypointSurface() {
    }

    /** Y del hueco sobre el suelo (sin contar hojas), o null si la columna está vacía o sin generar. */
    public static Integer standY(ChunkAccess chunk, int x, int z, boolean belowNetherRoof) {
        int minY = chunk.getMinY();
        if (!belowNetherRoof) {
            int top = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x & 15, z & 15);
            return top < minY ? null : top + 1;
        }
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        return belowRoof(minY, NETHER_ROOF - 1, y -> chunk.getBlockState(pos.set(x, y, z)).isAir());
    }

    /** Baja desde el techo hasta el primer hueco y, de ahí, hasta el suelo. */
    static Integer belowRoof(int minY, int roofY, IntPredicate air) {
        int y = roofY;
        while (y >= minY && !air.test(y)) y--;
        while (y >= minY && air.test(y)) y--;
        return y < minY ? null : y + 1;
    }
}
