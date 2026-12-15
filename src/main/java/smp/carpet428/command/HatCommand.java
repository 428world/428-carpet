package smp.carpet428.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentEffectComponents;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import smp.carpet428.Carpet428Settings;

import static net.minecraft.commands.Commands.literal;

public final class HatCommand {
    private HatCommand() {}

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(literal("hat")
            .requires(carpet.utils.CommandHelper.requireCondition(() -> Carpet428Settings.commandHat))
            .executes(HatCommand::equipHat));
    }

    private static int equipHat(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        if (player.isSpectator()) {
            context.getSource().sendFailure(Component.literal("No puedes usar /hat en modo espectador."));
            return 0;
        }
        ItemStack handStack = player.getMainHandItem();
        ItemStack headStack = player.getItemBySlot(EquipmentSlot.HEAD);
        if (handStack.isEmpty() && headStack.isEmpty()) {
            context.getSource().sendFailure(Component.literal("No tienes ningún ítem en la mano ni en la cabeza."));
            return 0;
        }
        if (!player.isCreative() && EnchantmentHelper.has(headStack, EnchantmentEffectComponents.PREVENT_ARMOR_CHANGE)) {
            context.getSource().sendFailure(Component.literal("El ítem en tu cabeza tiene Maldición de ligamiento."));
            return 0;
        }

        player.setItemSlot(EquipmentSlot.HEAD, handStack.copy());
        player.setItemInHand(InteractionHand.MAIN_HAND, headStack.copy());
        player.inventoryMenu.broadcastChanges();
        context.getSource().sendSuccess(() -> Component.literal("Ítem equipado en la cabeza.").withStyle(ChatFormatting.GRAY), false);
        return 1;
    }
}
