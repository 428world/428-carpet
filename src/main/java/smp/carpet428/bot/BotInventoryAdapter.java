package smp.carpet428.bot;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/** Live 41-slot Inventory wrapper directly backed by a ServerPlayerEntity's PlayerInventory. */
public final class BotInventoryAdapter implements Container {
    public static final int SLOT_COUNT = 41;
    private final ServerPlayer target;

    public BotInventoryAdapter(ServerPlayer target) {
        this.target = target;
    }

    public ServerPlayer target() {
        return target;
    }

    @Override
    public int getContainerSize() {
        return SLOT_COUNT;
    }

    @Override
    public boolean isEmpty() {
        return target.getInventory().isEmpty();
    }

    @Override
    public ItemStack getItem(int slot) {
        return target.getInventory().getItem(slot);
    }

    @Override
    public ItemStack removeItem(int slot, int amount) {
        return target.getInventory().removeItem(slot, amount);
    }

    @Override
    public ItemStack removeItemNoUpdate(int slot) {
        return target.getInventory().removeItemNoUpdate(slot);
    }

    @Override
    public void setItem(int slot, ItemStack stack) {
        target.getInventory().setItem(slot, stack);
    }

    @Override
    public void setChanged() {
        target.getInventory().setChanged();
    }

    @Override
    public boolean stillValid(Player player) {
        return !target.isRemoved() && target.isAlive();
    }

    @Override
    public void clearContent() {
        target.getInventory().clearContent();
    }
}
