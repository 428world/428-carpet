package smp.carpet428.network;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import smp.carpet428.Carpet428;

/**
 * Respuesta a {@link ExplorationMapStatusRequestPayload}. {@code biomes} son los biomas de superficie del cuadrado de
 * {@link #AREA}×{@link #AREA} bloques que contiene (x, z), uno por cada 4×4 bloques (la resolución real de los biomas),
 * fila a fila: {@link #CELLS}² ids, "" donde no se sabe; o vacía si no hay nada.
 *
 * {@code players} son los demás jugadores de esa dimensión (solo los bots si la regla {@code mapShowAllPlayers} está
 * apagada; los bots van siempre, también en espectador, con {@code bot} a true); solo valen si {@code hasPlayers},
 * porque el servidor los manda como mucho cada 2 s.
 */
public record ExplorationMapStatusPayload(float mspt, int x, int z, List<String> biomes, boolean hasPlayers, List<Player> players) implements CustomPacketPayload {
    public record Player(String name, UUID uuid, double x, double z, float yaw, boolean bot) { }
    private static final int MAX_PLAYERS = 500;
    /** Lado del cuadrado de biomas, en bloques, y celdas de 4 bloques por lado. */
    public static final int AREA = 64, CELLS = AREA / 4;

    public static final Type<ExplorationMapStatusPayload> ID = new Type<>(Carpet428.id("exploration_map_status"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ExplorationMapStatusPayload> CODEC = StreamCodec.ofMember(
        (payload, buffer) -> {
            buffer.writeFloat(payload.mspt); buffer.writeInt(payload.x); buffer.writeInt(payload.z); writeBiomes(buffer, payload.biomes); buffer.writeBoolean(payload.hasPlayers);
            int n = Math.min(payload.players.size(), MAX_PLAYERS); buffer.writeVarInt(n);
            for (int i = 0; i < n; i++) {
                Player p = payload.players.get(i);
                buffer.writeUtf(p.name, 64); buffer.writeUUID(p.uuid); buffer.writeDouble(p.x); buffer.writeDouble(p.z); buffer.writeFloat(p.yaw); buffer.writeBoolean(p.bot);
            }
        },
        buffer -> {
            float mspt = buffer.readFloat(); int x = buffer.readInt(), z = buffer.readInt(); List<String> biome = readBiomes(buffer); boolean hasPlayers = buffer.readBoolean();
            int n = Math.min(buffer.readVarInt(), MAX_PLAYERS); List<Player> players = new ArrayList<>(n);
            for (int i = 0; i < n; i++) players.add(new Player(buffer.readUtf(64), buffer.readUUID(), buffer.readDouble(), buffer.readDouble(), buffer.readFloat(), buffer.readBoolean()));
            return new ExplorationMapStatusPayload(mspt, x, z, biome, hasPlayers, players);
        });
    @Override public Type<? extends CustomPacketPayload> type() { return ID; }

    /** Paleta de ids y un byte por celda (0 = sin datos). */
    private static void writeBiomes(RegistryFriendlyByteBuf buffer, List<String> biomes) {
        if (biomes.size() != CELLS * CELLS) { buffer.writeVarInt(0); return; }
        List<String> names = new ArrayList<>(); byte[] cells = new byte[CELLS * CELLS];
        for (int i = 0; i < cells.length; i++) {
            String id = biomes.get(i); if (id == null || id.isEmpty()) continue;
            int n = names.indexOf(id); if (n < 0) { if (names.size() >= 255) continue; names.add(id); n = names.size() - 1; }
            cells[i] = (byte) (n + 1);
        }
        buffer.writeVarInt(names.size() + 1);
        for (String name : names) buffer.writeUtf(name, 256);
        buffer.writeByteArray(cells);
    }

    private static List<String> readBiomes(RegistryFriendlyByteBuf buffer) {
        int count = buffer.readVarInt(); if (count == 0) return List.of();
        if (count > 256) throw new IllegalArgumentException("Demasiados biomas");
        List<String> names = new ArrayList<>(); for (int i = 1; i < count; i++) names.add(buffer.readUtf(256));
        byte[] cells = buffer.readByteArray(CELLS * CELLS);
        List<String> out = new ArrayList<>(CELLS * CELLS);
        for (int i = 0; i < CELLS * CELLS; i++) { int n = i < cells.length ? cells[i] & 255 : 0; out.add(n == 0 || n > names.size() ? "" : names.get(n - 1)); }
        return out;
    }
}
