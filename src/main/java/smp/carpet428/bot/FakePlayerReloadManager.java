package smp.carpet428.bot;

import carpet.fakes.ServerPlayerInterface;
import carpet.helpers.EntityPlayerActionPack;
import carpet.helpers.EntityPlayerActionPack.Action;
import carpet.helpers.EntityPlayerActionPack.ActionType;
import carpet.patches.EntityPlayerMPFake;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Type;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import smp.carpet428.Carpet428;
import smp.carpet428.Carpet428Settings;

/** Persists active Carpet fake players and their ActionPack states across server restarts. */
public final class FakePlayerReloadManager {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Type LIST_TYPE = new TypeToken<List<SavedBot>>() {}.getType();
    private static final int RELOAD_DELAY_TICKS = 20;
    private static final int SAVE_DEBOUNCE_TICKS = 10;
    private static final int SAVE_INTERVAL_TICKS = 100;

    private static final Field ACTIONS_FIELD = field(EntityPlayerActionPack.class, "actions");
    private static final Field SNEAKING_FIELD = field(EntityPlayerActionPack.class, "sneaking");
    private static final Field SPRINTING_FIELD = field(EntityPlayerActionPack.class, "sprinting");
    private static final Field FORWARD_FIELD = field(EntityPlayerActionPack.class, "forward");
    private static final Field STRAFING_FIELD = field(EntityPlayerActionPack.class, "strafing");
    private static final Field CONTINUOUS_FIELD = field(Action.class, "isContinuous");

    private static Path file;
    private static List<SavedBot> pendingReload = List.of();
    private static final Map<String, SavedBot> pendingAttach = new LinkedHashMap<>();
    private static int reloadTicksRemaining;
    private static int pendingAttachTimeoutTicks;
    private static int saveDebounceTicks;
    private static int saveLoopTicks;
    private static boolean stopping;
    private static String lastSavedJson = "";

    private FakePlayerReloadManager() {}

    private static Field field(Class<?> owner, String name) {
        try {
            Field f = owner.getDeclaredField(name);
            f.setAccessible(true);
            return f;
        } catch (ReflectiveOperationException e) {
            Carpet428.LOGGER.error("Failed to reflect {}.{}", owner.getSimpleName(), name, e);
            return null;
        }
    }

    public static void load(MinecraftServer server) {
        file = server.getWorldPath(WorldSavePathAccess.root()).resolve("data").resolve("carpet428_fake_players.json");
        pendingReload = List.of();
        pendingAttach.clear();
        reloadTicksRemaining = 0;
        pendingAttachTimeoutTicks = 0;
        saveDebounceTicks = 0;
        saveLoopTicks = 0;
        stopping = false;
        lastSavedJson = "";
        if (Files.isRegularFile(file)) {
            try {
                String raw = Files.readString(file);
                lastSavedJson = raw;
                List<SavedBot> loaded = GSON.fromJson(raw, LIST_TYPE);
                if (loaded != null && !loaded.isEmpty()) {
                    pendingReload = loaded;
                    reloadTicksRemaining = RELOAD_DELAY_TICKS;
                    Carpet428.LOGGER.info("Loaded {} saved fake player(s) for reload in {} ticks", loaded.size(), RELOAD_DELAY_TICKS);
                }
            } catch (Exception e) {
                Carpet428.LOGGER.error("Could not load saved fake players", e);
            }
        }
    }

    public static void markDirty() {
        if (!stopping && Carpet428Settings.reloadFakePlayers && reloadTicksRemaining <= 0) {
            saveDebounceTicks = SAVE_DEBOUNCE_TICKS;
        }
    }

    public static void onFakePlayerJoin(EntityPlayerMPFake bot) {
        SavedBot saved = pendingAttach.remove(bot.getName().getString().toLowerCase(java.util.Locale.ROOT));
        if (saved != null) {
            if (saved.selectedSlot >= 0 && saved.selectedSlot < 9) {
                bot.getInventory().setSelectedSlot(saved.selectedSlot);
            }
            applyActionPack(bot, saved);
            Carpet428.LOGGER.info("Restored fake player {} ({} action(s))", bot.getName().getString(), saved.actions != null ? saved.actions.size() : 0);
            if (pendingAttach.isEmpty()) {
                pendingAttachTimeoutTicks = 0;
            }
        }
        markDirty();
    }

    public static void onFakePlayerDisconnect(MinecraftServer server) {
        if (!stopping && server.isRunning()) {
            markDirty();
        }
    }

    public static void tick(MinecraftServer server) {
        if (reloadTicksRemaining > 0) {
            reloadTicksRemaining--;
            if (reloadTicksRemaining == 0) {
                List<SavedBot> toSpawn = pendingReload;
                pendingReload = List.of();
                if (Carpet428Settings.reloadFakePlayers && !toSpawn.isEmpty()) {
                    respawnBots(server, toSpawn);
                }
            }
            return;
        }

        if (pendingAttachTimeoutTicks > 0 && --pendingAttachTimeoutTicks == 0) {
            if (!pendingAttach.isEmpty()) {
                Carpet428.LOGGER.warn("Timed out waiting for {} fake player(s) to join", pendingAttach.size());
                pendingAttach.clear();
                markDirty();
            }
        }

        if (!stopping && Carpet428Settings.reloadFakePlayers && pendingAttach.isEmpty()) {
            if ((saveDebounceTicks > 0 && --saveDebounceTicks == 0) || ++saveLoopTicks >= SAVE_INTERVAL_TICKS) {
                saveDebounceTicks = 0;
                saveLoopTicks = 0;
                saveCurrentBots(server, false);
            }
        }
    }

    public static void onServerStopping(MinecraftServer server) {
        stopping = true;
        if (Carpet428Settings.reloadFakePlayers && reloadTicksRemaining <= 0 && pendingAttach.isEmpty()) {
            saveCurrentBots(server, true);
        }
    }

    private static void respawnBots(MinecraftServer server, List<SavedBot> bots) {
        for (SavedBot bot : bots) {
            if (bot.name == null || bot.name.isBlank()) continue;
            if (server.getPlayerList().getPlayerByName(bot.name) != null) continue;
            Identifier dimId = bot.dimension == null ? null : Identifier.tryParse(bot.dimension);
            ResourceKey<Level> dimKey = dimId == null ? Level.OVERWORLD : ResourceKey.create(Registries.DIMENSION, dimId);
            if (server.getLevel(dimKey) == null) dimKey = Level.OVERWORLD;
            GameType mode = bot.gameMode == null ? GameType.SURVIVAL : GameType.byName(bot.gameMode, GameType.SURVIVAL);

            String key = bot.name.toLowerCase(java.util.Locale.ROOT);
            pendingAttach.put(key, bot);
            boolean spawned = EntityPlayerMPFake.createFake(
                bot.name, server, new Vec3(bot.x, bot.y, bot.z), bot.yaw, bot.pitch, dimKey, mode, bot.flying
            );
            if (!spawned) {
                pendingAttach.remove(key);
                Carpet428.LOGGER.warn("EntityPlayerMPFake.createFake returned false for {}", bot.name);
                continue;
            }

            ServerPlayer player = server.getPlayerList().getPlayerByName(bot.name);
            if (player != null) {
                pendingAttach.remove(key);
                if (bot.selectedSlot >= 0 && bot.selectedSlot < 9) {
                    player.getInventory().setSelectedSlot(bot.selectedSlot);
                }
                applyActionPack(player, bot);
            }
        }
        if (!pendingAttach.isEmpty()) {
            pendingAttachTimeoutTicks = 200;
        }
    }

    @SuppressWarnings("unchecked")
    private static void saveCurrentBots(MinecraftServer server, boolean ignoreEmpty) {
        if (file == null) return;
        List<SavedBot> snapshot = new ArrayList<>();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (!(p instanceof EntityPlayerMPFake bot)) continue;
            SavedBot entry = new SavedBot();
            entry.name = bot.getName().getString();
            entry.dimension = bot.level().dimension().identifier().toString();
            entry.x = bot.getX();
            entry.y = bot.getY();
            entry.z = bot.getZ();
            entry.yaw = bot.getYRot();
            entry.pitch = bot.getXRot();
            entry.gameMode = bot.gameMode.getGameModeForPlayer().getName();
            entry.flying = bot.getAbilities().flying;
            entry.selectedSlot = bot.getInventory().getSelectedSlot();

            EntityPlayerActionPack pack = ((ServerPlayerInterface) bot).getActionPack();
            entry.sneaking = readBool(SNEAKING_FIELD, pack);
            entry.sprinting = readBool(SPRINTING_FIELD, pack);
            entry.forward = readFloat(FORWARD_FIELD, pack);
            entry.strafing = readFloat(STRAFING_FIELD, pack);

            if (ACTIONS_FIELD != null) {
                try {
                    Map<ActionType, Action> map = (Map<ActionType, Action>) ACTIONS_FIELD.get(pack);
                    if (map != null) {
                        for (var e : map.entrySet()) {
                            Action act = e.getValue();
                            if (act == null || act.done) continue;
                            boolean continuous = readBool(CONTINUOUS_FIELD, act);
                            if (continuous || act.interval > 1) {
                                entry.actions.put(e.getKey().name(), new SavedAction(continuous, act.interval));
                            }
                        }
                    }
                } catch (IllegalAccessException ignored) {
                }
            }
            snapshot.add(entry);
        }

        if (ignoreEmpty && snapshot.isEmpty()) return;

        String json = GSON.toJson(snapshot);
        if (json.equals(lastSavedJson)) return;
        lastSavedJson = json;
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, json);
            Carpet428.LOGGER.info("Saved {} fake player(s) to reload file", snapshot.size());
        } catch (IOException e) {
            Carpet428.LOGGER.error("Could not save fake players", e);
        }
    }

    private static void applyActionPack(ServerPlayer player, SavedBot bot) {
        EntityPlayerActionPack pack = ((ServerPlayerInterface) player).getActionPack();
        if (bot.sneaking) pack.setSneaking(true);
        if (bot.sprinting) pack.setSprinting(true);
        if (bot.forward != 0f) pack.setForward(bot.forward);
        if (bot.strafing != 0f) pack.setStrafing(bot.strafing);
        if (bot.actions != null) {
            for (var e : bot.actions.entrySet()) {
                try {
                    ActionType type = ActionType.valueOf(e.getKey());
                    SavedAction sa = e.getValue();
                    if (sa.continuous) {
                        pack.start(type, Action.continuous());
                    } else if (sa.interval > 0) {
                        pack.start(type, Action.interval(sa.interval));
                    }
                } catch (IllegalArgumentException ignored) {
                }
            }
        }
    }

    private static boolean readBool(Field f, Object target) {
        if (f == null || target == null) return false;
        try { return f.getBoolean(target); } catch (IllegalAccessException e) { return false; }
    }

    private static float readFloat(Field f, Object target) {
        if (f == null || target == null) return 0f;
        try { return f.getFloat(target); } catch (IllegalAccessException e) { return 0f; }
    }

    private static final class WorldSavePathAccess {
        static net.minecraft.world.level.storage.LevelResource root() {
            return net.minecraft.world.level.storage.LevelResource.ROOT;
        }
    }

    public static final class SavedBot {
        public String name;
        public String dimension;
        public double x, y, z;
        public float yaw, pitch;
        public String gameMode;
        public boolean flying;
        public int selectedSlot;
        public boolean sneaking;
        public boolean sprinting;
        public float forward;
        public float strafing;
        public Map<String, SavedAction> actions = new LinkedHashMap<>();
    }

    public static final class SavedAction {
        public boolean continuous;
        public int interval;

        public SavedAction() {}

        public SavedAction(boolean continuous, int interval) {
            this.continuous = continuous;
            this.interval = interval;
        }
    }
}
