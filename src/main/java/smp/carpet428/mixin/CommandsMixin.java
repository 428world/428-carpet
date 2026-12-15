package smp.carpet428.mixin;

import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SuggestionBox;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import smp.carpet428.command.CameraModeCommand;

/**
 * Desde 26.4 {@link Commands} copia el árbol del dispatcher a sus cajas de sugerencias y de parseo
 * al construirse, así que el parche de /cs tiene que entrar antes de esa copia (cuando ya están
 * registrados los comandos de todos los mods).
 */
@Mixin(Commands.class)
public class CommandsMixin {
    @ModifyArg(method = "<init>", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/commands/SuggestionBox;fromFullTree(Lcom/mojang/brigadier/CommandDispatcher;)Lnet/minecraft/commands/SuggestionBox;"))
    private CommandDispatcher<CommandSourceStack> carpet428$attachCameraMode(CommandDispatcher<CommandSourceStack> dispatcher) {
        CameraModeCommand.attachAfterModRegistration(dispatcher);
        return dispatcher;
    }
}
