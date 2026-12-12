package smp.carpet428.network;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import smp.carpet428.Carpet428;

/** Estado del mapa en el servidor, ya en texto, para el HUD de depuración del cliente. */
public record ExplorationMapServerStatsPayload(List<String> lines) implements CustomPacketPayload {
    public static final int MAX_LINES = 16, MAX_CHARS = 256;
    public static final Type<ExplorationMapServerStatsPayload> ID = new Type<>(Carpet428.id("exploration_map_server_stats"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ExplorationMapServerStatsPayload> CODEC = StreamCodec.ofMember(
        (payload, buffer) -> {
            int n = Math.min(payload.lines.size(), MAX_LINES); buffer.writeVarInt(n);
            for (int i = 0; i < n; i++) { String s = payload.lines.get(i); buffer.writeUtf(s.length() > MAX_CHARS ? s.substring(0, MAX_CHARS) : s, MAX_CHARS); }
        },
        buffer -> {
            int n = Math.min(buffer.readVarInt(), MAX_LINES); List<String> lines = new ArrayList<>(n);
            for (int i = 0; i < n; i++) lines.add(buffer.readUtf(MAX_CHARS));
            return new ExplorationMapServerStatsPayload(lines);
        });
    @Override public Type<? extends CustomPacketPayload> type() { return ID; }
}
