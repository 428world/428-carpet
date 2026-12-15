package smp.carpet428.command;

import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import smp.carpet428.network.CarpetRulesNetworking;

import static net.minecraft.commands.Commands.literal;

public final class RulesCommand {
    private RulesCommand() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(literal("rules")
            .requires(net.minecraft.commands.Commands.hasPermission(net.minecraft.commands.CommandPermissionLevels.LEVEL_GAMEMASTERS))
            .executes(context -> {
                if (context.getSource().getEntity() instanceof ServerPlayer player) {
                    CarpetRulesNetworking.sendSnapshot(player, true);
                } else {
                    context.getSource().sendSuccess(() -> Component.literal("Este comando abre la interfaz solo para jugadores."), false);
                }
                return 1;
            }));
    }
}
