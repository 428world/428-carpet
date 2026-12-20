package smp.carpet428.client;

import static org.junit.jupiter.api.Assertions.*;

import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import smp.carpet428.exploration.MapPainter;

/** Teselas guardadas en disco por el cliente, también las de versiones anteriores del mod. */
class MapTileCacheTest {
    private static final byte[] PIXELES = {1, 2, 3, 4};

    @TempDir Path dir;

    private Path tesela(int cabecera, long version) throws IOException {
        Path f = dir.resolve("0.0.0.bin");
        try (DataOutputStream out = new DataOutputStream(Files.newOutputStream(f))) { out.writeInt(cabecera); out.writeLong(version); out.write(PIXELES); }
        return f;
    }

    @Test
    void laTeselaDeAhoraConservaSuVersion() throws IOException {
        MapTileCache.Entry e = MapTileCache.readFile(tesela(0x428C0000 | MapPainter.FORMAT, 77));
        assertEquals(77, e.version());
        assertArrayEquals(PIXELES, e.data());
    }

    @Test
    void laTeselaDeLaVersionAnteriorSeLeeComoDesactualizada() throws IOException {
        // 1.0.0, 1.1.0 y 1.1.1 guardaban con el formato 8: el servidor la vuelve a mandar al ver la versión 0.
        MapTileCache.Entry e = MapTileCache.readFile(tesela(0x428C0008, 77));
        assertEquals(0, e.version());
        assertArrayEquals(PIXELES, e.data());
    }

    @Test
    void unaTeselaDeFormatoDesconocidoNoSeLee() throws IOException {
        assertNull(MapTileCache.readFile(tesela(0x428C0007, 77)));
    }
}
