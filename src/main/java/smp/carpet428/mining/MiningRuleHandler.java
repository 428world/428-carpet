package smp.carpet428.mining;

import net.minecraft.resources.ResourceKey;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import smp.carpet428.Carpet428Settings;

public final class MiningRuleHandler {
    private static final float INSTANT_MINE_SPEED = 1024.0F;

    private MiningRuleHandler() {
    }

    public static float getMiningSpeed(Player player, BlockState state, ItemStack stack, float originalSpeed) {
        if (canInstamineDeepslate(player, state, stack)) {
            return Math.max(originalSpeed, INSTANT_MINE_SPEED);
        }
        return originalSpeed;
    }

    public static boolean canInstamineDeepslate(Player player, BlockState state, ItemStack stack) {
        if (!Carpet428Settings.instamineDeepslate) {
            return false;
        }
        if (!state.is(Blocks.DEEPSLATE)) {
            return false;
        }
        if (!stack.is(Items.NETHERITE_PICKAXE)) {
            return false;
        }
        if (getEnchantmentLevel(stack, Enchantments.EFFICIENCY) < 5) {
            return false;
        }

        MobEffectInstance haste = player.getEffect(MobEffects.HASTE);
        return haste != null && haste.getAmplifier() >= 1;
    }

    private static int getEnchantmentLevel(ItemStack stack, ResourceKey<Enchantment> enchantmentKey) {
        for (var entry : stack.getEnchantments().entrySet()) {
            if (entry.getKey().is(enchantmentKey)) {
                return entry.getIntValue();
            }
        }
        return 0;
    }
}
