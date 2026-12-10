package smp.carpet428.bot;

import com.mojang.authlib.GameProfile;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.Container;
import net.minecraft.world.ItemStackWithSlot;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.EntityEquipment;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.level.storage.ValueInput;
import smp.carpet428.Carpet428;

/** Loads and saves an offline player's inventory, ender chest, hotbar slot, and gamemode from playerdata/<uuid>.dat. */
public final class OfflinePlayerSession {
    private final MinecraftServer server;
    private final UUID uuid;
    private final Path datPath;
    private final CompoundTag rootNbt;
    public final SimpleContainer inventory = new SimpleContainer(41);
    public final SimpleContainer enderChest = new SimpleContainer(27);
    public int selectedSlot;
    public GameType gameMode;
    private boolean savedOnClose;

    private OfflinePlayerSession(MinecraftServer server, UUID uuid, Path datPath, CompoundTag rootNbt) {
        this.server = server;
        this.uuid = uuid;
        this.datPath = datPath;
        this.rootNbt = rootNbt;
    }

    public static OfflinePlayerSession load(MinecraftServer server, GameProfile profile) {
        Path datPath = server.getWorldPath(LevelResource.PLAYER_DATA_DIR).resolve(profile.id().toString() + ".dat");
        return loadFromPath(server, profile.id(), datPath, profile.name());
    }

    /** Loads an offline player session from an arbitrary playerdata .dat file path. */
    public static OfflinePlayerSession loadFromPath(MinecraftServer server, UUID uuid, Path datPath, String label) {
        if (server == null || uuid == null || datPath == null || !Files.isRegularFile(datPath)) {
            return null;
        }
        try {
            CompoundTag root = NbtIo.readCompressed(datPath, NbtAccounter.unlimitedHeap());
            OfflinePlayerSession session = new OfflinePlayerSession(server, uuid, datPath, root);
            ValueInput view = TagValueInput.create(ProblemReporter.DISCARDING, server.registryAccess(), root);

            view.list("Inventory", ItemStackWithSlot.CODEC).ifPresent(list -> {
                for (ItemStackWithSlot entry : list) {
                    int slot = entry.slot();
                    if (slot >= 0 && slot < 36) {
                        session.inventory.setItem(slot, entry.stack());
                    }
                }
            });

            view.read("equipment", EntityEquipment.CODEC).ifPresent(eq -> {
                session.inventory.setItem(36, eq.get(EquipmentSlot.FEET).copy());
                session.inventory.setItem(37, eq.get(EquipmentSlot.LEGS).copy());
                session.inventory.setItem(38, eq.get(EquipmentSlot.CHEST).copy());
                session.inventory.setItem(39, eq.get(EquipmentSlot.HEAD).copy());
                session.inventory.setItem(40, eq.get(EquipmentSlot.OFFHAND).copy());
            });

            view.list("EnderItems", ItemStackWithSlot.CODEC).ifPresent(list -> {
                for (ItemStackWithSlot entry : list) {
                    int slot = entry.slot();
                    if (slot >= 0 && slot < session.enderChest.getContainerSize()) {
                        session.enderChest.setItem(slot, entry.stack());
                    }
                }
            });

            session.selectedSlot = Math.max(0, Math.min(8, view.getIntOr("SelectedItemSlot", 0)));
            session.gameMode = GameType.byId(view.getIntOr("playerGameType", GameType.SURVIVAL.getId()));
            return session;
        } catch (Exception e) {
            Carpet428.LOGGER.error("Failed to read offline playerdata for {}", label, e);
            return null;
        }
    }

    public boolean canUse(Player viewer) {
        return server.getPlayerList().getPlayer(uuid) == null;
    }

    public void save() {
        if (savedOnClose || server.getPlayerList().getPlayer(uuid) != null) {
            return;
        }
        savedOnClose = true;
        try {
            TagValueOutput writeView = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, server.registryAccess());
            var invList = writeView.list("Inventory", ItemStackWithSlot.CODEC);
            for (int i = 0; i < 36; i++) {
                ItemStack stack = inventory.getItem(i);
                if (!stack.isEmpty()) {
                    invList.add(new ItemStackWithSlot(i, stack));
                }
            }

            EntityEquipment eq = new EntityEquipment();
            eq.set(EquipmentSlot.FEET, inventory.getItem(36));
            eq.set(EquipmentSlot.LEGS, inventory.getItem(37));
            eq.set(EquipmentSlot.CHEST, inventory.getItem(38));
            eq.set(EquipmentSlot.HEAD, inventory.getItem(39));
            eq.set(EquipmentSlot.OFFHAND, inventory.getItem(40));
            writeView.store("equipment", EntityEquipment.CODEC, eq);

            var enderList = writeView.list("EnderItems", ItemStackWithSlot.CODEC);
            for (int i = 0; i < enderChest.getContainerSize(); i++) {
                ItemStack stack = enderChest.getItem(i);
                if (!stack.isEmpty()) {
                    enderList.add(new ItemStackWithSlot(i, stack));
                }
            }

            writeView.putInt("SelectedItemSlot", selectedSlot);
            writeView.putInt("playerGameType", gameMode.getId());

            CompoundTag updated = writeView.buildResult();
            for (String key : List.of("Inventory", "EnderItems", "equipment", "SelectedItemSlot", "playerGameType")) {
                Tag el = updated.get(key);
                if (el != null) {
                    rootNbt.put(key, el);
                } else {
                    rootNbt.remove(key);
                }
            }
            NbtIo.writeCompressed(rootNbt, datPath);
        } catch (IOException e) {
            Carpet428.LOGGER.error("Failed to write offline playerdata to {}", datPath, e);
        }
    }

    public Container getInventory() {
        return inventory;
    }

    public Container getEnderChest() {
        return enderChest;
    }
}
