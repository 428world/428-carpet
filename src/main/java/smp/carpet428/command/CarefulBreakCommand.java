package smp.carpet428.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.suggestions.SuggestionContext;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import smp.carpet428.Carpet428Settings;
import smp.carpet428.carefulbreak.CarefulBreakStore;
import smp.carpet428.network.ScreenOpenNetworking;

import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

public final class CarefulBreakCommand {
    private CarefulBreakCommand() {}

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(literal("carefulbreak")
            .requires(carpet.utils.CommandHelper.requireCondition(() -> Carpet428Settings.carefulBreak))
            .executes(CarefulBreakCommand::show)
            .then(argument("mode", net.minecraft.commands.arguments.StringArgument.word())
                .suggests(Sugerencias428.servidor((ctx, builder) -> SuggestionContext.suggest(new String[]{"off", "sneak", "always"}, builder)))
                .executes(CarefulBreakCommand::set)));
    }

    private static int show(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        String mode = CarefulBreakStore.getMode(player.getUUID());
        context.getSource().sendSuccess(
            () -> Component.literal("CarefulBreak actual: " + mode + " (usa /carefulbreak <off|sneak|always>)").withStyle(ChatFormatting.GRAY),
            false
        );
        return 1;
    }

    private static int set(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        String raw = StringArgumentType.getString(context, "mode");
        String norm = CarefulBreakStore.normalize(raw);
        if (norm == null) {
            context.getSource().sendFailure(Component.literal("Modo inválido '" + raw + "'. Usa: off, sneak o always."));
            return 0;
        }
        CarefulBreakStore.setMode(player.getUUID(), norm);
        ScreenOpenNetworking.sendDockState(player);
        context.getSource().sendSuccess(
            () -> Component.literal("CarefulBreak configurado en: " + norm).withStyle(ChatFormatting.GRAY),
            false
        );
        return 1;
    }
}
