package smp.carpet428.bot;

import carpet.patches.EntityPlayerMPFake;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;

/** Player-inventory-style ScreenHandler with side-by-side Ender Chest for bots, online players, and offline .dat files. */
public final class BotInventoryScreenHandler extends AbstractContainerMenu {
    public static final int MODE_SURVIVAL = 0;
    public static final int MODE_CREATIVE = 1;
    public static final int MODE_SPECTATOR = 2;
    public static final int MODE_BUTTON_BASE = 10;
    public static final int KICK_BUTTON_ID = 20;
    public static final int BRING_BUTTON_ID = 21;
    public static final int OP_BUTTON_ID = 22;

    private static final int TARGET_INV_SLOTS = 41;
    private static final int ENDER_SLOTS = 27;
    private static final int TOTAL_TARGET_SLOTS = TARGET_INV_SLOTS + ENDER_SLOTS;
    private static final Identifier[] ARMOR_SPRITES = {
        InventoryMenu.EMPTY_ARMOR_SLOT_HELMET,
        InventoryMenu.EMPTY_ARMOR_SLOT_CHESTPLATE,
        InventoryMenu.EMPTY_ARMOR_SLOT_LEGGINGS,
        InventoryMenu.EMPTY_ARMOR_SLOT_BOOTS
    };

    private final Container targetInventory;
    private final ServerPlayer serverTarget;
    private final OfflinePlayerSession offlineSession;
    private final int targetEntityId;
    private final Level clientWorld;
    private LivingEntity clientTarget;
    private final ContainerData properties;
    private final String statusLabel;

    /** Client constructor invoked via ExtendedScreenHandlerType. */
    public BotInventoryScreenHandler(int syncId, Inventory viewerInventory, BotOpenData data) {
        this(
            syncId,
            viewerInventory,
            new SimpleContainer(TARGET_INV_SLOTS),
            new SimpleContainer(ENDER_SLOTS),
            null,
            null,
            data.entityId(),
            viewerInventory.player != null ? viewerInventory.player.level() : null,
            resolveClientEntity(viewerInventory, data.entityId()),
            new SimpleContainerData(4),
            data.statusLabel()
        );
        this.properties.set(0, Math.max(0, Math.min(8, data.selectedSlot())));
        this.properties.set(1, data.gameModeCode());
        this.properties.set(2, data.canSetCreative() ? 1 : 0);
    }

    /** Server constructor backed by an online player or Carpet fake player. */
    public BotInventoryScreenHandler(int syncId, Inventory viewerInventory, ServerPlayer target, boolean canSetCreative) {
        this(
            syncId,
            viewerInventory,
            new BotInventoryAdapter(target),
            target.getEnderChestInventory(),
            target,
            null,
            target.getId(),
            null,
            target,
            createOnlineProperties(target, canSetCreative),
            target instanceof EntityPlayerMPFake ? "Bot" : "Online"
        );
    }

    /** Server constructor backed by an offline playerdata/<uuid>.dat session. */
    public BotInventoryScreenHandler(int syncId, Inventory viewerInventory, OfflinePlayerSession session, boolean canSetCreative) {
        this(
            syncId,
            viewerInventory,
            session.getInventory(),
            session.getEnderChest(),
            null,
            session,
            -1,
            null,
            null,
            createOfflineProperties(session, canSetCreative),
            "Offline"
        );
    }

    private BotInventoryScreenHandler(
        int syncId,
        Inventory viewerInventory,
        Container targetInventory,
        Container enderInventory,
        ServerPlayer serverTarget,
        OfflinePlayerSession offlineSession,
        int targetEntityId,
        Level clientWorld,
        LivingEntity clientTarget,
        ContainerData properties,
        String statusLabel
    ) {
        super(MenuType.GENERIC_9x6, syncId);
        this.targetInventory = targetInventory;
        this.serverTarget = serverTarget;
        this.offlineSession = offlineSession;
        this.targetEntityId = targetEntityId;
        this.clientWorld = clientWorld;
        this.clientTarget = clientTarget;
        this.properties = properties;
        this.statusLabel = statusLabel != null ? statusLabel : "Bot";
        this.addDataSlots(properties);

        // Armor column (slots 0..3 -> target inventory 39..36)
        for (int i = 0; i < 4; i++) {
            final Identifier sprite = ARMOR_SPRITES[i];
            this.addSlot(new Slot(targetInventory, 39 - i, 67 + i * 18, 49, Slot.Section.EQUIPMENT) {
                @Override
                public Identifier getNoItemIcon() {
                    return sprite;
                }
            });
        }

        // Offhand (slot 4 -> target inventory 40)
        this.addSlot(new Slot(targetInventory, Inventory.SLOT_OFFHAND, 145, 49, Slot.Section.EQUIPMENT) {
            @Override
            public Identifier getNoItemIcon() {
                return InventoryMenu.EMPTY_ARMOR_SLOT_SHIELD;
            }
        });

        // Target main inventory (slots 5..31 -> target inventory 9..35)
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                this.addSlot(new Slot(targetInventory, 9 + row * 9 + col, 9 + col * 18, 121 + row * 18, Slot.Section.INVENTORY));
            }
        }

        // Target hotbar (slots 32..40 -> target inventory 0..8)
        for (int col = 0; col < 9; col++) {
            this.addSlot(new Slot(targetInventory, col, 9 + col * 18, 179, Slot.Section.HOTBAR));
        }

        // Target Ender Chest (slots 41..67 -> ender inventory 0..26, side-by-side on the right)
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                this.addSlot(new Slot(enderInventory, row * 9 + col, 179 + col * 18, 121 + row * 18, Slot.Section.CONTAINER));
            }
        }

        // Viewer main inventory (slots 68..94)
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                this.addSlot(new Slot(viewerInventory, 9 + row * 9 + col, 9 + col * 18, 215 + row * 18, Slot.Section.INVENTORY));
            }
        }

        // Viewer hotbar (slots 95..103)
        for (int col = 0; col < 9; col++) {
            this.addSlot(new Slot(viewerInventory, col, 9 + col * 18, 273, Slot.Section.HOTBAR));
        }
    }

    private static LivingEntity resolveClientEntity(Inventory viewerInventory, int entityId) {
        if (entityId < 0 || viewerInventory.player == null || viewerInventory.player.level() == null) return null;
        Entity entity = viewerInventory.player.level().getEntity(entityId);
        return entity instanceof LivingEntity living ? living : null;
    }

    public static int toModeCode(GameType mode) {
        if (mode == null) return -1;
        return switch (mode) {
            case SURVIVAL -> MODE_SURVIVAL;
            case CREATIVE -> MODE_CREATIVE;
            case SPECTATOR -> MODE_SPECTATOR;
            default -> -1;
        };
    }

    private static GameType fromModeCode(int code) {
        return switch (code) {
            case MODE_SURVIVAL -> GameType.SURVIVAL;
            case MODE_CREATIVE -> GameType.CREATIVE;
            case MODE_SPECTATOR -> GameType.SPECTATOR;
            default -> null;
        };
    }

    private static ContainerData createOnlineProperties(ServerPlayer target, boolean canSetCreative) {
        return new ContainerData() {
            @Override
            public int get(int index) {
                return switch (index) {
                    case 0 -> target.getInventory().getSelectedSlot();
                    case 1 -> toModeCode(target.gameMode.getGameModeForPlayer());
                    case 2 -> canSetCreative ? 1 : 0;
                    case 3 -> target.level().getServer() != null && target.level().getServer().getPlayerList().isOp(target.nameAndId()) ? 1 : 0;
                    default -> 0;
                };
            }

            @Override
            public void set(int index, int value) {
                if (index == 0) {
                    target.getInventory().setSelectedSlot(Math.max(0, Math.min(8, value)));
                } else if (index == 1) {
                    GameType mode = fromModeCode(value);
                    if (mode != null) target.setGameMode(mode);
                }
            }

            @Override
            public int getCount() {
                return 4;
            }
        };
    }

    private static ContainerData createOfflineProperties(OfflinePlayerSession session, boolean canSetCreative) {
        return new ContainerData() {
            @Override
            public int get(int index) {
                return switch (index) {
                    case 0 -> session.selectedSlot;
                    case 1 -> toModeCode(session.gameMode);
                    case 2 -> canSetCreative ? 1 : 0;
                    default -> 0;
                };
            }

            @Override
            public void set(int index, int value) {
                if (index == 0) {
                    session.selectedSlot = Math.max(0, Math.min(8, value));
                } else if (index == 1) {
                    GameType mode = fromModeCode(value);
                    if (mode != null) session.gameMode = mode;
                }
            }

            @Override
            public int getCount() {
                return 4;
            }
        };
    }

    public LivingEntity getClientBot() {
        if (targetEntityId >= 0 && (clientTarget == null || clientTarget.isRemoved()) && clientWorld != null) {
            Entity entity = clientWorld.getEntity(targetEntityId);
            if (entity instanceof LivingEntity living) {
                clientTarget = living;
            }
        }
        return clientTarget;
    }

    public String getStatusLabel() {
        return statusLabel;
    }

    public int getSelectedHotbarSlot() {
        return Math.max(0, Math.min(8, properties.get(0)));
    }

    public int getGameModeCode() {
        return properties.get(1);
    }

    public boolean isTargetOp() {
        return properties.get(3) != 0;
    }

    public boolean canSetCreative() {
        return properties.get(2) != 0;
    }

    @Override
    public boolean clickMenuButton(Player player, int id) {
        if (serverTarget == null && offlineSession == null) return false;
        if (id == KICK_BUTTON_ID) {
            if (serverTarget == null) return false;
            if (serverTarget instanceof EntityPlayerMPFake bot) {
                MinecraftServer server = bot.level().getServer();
                if (server != null) {
                    server.getCommands().performPrefixedCommand(
                        server.createCommandSourceStack().withSuppressedOutput(),
                        "player " + bot.getName().getString() + " kill"
                    );
                }
            } else {
                if (!player.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER)) return false;
                serverTarget.connection.disconnect(Component.literal("Expulsado por un administrador."));
            }
            if (player instanceof ServerPlayer viewer) {
                viewer.closeContainer();
            }
            return true;
        }
        if (id == BRING_BUTTON_ID) {
            // Traer aquí: solo bots, y solo OP.
            if (!(serverTarget instanceof EntityPlayerMPFake bot) || !player.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER)) return false;
            MinecraftServer server = bot.level().getServer();
            if (server == null) return false;
            server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(),
                "tp " + bot.getName().getString() + " " + player.getName().getString());
            FakePlayerReloadManager.markDirty();
            return true;
        }
        if (id == OP_BUTTON_ID) {
            // Dar / quitar OP con los permisos del propio OP que mira (el comando vanilla pide nivel 3).
            if (serverTarget == null || !(player instanceof ServerPlayer viewer) || !viewer.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_ADMIN)) return false;
            MinecraftServer server = serverTarget.level().getServer();
            if (server == null) return false;
            boolean op = server.getPlayerList().isOp(serverTarget.nameAndId());
            server.getCommands().performPrefixedCommand(viewer.createCommandSourceStack(),
                (op ? "deop " : "op ") + serverTarget.getName().getString());
            broadcastChanges();
            return true;
        }
        if (id >= 0 && id < 9) {
            if (serverTarget != null) {
                serverTarget.getInventory().setSelectedSlot(id);
            } else {
                offlineSession.selectedSlot = id;
            }
            properties.set(0, id);
            broadcastChanges();
            return true;
        }
        int modeCode = id - MODE_BUTTON_BASE;
        GameType target = fromModeCode(modeCode);
        if (target != null) {
            if (target == GameType.CREATIVE && !player.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER)) {
                return false;
            }
            if (serverTarget != null) {
                if (serverTarget.gameMode.getGameModeForPlayer() == GameType.SPECTATOR
                    && (target == GameType.SURVIVAL || target == GameType.CREATIVE)) {
                    serverTarget.teleportTo(serverTarget.getX(), serverTarget.getY() + 0.20, serverTarget.getZ());
                }
                serverTarget.setGameMode(target);
                if (serverTarget instanceof EntityPlayerMPFake) {
                    FakePlayerReloadManager.markDirty();
                }
            } else {
                offlineSession.gameMode = target;
            }
            properties.set(1, modeCode);
            broadcastChanges();
            return true;
        }
        return false;
    }

    @Override
    public void removed(Player player) {
        super.removed(player);
        if (offlineSession != null) {
            offlineSession.save();
        }
    }

    @Override
    public boolean stillValid(Player player) {
        if (offlineSession != null) {
            return offlineSession.canUse(player);
        }
        return targetInventory.stillValid(player);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int slotIndex) {
        Slot slot = this.slots.get(slotIndex);
        if (slot == null || !slot.hasItem()) {
            return ItemStack.EMPTY;
        }
        ItemStack original = slot.getItem();
        ItemStack copy = original.copy();
        if (slotIndex < TOTAL_TARGET_SLOTS) {
            if (!this.moveItemStackTo(original, TOTAL_TARGET_SLOTS, this.slots.size(), true)) {
                return ItemStack.EMPTY;
            }
        } else {
            if (!this.moveItemStackTo(original, 5, TARGET_INV_SLOTS, false)) {
                return ItemStack.EMPTY;
            }
        }
        if (original.isEmpty()) {
            slot.setByPlayer(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        return copy;
    }
}
