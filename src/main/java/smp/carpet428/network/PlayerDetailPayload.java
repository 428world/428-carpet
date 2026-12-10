package smp.carpet428.network;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import smp.carpet428.Carpet428;

public record PlayerDetailPayload(String uuid, String json) implements CustomPacketPayload {
    public static final Type<PlayerDetailPayload> ID =
        new Type<>(Identifier.fromNamespaceAndPath(Carpet428.MOD_ID, "player_detail"));
    private static final int MAX_COMPRESSED_BYTES = 8 * 1024 * 1024;

    public static final StreamCodec<RegistryFriendlyByteBuf, PlayerDetailPayload> CODEC = StreamCodec.ofMember(
        (payload, buf) -> {
            buf.writeUtf(payload.uuid != null ? payload.uuid : "", 128);
            buf.writeByteArray(gzipCompress(payload.json != null ? payload.json : "{}"));
        },
        buf -> {
            String uuid = buf.readUtf(128);
            byte[] compressed = buf.readByteArray(MAX_COMPRESSED_BYTES);
            return new PlayerDetailPayload(uuid, gzipDecompress(compressed));
        }
    );

    private static byte[] gzipCompress(String text) {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (GZIPOutputStream gzip = new GZIPOutputStream(baos)) {
            gzip.write(text.getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new IllegalStateException("Failed to compress PlayerDetailPayload", e);
        }
        return baos.toByteArray();
    }

    private static String gzipDecompress(byte[] bytes) {
        try (GZIPInputStream gzip = new GZIPInputStream(new ByteArrayInputStream(bytes))) {
            return new String(gzip.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("Failed to decompress PlayerDetailPayload", e);
        }
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return ID;
    }
}
