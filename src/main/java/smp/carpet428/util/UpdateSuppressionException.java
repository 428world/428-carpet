package smp.carpet428.util;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;
import smp.carpet428.Carpet428;
import smp.carpet428.Carpet428Settings;

/** Captures update suppression throwables during neighbor updates so the server does not crash. */
public final class UpdateSuppressionException extends RuntimeException {
    private final String dimension;
    private final BlockPos pos;

    public UpdateSuppressionException(Level world, BlockPos pos, Throwable cause) {
        super(cause);
        this.dimension = world != null ? world.dimension().identifier().toString() : "unknown";
        this.pos = pos != null ? pos.immutable() : BlockPos.ZERO;
    }

    public static boolean isSuppression(Throwable t) {
        return t instanceof UpdateSuppressionException
            || t instanceof StackOverflowError
            || t instanceof OutOfMemoryError
            || t instanceof ClassCastException
            || t instanceof IllegalStateException
            || t instanceof IllegalArgumentException;
    }

    public static void handle(MinecraftServer server, UpdateSuppressionException e) {
        if ("silence".equals(Carpet428Settings.updateSuppressionCrashFix)) {
            return;
        }
        String msg = String.format(
            "Update suppression caught at [%d, %d, %d] in %s (%s)",
            e.pos.getX(), e.pos.getY(), e.pos.getZ(), e.dimension,
            e.getCause() != null ? e.getCause().getClass().getSimpleName() : "Throwable"
        );
        Carpet428.LOGGER.warn(msg);
        if (server != null) {
            server.getPlayerList().broadcastSystemMessage(Component.literal("[428] " + msg).withStyle(ChatFormatting.YELLOW), false);
        }
    }
}
