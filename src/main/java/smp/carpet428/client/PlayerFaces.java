package smp.carpet428.client;

import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.PlayerSkinDrawer;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.client.util.DefaultSkinHelper;
import net.minecraft.client.util.SkinTextures;
import net.minecraft.util.Util;

/**
 * Caras de jugador para las listas. Conectados: skin de la lista de jugadores.
 * Desconectados con cuenta online: se pide el perfil a Mojang una vez y se guarda en memoria.
 * Cuentas offline o sin UUID: skin por defecto según la UUID.
 */
final class PlayerFaces {
    private static final Map<UUID, SkinTextures> CACHE = new ConcurrentHashMap<>();
    private static final Set<UUID> PENDING = ConcurrentHashMap.newKeySet();

    private PlayerFaces() {}

    static void draw(DrawContext c, String name, String uuid, int x, int y, int size) {
        SkinTextures tex = get(name, uuid);
        if (tex != null) PlayerSkinDrawer.draw(c, tex, x, y, size);
    }

    static SkinTextures get(String name, String uuidStr) {
        MinecraftClient mc = MinecraftClient.getInstance();
        ClientPlayNetworkHandler nh = mc.getNetworkHandler();
        if (nh != null && name != null && !name.isEmpty()) {
            PlayerListEntry e = nh.getPlayerListEntry(name);
            if (e != null) return e.getSkinTextures();
        }
        UUID uuid = parse(uuidStr);
        if (uuid == null) return DefaultSkinHelper.getSteve();
        SkinTextures cached = CACHE.get(uuid);
        if (cached != null) return cached;
        if (uuid.version() == 4 && PENDING.add(uuid)) {
            CompletableFuture
                .supplyAsync(() -> mc.getSessionService().fetchProfile(uuid, false), Util.getDownloadWorkerExecutor())
                .thenCompose(res -> res == null
                    ? CompletableFuture.completedFuture(Optional.<SkinTextures>empty())
                    : mc.getSkinProvider().fetchSkinTextures(res.profile()))
                .whenComplete((opt, err) -> CACHE.put(uuid,
                    opt != null && opt.isPresent() ? opt.get() : DefaultSkinHelper.getSkinTextures(uuid)));
        }
        return DefaultSkinHelper.getSkinTextures(uuid);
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
