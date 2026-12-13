package smp.carpet428.client;

import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.util.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.world.entity.player.PlayerSkin;

/**
 * Caras de jugador para las listas. Conectados: skin de la lista de jugadores.
 * Desconectados con cuenta online: se pide el perfil a Mojang una vez y se guarda en memoria.
 * Cuentas offline o sin UUID: skin por defecto según la UUID.
 */
final class PlayerFaces {
    private static final Map<UUID, PlayerSkin> CACHE = new ConcurrentHashMap<>();
    private static final Set<UUID> PENDING = ConcurrentHashMap.newKeySet();

    private PlayerFaces() {}

    static void draw(GuiGraphicsExtractor c, String name, String uuid, int x, int y, int size) {
        PlayerSkin tex = get(name, uuid);
        if (tex != null) PlayerFaceExtractor.extractRenderState(c, tex, x, y, size);
    }

    static PlayerSkin get(String name, String uuidStr) {
        Minecraft mc = Minecraft.getInstance();
        ClientPacketListener nh = mc.getConnection();
        if (nh != null && name != null && !name.isEmpty()) {
            PlayerInfo e = nh.getPlayerInfo(name);
            if (e != null) return e.getSkin();
        }
        UUID uuid = parse(uuidStr);
        if (uuid == null) return DefaultPlayerSkin.getDefaultSkin();
        PlayerSkin cached = CACHE.get(uuid);
        if (cached != null) return cached;
        if (uuid.version() == 4 && PENDING.add(uuid)) {
            CompletableFuture
                .supplyAsync(() -> mc.services().sessionService().fetchProfile(uuid, false), Util.nonCriticalIoPool())
                .thenCompose(res -> res == null
                    ? CompletableFuture.completedFuture(Optional.<PlayerSkin>empty())
                    : mc.getSkinManager().get(res.profile()))
                .whenComplete((opt, err) -> CACHE.put(uuid,
                    opt != null && opt.isPresent() ? opt.get() : DefaultPlayerSkin.get(uuid)));
        }
        return DefaultPlayerSkin.get(uuid);
    }

    private static UUID parse(String s) {
        if (s == null || s.isEmpty()) return null;
        try {
            return UUID.fromString(s);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }
}
