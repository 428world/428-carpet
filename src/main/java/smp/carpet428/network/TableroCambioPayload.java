package smp.carpet428.network;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import smp.carpet428.Carpet428;

/**
 * Un cambio del Tablero que pide el jugador: su JSON ({@link smp.carpet428.tablero.CambioJson}) comprimido.
 * Comprimido cabe siempre: el JSON escapa tildes y saltos y podía pasar del límite aunque el texto no.
 */
public record TableroCambioPayload(int req, byte[] cambio) implements CustomPacketPayload {
    /** Los paquetes al servidor no pasan de 32 KB. */
    public static final int MAX_BYTES = 30_000;
    /** Lo que puede ocupar el JSON ya descomprimido: los textos van limitados muy por debajo. */
    public static final int MAX_JSON = 256 * 1024;
    public static final Type<TableroCambioPayload> ID = new Type<>(Carpet428.id("tablero_cambio"));
    public static final StreamCodec<RegistryFriendlyByteBuf, TableroCambioPayload> CODEC = StreamCodec.ofMember(
        (payload, buffer) -> {
            buffer.writeVarInt(payload.req);
            buffer.writeByteArray(payload.cambio);
        },
        buffer -> new TableroCambioPayload(buffer.readVarInt(), buffer.readByteArray(MAX_BYTES)));

    public static byte[] comprimir(String json) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (GZIPOutputStream gz = new GZIPOutputStream(bytes)) {
            gz.write(json.getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        return bytes.toByteArray();
    }

    /** El JSON del cambio; falla si no es gzip o si descomprimido pasa de {@link #MAX_JSON}. */
    public String json() throws IOException {
        try (InputStream in = new GZIPInputStream(new ByteArrayInputStream(cambio))) {
            byte[] out = in.readNBytes(MAX_JSON + 1);
            if (out.length > MAX_JSON) throw new IOException("cambio demasiado grande");
            return new String(out, StandardCharsets.UTF_8);
        }
    }

    @Override public boolean equals(Object o) {
        return o instanceof TableroCambioPayload p && req == p.req && Arrays.equals(cambio, p.cambio);
    }

    @Override public int hashCode() { return 31 * req + Arrays.hashCode(cambio); }

    @Override public String toString() { return "TableroCambioPayload[req=" + req + ", cambio=" + cambio.length + " bytes]"; }

    @Override public Type<? extends CustomPacketPayload> type() { return ID; }
}
