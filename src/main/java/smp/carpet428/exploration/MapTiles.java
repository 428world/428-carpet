package smp.carpet428.exploration;

import java.io.ByteArrayOutputStream;
import java.util.function.LongUnaryOperator;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

/**
 * Teselas del mapa, iguales en cliente y servidor. Siempre son de 128×128 píxeles; en el nivel L un píxel es 2^L bloques,
 * así que una tesela abarca 128·2^L bloques (nivel 2 = una región exacta).
 */
public final class MapTiles {
    public static final int SIZE = 128;
    public static final int MAX_LEVEL = 5;
    /** Bytes por píxel en la red: RGB, banderas y altura. */
    private static final int PIXEL_BYTES = 6;

    private MapTiles() { }

    public static int blocks(int level) { return SIZE << level; }
    public static int minRegion(int level, int tile) { return Math.floorDiv(tile * blocks(level), 512); }
    public static int maxRegion(int level, int tile) { return Math.floorDiv(tile * blocks(level) + blocks(level) - 1, 512); }
    public static long pack(int x, int z) { return (long) x << 32 | (z & 0xFFFFFFFFL); }
    public static int unpackX(long v) { return (int) (v >> 32); }
    public static int unpackZ(long v) { return (int) v; }

    /**
     * Versión de una tesela: mezcla la marca (fecha y tamaño) de cada .mca que cubre. El cliente la calcula con la lista
     * de regiones y solo pide las teselas cuya versión no tiene. 0 si ninguna región existe (tesela vacía).
     */
    public static long version(int level, int tx, int tz, LongUnaryOperator regionStamp) {
        long h = 0xcbf29ce484222325L ^ MapPainter.FORMAT; boolean any = false;
        for (int rz = minRegion(level, tz); rz <= maxRegion(level, tz); rz++) for (int rx = minRegion(level, tx); rx <= maxRegion(level, tx); rx++) {
            long s = regionStamp.applyAsLong(pack(rx, rz)); if (s != 0) any = true;
            h ^= s; h *= 0x100000001b3L; h ^= h >>> 29;
        }
        if (!any) return 0;
        return h == 0 ? 1 : h;
    }

    /** Empaqueta y comprime una tesela para mandarla o guardarla. */
    public static byte[] encode(MapPainter.Columns c) {
        int n = c.size * c.size; byte[] raw = new byte[n * PIXEL_BYTES];
        for (int i = 0, o = 0; i < n; i++, o += PIXEL_BYTES) {
            int rgb = c.colors[i];
            raw[o] = (byte) (rgb >> 16); raw[o + 1] = (byte) (rgb >> 8); raw[o + 2] = (byte) rgb;
            raw[o + 3] = c.flags[i]; raw[o + 4] = (byte) (c.heights[i] >> 8); raw[o + 5] = (byte) c.heights[i];
        }
        Deflater d = new Deflater(Deflater.BEST_SPEED); d.setInput(raw); d.finish();
        ByteArrayOutputStream out = new ByteArrayOutputStream(raw.length / 4); byte[] buf = new byte[16384];
        while (!d.finished()) out.write(buf, 0, d.deflate(buf));
        d.end();
        return out.toByteArray();
    }

    /** Lo contrario de {@link #encode}; null si los datos no son válidos. */
    public static MapPainter.Columns decode(byte[] data) {
        MapPainter.Columns c = new MapPainter.Columns(SIZE); int n = SIZE * SIZE; byte[] raw = new byte[n * PIXEL_BYTES];
        Inflater in = new Inflater();
        try {
            in.setInput(data); int read = 0;
            while (read < raw.length && !in.finished()) { int r = in.inflate(raw, read, raw.length - read); if (r == 0 && (in.needsInput() || in.needsDictionary())) break; read += r; }
            if (read != raw.length) return null;
        } catch (DataFormatException e) {
            return null;
        } finally {
            in.end();
        }
        for (int i = 0, o = 0; i < n; i++, o += PIXEL_BYTES) {
            c.colors[i] = (raw[o] & 255) << 16 | (raw[o + 1] & 255) << 8 | (raw[o + 2] & 255);
            c.flags[i] = raw[o + 3]; c.heights[i] = (short) ((raw[o + 4] & 255) << 8 | (raw[o + 5] & 255));
        }
        return c;
    }

    /** Reduce {@code src} (de lado {@code SIZE}) a la mitad, cuarta parte… copiándolo en {@code dst} en (dx, dz). Toma el píxel central de cada bloque. */
    public static void downsample(MapPainter.Columns src, int factor, MapPainter.Columns dst, int dx, int dz) {
        int w = src.size / factor, off = factor / 2;
        for (int z = 0; z < w; z++) for (int x = 0; x < w; x++) {
            int s = (z * factor + off) * src.size + x * factor + off, d = (dz + z) * dst.size + dx + x;
            dst.colors[d] = src.colors[s]; dst.heights[d] = src.heights[s]; dst.flags[d] = src.flags[s];
        }
    }
}
