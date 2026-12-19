package smp.carpet428.exploration;

import net.minecraft.world.level.FoliageColor;
import net.minecraft.world.level.GrassColor;

/**
 * Tablas de color de la hierba y las hojas para el servidor dedicado. Minecraft las llena al cargar las texturas, cosa
 * que solo hace el cliente: en un servidor dedicado valen todo ceros y el mapa pintaba en negro la hierba y las hojas.
 * Se reconstruyen a partir de una muestra cada {@link #STEP} píxeles (se desvían 3 niveles de 255 como mucho).
 */
public final class BiomeColorTables {
    private static final int STEP = 51;

    /** Fila a fila (0, 51, … 255), solo el triángulo x ≤ y: el resto de la tabla no corresponde a ningún clima. */
    private static final int[] GRASS = {
        0x47CD33,
        0x5FC83A, 0x62C64B,
        0x76C441, 0x76C251, 0x75BF62,
        0x8EC048, 0x8ABF57, 0x85BD66, 0x81BB76,
        0xA7BB4E, 0x9EBB5C, 0x95B96B, 0x8DB879, 0x84B687,
        0xBFB755, 0xB2B762, 0xA6B66F, 0x99B67C, 0x8DB58A, 0x80B497
    };
    private static final int[] FOLIAGE = {
        0x1ABF00,
        0x38BA09, 0x3CB61E,
        0x55B512, 0x55B225, 0x54AE3A,
        0x72AE1A, 0x6DAD2C, 0x67AA40, 0x60A853,
        0x91A922, 0x86A933, 0x7BA745, 0x70A557, 0x66A368,
        0xAEA42A, 0x9EA43B, 0x8FA34B, 0x7FA35B, 0x70A26C, 0x60A17B
    };

    private BiomeColorTables() { }

    /** Solo en el servidor dedicado: en el cliente pisaría los colores del paquete de texturas. */
    public static void install() {
        GrassColor.init(table(GRASS));
        FoliageColor.init(table(FOLIAGE));
    }

    private static int[] table(int[] samples) {
        int[] out = new int[256 * 256];
        int last = 255 / STEP - 1;
        for (int y = 0; y < 256; y++) for (int x = 0; x <= y; x++) {
            int cx = Math.min(x / STEP, last), cy = Math.min(y / STEP, last);
            double fx = (x - cx * STEP) / (double) STEP, fy = (y - cy * STEP) / (double) STEP;
            // Cada celda son dos triángulos; en los de la diagonal solo existe el de abajo, que es el que cae en la tabla.
            int near = sample(samples, cx, cy), far = sample(samples, cx + 1, cy + 1);
            int side = fx <= fy ? sample(samples, cx, cy + 1) : sample(samples, cx + 1, cy);
            double lo = Math.min(fx, fy), hi = Math.max(fx, fy);
            int rgb = 0;
            for (int s = 0; s < 24; s += 8) {
                rgb |= (int) Math.round((near >> s & 255) * (1 - hi) + (side >> s & 255) * (hi - lo) + (far >> s & 255) * lo) << s;
            }
            out[y << 8 | x] = 0xFF000000 | rgb;
        }
        return out;
    }

    private static int sample(int[] samples, int x, int y) { return samples[y * (y + 1) / 2 + x]; }
}
