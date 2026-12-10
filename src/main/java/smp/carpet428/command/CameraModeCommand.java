package smp.carpet428.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.tree.CommandNode;
import java.lang.reflect.Field;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Relative;
import net.minecraft.world.level.GameType;
import smp.carpet428.Carpet428Settings;
import smp.carpet428.camera.CameraModeStore;

import static net.minecraft.commands.Commands.literal;

public final class CameraModeCommand {
    private CameraModeCommand() {}

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(literal("cs")
            .requires(source -> !"off".equals(Carpet428Settings.cameraMode))
            .executes(CameraModeCommand::toggle));
    }

    /** Ensures /cs root executor and permission work even if another mod (e.g. WorldEdit) also registers /cs. */
    @SuppressWarnings("unchecked")
    public static void attachAfterModRegistration(CommandDispatcher<CommandSourceStack> dispatcher) {
        CommandNode<CommandSourceStack> existing = dispatcher.getRoot().getChild("cs");
        if (existing == null) {
            register(dispatcher);
            return;
        }
        Predicate<CommandSourceStack> existingReq = existing.getRequirement();
        Predicate<CommandSourceStack> combinedReq = source ->
            !"off".equals(Carpet428Settings.cameraMode) || (existingReq != null && existingReq.test(source));
        try {
            Field reqField = CommandNode.class.getDeclaredField("requirement");
            reqField.setAccessible(true);
            reqField.set(existing, combinedReq);
        } catch (ReflectiveOperationException ignored) {
        }
        LiteralArgumentBuilder<CommandSourceStack> patch = literal("cs")
            .requires(combinedReq)
            .executes(CameraModeCommand::toggle);
        dispatcher.register(patch);
    }

    private static int toggle(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        String mode = Carpet428Settings.cameraMode;
        if ("off".equals(mode)) {
            context.getSource().sendFailure(Component.literal("El comando /cs está desactivado."));
            return 0;
        }

        if (player.isSpectator()) {
            CameraModeStore.SavedState prev = CameraModeStore.pop(player.getUUID());
            GameType targetGameMode = GameType.SURVIVAL;
            if (prev != null && prev.dimension != null) {
                Identifier dimId = Identifier.tryParse(prev.dimension);
                ServerLevel world = dimId == null
                    ? null
                    : context.getSource().getServer().getLevel(ResourceKey.create(Registries.DIMENSION, dimId));
                if (world != null) {
                    player.teleportTo(world, prev.x, prev.y, prev.z, Set.<Relative>of(), prev.yaw, prev.pitch, false);
                }
                if (prev.gameMode != null) {
                    GameType parsed = GameType.byName(prev.gameMode, null);
                    if (parsed != null && parsed != GameType.SPECTATOR) {
                        targetGameMode = parsed;
                    }
                }
            }
            player.setGameMode(targetGameMode);
            player.fallDistance = 0f;
            return 1;
        }

        if ("restrictive".equals(mode)) {
            String danger = dangerReason(player);
            if (danger != null) {
                context.getSource().sendFailure(Component.literal("No puedes entrar a /cs ahora: " + danger + "."));
                return 0;
            }
        }

        if (player.isPassenger()) {
            player.stopRiding();
        }
        GameType current = player.gameMode.getGameModeForPlayer();
        CameraModeStore.save(player.getUUID(), new CameraModeStore.SavedState(
            player.level().dimension().identifier().toString(),
            player.getX(),
            player.getY(),
            player.getZ(),
            player.getYRot(),
            player.getXRot(),
            current.getName()
        ));
        player.setGameMode(GameType.SPECTATOR);
        return 1;
    }

    private static String dangerReason(ServerPlayer player) {
        if (player.isInLava()) return "estás en lava";
        if (player.isOnFire()) return "te estás quemando";
        if (player.isInWall()) return "te estás asfixiando";
        if (player.getAirSupply() < player.getMaxAirSupply() / 4) return "te estás quedando sin aire";
        if (!player.onGround() && !player.getAbilities().flying && player.fallDistance > 0.5f) {
            return "estás cayendo";
        }
        if (player.hurtTime > 0 || (player.getLastHurtByMobTimestamp() > 0 && player.tickCount - player.getLastHurtByMobTimestamp() < 100)) {
            return "recibiste daño recientemente";
        }
        return null;
    }
}
