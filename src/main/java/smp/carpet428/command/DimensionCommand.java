package smp.carpet428.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.Locale;
import java.util.Set;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Relative;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.dimension.DimensionType;
import smp.carpet428.Carpet428Settings;

import static net.minecraft.commands.Commands.literal;

public final class DimensionCommand {
    private static final double MIN_WORLD_COORD = -29_999_872.0;
    private static final double MAX_WORLD_COORD = 29_999_872.0;

    private DimensionCommand() {}

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(literal("nether")
            .requires(carpet.utils.CommandHelper.requireCondition(() -> Carpet428Settings.commandDimension))
            .executes(ctx -> teleport(ctx, Level.NETHER, "Nether")));
        dispatcher.register(literal("overworld")
            .requires(carpet.utils.CommandHelper.requireCondition(() -> Carpet428Settings.commandDimension))
            .executes(ctx -> teleport(ctx, Level.OVERWORLD, "Overworld")));
        dispatcher.register(literal("end")
            .requires(carpet.utils.CommandHelper.requireCondition(() -> Carpet428Settings.commandDimension))
            .executes(ctx -> teleport(ctx, Level.END, "End")));
    }

    private static int teleport(CommandContext<CommandSourceStack> context, ResourceKey<Level> targetKey, String targetLabel) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        if (!player.isCreative() && !player.isSpectator()) {
            context.getSource().sendFailure(Component.literal("Este comando solo se puede usar en modo Creativo o Espectador."));
            return 0;
        }

        ServerLevel fromWorld = player.level();
        ResourceKey<Level> fromKey = fromWorld.dimension();
        if (fromKey.equals(targetKey)) {
            context.getSource().sendFailure(Component.literal("Ya te encuentras en " + targetLabel + "."));
            return 0;
        }

        ServerLevel destWorld = context.getSource().getServer().getLevel(targetKey);
        if (destWorld == null) {
            context.getSource().sendFailure(Component.literal("La dimensión " + targetLabel + " no está disponible."));
            return 0;
        }

        double destX;
        double destY;
        double destZ;
        float yaw = player.getYRot();
        float pitch = player.getXRot();

        if (targetKey.equals(Level.END)) {
            destX = 100.5;
            destY = 49.0;
            destZ = 0.5;
            yaw = 90.0f;
            pitch = 0.0f;
        } else if (fromKey.equals(Level.END)) {
            if (targetKey.equals(Level.NETHER)) {
                destX = 0.5;
                destY = 128.0;
                destZ = 0.5;
            } else {
                BlockPos spawn = destWorld.getRespawnData().pos();
                destX = spawn.getX() + 0.5;
                destY = spawn.getY();
                destZ = spawn.getZ() + 0.5;
            }
        } else {
            double scale = DimensionType.getTeleportationScale(fromWorld.dimensionType(), destWorld.dimensionType());
            destX = Math.clamp(player.getX() * scale, MIN_WORLD_COORD, MAX_WORLD_COORD);
            destY = Math.clamp(player.getY(), destWorld.getMinY(), destWorld.getMaxY() - 1);
            destZ = Math.clamp(player.getZ() * scale, MIN_WORLD_COORD, MAX_WORLD_COORD);
        }

        player.teleportTo(destWorld, destX, destY, destZ, Set.<Relative>of(), yaw, pitch, false);
        player.fallDistance = 0f;

        String coords = String.format(Locale.ROOT, "(%.1f, %.1f, %.1f)", destX, destY, destZ);
        context.getSource().sendSuccess(
            () -> Component.literal("Teletransportado a " + targetLabel + " en " + coords).withStyle(ChatFormatting.GRAY),
            false
        );
        return 1;
    }
}
