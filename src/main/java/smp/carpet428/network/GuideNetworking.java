package smp.carpet428.network;

import com.google.gson.Gson;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import smp.carpet428.guides.GuideStore;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class GuideNetworking {
    private static final Gson GSON = new Gson();
    /** Texto largo que llega en varios paquetes "append" antes de la operación que lo usa. */
    private static final Map<UUID, StringBuilder> PENDING = new ConcurrentHashMap<>();

    private GuideNetworking() {}

    public static void registerPayloads() {
        PayloadTypeRegistry.clientboundPlay().register(GuideDataPayload.ID, GuideDataPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(GuideEditPayload.ID, GuideEditPayload.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(GuideEditPayload.ID, (p, c) -> {
            if (!c.player().permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER)) return;
            String lang = p.lang().isBlank() ? GuideStore.defaultLang() : p.lang();
            UUID id = c.player().getUUID();
            if (p.operation().equals("append")) {
                StringBuilder sb = PENDING.computeIfAbsent(id, k -> new StringBuilder());
                if (sb.length() + p.value().length() <= GuideStore.MAX_MARKDOWN) sb.append(p.value());
                else PENDING.remove(id);
                return;
            }
            StringBuilder head = PENDING.remove(id);
            String value = head == null ? p.value() : head.append(p.value()).toString();
            GuideEditPayload full = new GuideEditPayload(p.operation(), p.folder(), p.title(), value, p.lang());
            if (apply(lang, full)) broadcast(c.server(), lang);
        });
    }

    private static boolean apply(String lang, GuideEditPayload p) {
        String f = p.folder(), t = p.title(), v = p.value();
        return switch (p.operation()) {
            case "save" -> GuideStore.save(lang, f, t, v);
            case "create", "import" -> GuideStore.create(lang, f, t, v);
            case "rename" -> GuideStore.rename(lang, f, t, v);
            case "delete" -> GuideStore.delete(lang, f, t);
            case "move_up" -> GuideStore.move(lang, f, t, -1);
            case "move_down" -> GuideStore.move(lang, f, t, 1);
            case "move_to" -> {
                try { yield GuideStore.moveTo(lang, f, t, Integer.parseInt(v)); } catch (NumberFormatException e) { yield false; }
            }
            case "set_folder" -> GuideStore.setFolder(lang, f, t, v);
            case "folder_create" -> GuideStore.createFolder(lang, t);
            case "folder_rename" -> GuideStore.renameFolder(lang, t, v);
            case "folder_delete" -> GuideStore.deleteFolder(lang, t);
            case "folder_up" -> GuideStore.moveFolder(lang, t, -1);
            case "folder_down" -> GuideStore.moveFolder(lang, t, 1);
            case "reload" -> { GuideStore.reload(); yield true; }
            default -> false;
        };
    }

    public static void send(ServerPlayer player, boolean open) { send(player, open, GuideStore.defaultLang()); }

    public static void send(ServerPlayer player, boolean open, String lang) {
        if (ServerPlayNetworking.canSend(player, GuideDataPayload.ID)) {
            ServerPlayNetworking.send(player, new GuideDataPayload(GSON.toJson(GuideStore.library(lang)), open, player.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER), lang));
        }
    }

    public static void broadcast(MinecraftServer server, String lang) {
        for (ServerPlayer p : server.getPlayerList().getPlayers()) send(p, false, lang);
    }
}
