package smp.carpet428.bot;

import carpet.patches.EntityPlayerMPFake;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import smp.carpet428.Carpet428;
import smp.carpet428.network.BotOpenPayload;
import smp.carpet428.network.DockStatePayload;

public final class BotInventoryOpener {
    private BotInventoryOpener() {}

    public static void open(ServerPlayer viewer, EntityPlayerMPFake bot) {
        openOnline(viewer, bot);
    }

    public static void openOnline(ServerPlayer viewer, ServerPlayer target) {
        if (ServerPlayNetworking.canSend(viewer, DockStatePayload.ID)) {
            openPlayerStyleOnline(viewer, target);
        } else if (target instanceof EntityPlayerMPFake bot) {
            openVanillaFallbackUi(viewer, bot);
        } else {
            viewer.sendSystemMessage(Component.literal("Necesitas el mod cliente 428Carpet para usar /viewinv."));
        }
    }

    public static void openOffline(ServerPlayer viewer, String targetName, OfflinePlayerSession session) {
        if (!ServerPlayNetworking.canSend(viewer, DockStatePayload.ID)) {
            viewer.sendSystemMessage(Component.literal("Necesitas el mod cliente 428Carpet para usar /viewinv."));
            return;
        }
        viewer.openMenu(new MenuProvider() {
            @Override
            public Component getDisplayName() {
                return Component.literal(targetName);
            }

            @Override
            public AbstractContainerMenu createMenu(int syncId, Inventory viewerInventory, Player playerEntity) {
                BotOpenData data = new BotOpenData(
                    -1,
                    session.selectedSlot,
                    BotInventoryScreenHandler.toModeCode(session.gameMode),
                    viewer.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER),
                    "Offline"
                );
                ServerPlayNetworking.send(viewer, new BotOpenPayload(syncId, data));
                return new BotInventoryScreenHandler(syncId, viewerInventory, session, playerEntity.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER));
            }
        });
    }

    private static void openPlayerStyleOnline(ServerPlayer viewer, ServerPlayer target) {
        String statusLabel = target instanceof EntityPlayerMPFake ? "Bot" : "Online";
        viewer.openMenu(new MenuProvider() {
            @Override
            public Component getDisplayName() {
                return Component.literal(target.getName().getString());
            }

            @Override
            public AbstractContainerMenu createMenu(int syncId, Inventory viewerInventory, Player playerEntity) {
                BotOpenData data = new BotOpenData(
                    target.getId(),
                    target.getInventory().getSelectedSlot(),
                    BotInventoryScreenHandler.toModeCode(target.gameMode.getGameModeForPlayer()),
                    viewer.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER),
                    statusLabel
                );
                ServerPlayNetworking.send(viewer, new BotOpenPayload(syncId, data));
                return new BotInventoryScreenHandler(syncId, viewerInventory, target, playerEntity.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER));
            }
        });
    }

    private static void openVanillaFallbackUi(ServerPlayer viewer, EntityPlayerMPFake bot) {
        FallbackInventory adapter = new FallbackInventory(bot);
        viewer.openMenu(new MenuProvider() {
            @Override
            public Component getDisplayName() {
                return Component.literal("Bot: " + bot.getName().getString());
            }

            @Override
            public AbstractContainerMenu createMenu(int syncId, Inventory viewerInventory, Player playerEntity) {
                return new FallbackScreenHandler(syncId, viewerInventory, adapter);
            }
        });
    }

    private static final class FallbackInventory implements Container {
        private static final int SLOT_COUNT = 54;
        private static final int HAND_SELECTOR_SLOT = 7;
        private final EntityPlayerMPFake bot;

        FallbackInventory(EntityPlayerMPFake bot) {
            this.bot = bot;
        }

        static int toPlayerSlot(int chestSlot) {
            if (chestSlot >= 0 && chestSlot <= 3) return 39 - chestSlot;
            if (chestSlot == 5) return Inventory.SLOT_OFFHAND;
            if (chestSlot >= 18 && chestSlot <= 44) return chestSlot - 9;
            if (chestSlot >= 45 && chestSlot <= 53) return chestSlot - 45;
            return -1;
        }

        static boolean isControlSlot(int chestSlot) {
            return toPlayerSlot(chestSlot) == -1;
        }

        @Override public int getContainerSize() { return SLOT_COUNT; }
        @Override public boolean isEmpty() { return bot.getInventory().isEmpty(); }
        @Override public void setChanged() { bot.getInventory().setChanged(); }
        @Override public void clearContent() { bot.getInventory().clearContent(); }
        @Override public boolean stillValid(Player player) { return !bot.isRemoved() && bot.isAlive(); }
        @Override public boolean canPlaceItem(int slot, ItemStack stack) { return toPlayerSlot(slot) >= 0; }

        @Override
        public ItemStack getItem(int slot) {
            int ps = toPlayerSlot(slot);
            if (ps >= 0) return bot.getInventory().getItem(ps);
            if (slot == HAND_SELECTOR_SLOT) {
                ItemStack icon = new ItemStack(Items.BLAZE_ROD);
                icon.set(DataComponents.CUSTOM_NAME,
                    Component.literal("Mano principal: Slot " + (bot.getInventory().getSelectedSlot() + 1) + " (clic)").withColor(Carpet428.BRAND_RGB));
                return icon;
            }
            ItemStack pane = new ItemStack(Items.STAINED_GLASS_PANE.gray());
            String label = switch (slot) {
                case 9, 10, 11, 12 -> "\u2191 Armadura";
                case 14 -> "\u2191 Offhand";
                case 16 -> "\u2191 Mano principal";
                default -> " ";
            };
            pane.set(DataComponents.CUSTOM_NAME, Component.literal(label).withStyle(ChatFormatting.DARK_GRAY));
            return pane;
        }

        @Override
        public ItemStack removeItem(int slot, int amount) {
            int ps = toPlayerSlot(slot);
            return ps < 0 ? ItemStack.EMPTY : bot.getInventory().removeItem(ps, amount);
        }

        @Override
        public ItemStack removeItemNoUpdate(int slot) {
            int ps = toPlayerSlot(slot);
            return ps < 0 ? ItemStack.EMPTY : bot.getInventory().removeItemNoUpdate(ps);
        }

        @Override
        public void setItem(int slot, ItemStack stack) {
            int ps = toPlayerSlot(slot);
            if (ps >= 0) bot.getInventory().setItem(ps, stack);
        }
    }

    private static final class FallbackScreenHandler extends ChestMenu {
        private final FallbackInventory adapter;

        FallbackScreenHandler(int syncId, Inventory viewerInventory, FallbackInventory adapter) {
            super(MenuType.GENERIC_9x6, syncId, viewerInventory, adapter, 6);
            this.adapter = adapter;
        }

        @Override
        public boolean stillValid(Player player) {
            return adapter.stillValid(player);
        }

        @Override
        public boolean canTakeItemForPickAll(ItemStack stack, Slot slot) {
            return !(slot.container == adapter && FallbackInventory.isControlSlot(slot.index)) && super.canTakeItemForPickAll(stack, slot);
        }

        @Override
        public boolean canDragTo(Slot slot) {
            return !(slot.container == adapter && FallbackInventory.isControlSlot(slot.index)) && super.canDragTo(slot);
        }

        @Override
        public void clicked(int slotIndex, int button, ContainerInput actionType, Player player) {
            if (adapter.bot.isRemoved() || !adapter.bot.isAlive()) {
                if (player instanceof ServerPlayer sp) sp.closeContainer();
                return;
            }
            if (slotIndex >= 0 && slotIndex < FallbackInventory.SLOT_COUNT && FallbackInventory.isControlSlot(slotIndex)) {
                if (slotIndex == FallbackInventory.HAND_SELECTOR_SLOT
                    && (actionType == ContainerInput.PICKUP || actionType == ContainerInput.QUICK_MOVE)) {
                    Inventory inv = adapter.bot.getInventory();
                    inv.setSelectedSlot((inv.getSelectedSlot() + (button == 1 ? 8 : 1)) % 9);
                    broadcastChanges();
                }
                return;
            }
            super.clicked(slotIndex, button, actionType, player);
        }

        @Override
        public ItemStack quickMoveStack(Player player, int slotIndex) {
            if (slotIndex >= 0 && slotIndex < FallbackInventory.SLOT_COUNT && FallbackInventory.isControlSlot(slotIndex)) {
                return ItemStack.EMPTY;
            }
            Slot slot = this.slots.get(slotIndex);
            if (slot == null || !slot.hasItem()) return ItemStack.EMPTY;
            ItemStack original = slot.getItem();
            ItemStack copy = original.copy();
            if (slotIndex < FallbackInventory.SLOT_COUNT) {
                if (!this.moveItemStackTo(original, FallbackInventory.SLOT_COUNT, this.slots.size(), true)) return ItemStack.EMPTY;
            } else {
                if (!this.moveItemStackTo(original, 18, FallbackInventory.SLOT_COUNT, false)) return ItemStack.EMPTY;
            }
            if (original.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
            else slot.setChanged();
            return copy;
        }
    }
}
