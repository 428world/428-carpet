package smp.carpet428.command;

import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.suggestions.SuggestionProviders;

/**
 * En 26.4 Fabric rechaza en {@code .suggests(...)} cualquier proveedor que no sea de vanilla.
 * Envuelve los nuestros como sugerencias de servidor: el cliente se las pide al servidor al escribir.
 */
public final class Sugerencias428 {
    private Sugerencias428() {}

    @SuppressWarnings("unchecked")
    public static SuggestionProvider<CommandSourceStack> servidor(SuggestionProvider<CommandSourceStack> provider) {
        // En el servidor la fuente siempre es un CommandSourceStack.
        return SuggestionProviders.serverOnly((server, context, builder) ->
            provider.getSuggestions((CommandContext<CommandSourceStack>) (CommandContext<?>) context, builder));
    }
}
