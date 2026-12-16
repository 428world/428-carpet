package smp.carpet428.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import smp.carpet428.Carpet428Settings;

import static net.minecraft.commands.Commands.literal;

/** /here: el jugador brilla 20 segundos para que los demás lo vean. No manda coordenadas. */
public final class HereCommand {
    /** 20 segundos en ticks. */
    static final int GLOW_TICKS = 20 * 20;

    private HereCommand() {}

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(literal("here")
            .requires(carpet.utils.CommandHelper.requireCondition(() -> Carpet428Settings.commandHere))
            .executes(HereCommand::glow));
    }

    private static int glow(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        if (player.isSpectator()) {
            context.getSource().sendFailure(Component.literal("No puedes usar /here en modo espectador."));
            return 0;
        }
        // Sin partículas ni icono: solo el contorno, que es lo que ven los demás.
        player.addEffect(new MobEffectInstance(MobEffects.GLOWING, GLOW_TICKS, 0, false, false, false));
        context.getSource().sendSuccess(() -> Component.literal("Brillas durante 20 segundos.").withStyle(ChatFormatting.GRAY), false);
        return 1;
    }
}
