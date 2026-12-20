package smp.carpet428.exploration;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.material.MapColor;

/**
 * Pintado del mapa, igual en el servidor (chunks del .mca) y en el cliente (sus chunks cargados).
 * Cada columna se resume en color sin relieve, altura y si es agua; el relieve se aplica al final, en el cliente.
 */
public final class MapPainter {
    /**
     * Sube esto cuando cambie cómo se pinta una columna: invalida los resúmenes guardados en servidor y cliente. El
     * cliente sigue enseñando sus teselas de antes mientras llegan las nuevas (ver {@code OLDEST_FORMAT} en MapTileCache).
     */
    public static final int FORMAT = 9;
    public static final byte PRESENT = 1, WATER = 2;

    private MapPainter() { }

    /**
     * Sufijo de la vista del Nether con su techo de bedrock («minecraft:the_nether#techo»). Sin él, el Nether se pinta
     * por debajo del techo. La vista tiene sus propias teselas; zonas, regiones y jugadores son los de la dimensión.
     */
    public static final String ROOF = "#techo";

    /** Dimensión de una vista del mapa (quita {@link #ROOF}). */
    public static String realDimension(String view) { int i = view.indexOf('#'); return i < 0 ? view : view.substring(0, i); }

    /** Vista válida: una dimensión tal cual, o el Nether con {@link #ROOF}. */
    public static boolean roofView(String view) { return ("minecraft:the_nether" + ROOF).equals(view); }

    /** Columnas de un trozo cuadrado: color RGB sin relieve, altura y banderas ({@link #PRESENT}, {@link #WATER}). */
    public static final class Columns {
        public final int size;
        public final int[] colors;
        public final short[] heights;
        public final byte[] flags;
        public Columns(int size) { this.size = size; colors = new int[size * size]; heights = new short[size * size]; flags = new byte[size * size]; }
        public void clear(int x0, int z0, int w) {
            for (int z = 0; z < w; z++) {
                int row = (z0 + z) * size + x0;
                java.util.Arrays.fill(colors, row, row + w, 0);
                java.util.Arrays.fill(heights, row, row + w, (short) 0);
                java.util.Arrays.fill(flags, row, row + w, (byte) 0);
            }
        }
    }

    /** Lo que necesita el pintado de un chunk, venga del .mca o de memoria. */
    public interface ChunkView {
        int baseX();
        int baseZ();
        /** Y del bloque no aire más alto de la columna. */
        int top(int x, int z);
        String block(int y, int x, int z);
        Biome biome(int x, int y, int z);
        /** Bloque no aire más alto recorriendo las secciones (Nether y End, donde el techo tapa el heightmap). */
        Surface highest(int x, int z);
        /** La sección de 16 bloques que contiene {@code y} es toda aire (para saltarla al bajar). */
        default boolean emptySection(int y) { return false; }
    }

    /** Bloque visible de la columna; {@code tint} es el color del primer cristal de color encima (-1 si no hay). */
    public record Surface(String block, int y, int tint) {
        public Surface(String block, int y) { this(block, y, -1); }
    }

    /** Pinta un chunk en {@code out} a partir de la columna (offsetX, offsetZ). */
    public static void paint(ChunkView chunk, String dimension, Columns out, int offsetX, int offsetZ) {
        try {
            boolean nether = "minecraft:the_nether".equals(dimension), scanSections = nether || roofView(dimension) || "minecraft:the_end".equals(dimension);
            int baseX = chunk.baseX(), baseZ = chunk.baseZ();
            for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
                Surface surface;
                if (scanSections) { Surface high = chunk.highest(x, z); if (air(high.block)) continue; surface = topSurface(chunk, nether ? belowRoof(chunk, high, x, z) : high.y, x, z); }
                else surface = topSurface(chunk, chunk.top(x, z), x, z);
                if (air(surface.block)) continue;
                int index = (offsetZ + z) * out.size + offsetX + x;
                out.heights[index] = (short) Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, surface.y));
                Biome biome = chunk.biome(x, surface.y, z);
                if (isWater(surface.block)) {
                    int depth = 0; String floor = "minecraft:stone"; int floorY = surface.y;
                    for (int y = surface.y - 1; y >= surface.y - 40; y--) { String b = chunk.block(y, x, z); if (isWater(b) || air(b)) { depth++; continue; } floor = b; floorY = y; break; }
                    int floorColor = blockColor(floor, chunk.biome(x, floorY, z), baseX + x, baseZ + z);
                    int waterColor = biome != null ? biome.getWaterColor() : 0x3F76E4;
                    double a = Math.min(0.94, 0.52 + depth * 0.045);
                    out.colors[index] = mix(floorColor, mix(waterColor, 0x10204A, Math.min(0.5, depth / 40.0)), a);
                    out.flags[index] = PRESENT | WATER;
                } else {
                    out.colors[index] = blockColor(surface.block, biome, baseX + x, baseZ + z);
                    out.flags[index] = PRESENT;
                }
                if (surface.tint >= 0) out.colors[index] = mix(out.colors[index], surface.tint, GLASS_ALPHA);
            }
        } catch (Exception ignored) { }
    }

    /**
     * Luz desde el noroeste según la pendiente, más un leve tono por altura. {@code blocksPerPixel} suaviza la pendiente
     * en los niveles alejados, donde un píxel abarca varios bloques. Devuelve ARGB listo para la textura (0 = vacío).
     */
    public static int[] relief(Columns c, int blocksPerPixel) {
        int n = c.size; int[] out = new int[n * n];
        for (int z = 0; z < n; z++) for (int x = 0; x < n; x++) {
            int i = z * n + x; if ((c.flags[i] & PRESENT) == 0) continue;
            int h = c.heights[i];
            double factor = 1 + Math.max(-14, Math.min(14, (h - 64) / 2)) * 0.006;
            if ((c.flags[i] & WATER) == 0) {
                int west = heightOr(c, x - 1, z, x + 1, z, h, true), north = heightOr(c, x, z - 1, x, z + 1, h, true);
                double slope = ((h - west) + (h - north)) / (double) blocksPerPixel;
                factor += Math.max(-6, Math.min(6, slope)) * 0.055;
            } else {
                // Orillas: el agua junto a tierra más alta se oscurece un poco.
                int west = heightOr(c, x - 1, z, x + 1, z, h, false), north = heightOr(c, x, z - 1, x, z + 1, h, false);
                if (west > h || north > h) factor -= 0.08;
            }
            out[i] = 0xFF000000 | scale(c.colors[i] & 0xFFFFFF, factor);
        }
        return out;
    }

    /** Altura del vecino; en el borde del trozo se usa el del otro lado (reflejado) para no dejar costuras. */
    private static int heightOr(Columns c, int x, int z, int mx, int mz, int fallback, boolean mirror) {
        int n = c.size;
        if (x >= 0 && z >= 0 && x < n && z < n) { int i = z * n + x; return (c.flags[i] & PRESENT) == 0 ? fallback : c.heights[i]; }
        if (!mirror || mx < 0 || mz < 0 || mx >= n || mz >= n) return fallback;
        int i = mz * n + mx; return (c.flags[i] & PRESENT) == 0 ? fallback : 2 * fallback - c.heights[i];
    }

    /**
     * En el Nether el bloque más alto es el techo de bedrock: se baja hasta el primer hueco para pintar el suelo de
     * debajo. Si encima del techo hay algo construido, lo más alto ya no es bedrock y se pinta eso.
     */
    static int belowRoof(ChunkView chunk, Surface high, int x, int z) {
        if (!high.block.equals("minecraft:bedrock")) return high.y;
        for (int y = high.y; y > high.y - 64; y--) if (air(chunk.block(y, x, z))) return y;
        return high.y;
    }

    /** Cuánto tiñe un cristal de color lo que hay debajo. */
    static final double GLASS_ALPHA = 0.3;

    /**
     * Primer bloque que se ve desde arriba bajando desde {@code y}: el aire, las barreras y los cristales no tapan.
     * El cristal de color y el tintado no tapan pero tiñen; cuenta el más alto.
     */
    static Surface topSurface(ChunkView chunk, int y, int x, int z) {
        int tint = -1; Surface glass = null;
        for (int current = y; current >= y - 512; current--) {
            String block = chunk.block(current, x, z);
            if (air(block)) { if (chunk.emptySection(current)) current = Math.floorDiv(current, 16) * 16; continue; }
            if (invisible(block)) continue;
            if (isGlass(block)) { if (tint < 0) { tint = glassTint(block); glass = new Surface(block, current); } continue; }
            return new Surface(block, current, tint);
        }
        // Debajo no hay nada (puente sobre el vacío del End): se ve el cristal de color, o nada si era cristal normal.
        return glass != null ? glass : new Surface("minecraft:air", y);
    }

    /** Cristal de color o tintado (bloque o panel). El cristal normal es {@link #invisible}. */
    static boolean isGlass(String b) { return b.endsWith("stained_glass") || b.endsWith("stained_glass_pane") || b.equals("minecraft:tinted_glass"); }

    private static int glassTint(String b) {
        if (b.equals("minecraft:tinted_glass")) return 0x2A2230;
        return BASE.computeIfAbsent(b, k -> {
            try { MapColor mc = BuiltInRegistries.BLOCK.getValue(Identifier.parse(k)).defaultMapColor(); return mc == MapColor.NONE ? 0x7E7E7E : mc.col; } catch (Exception e) { return 0x7E7E7E; }
        });
    }

    static boolean isWater(String b) { return b.equals("minecraft:water") || b.equals("minecraft:bubble_column") || b.equals("minecraft:kelp") || b.equals("minecraft:kelp_plant") || b.equals("minecraft:seagrass") || b.equals("minecraft:tall_seagrass"); }
    private static boolean invisible(String b) { return b.equals("minecraft:barrier") || b.equals("minecraft:light") || b.equals("minecraft:structure_void") || b.equals("minecraft:glass_pane") || b.equals("minecraft:glass"); }
    static boolean air(String block) { return block.endsWith(":air") || block.endsWith(":cave_air") || block.endsWith(":void_air"); }

    /** Color base de cada bloque (MapColor), calculado una vez: buscarlo en el registro por cada columna sale caro. */
    private static final Map<String, Integer> BASE = new ConcurrentHashMap<>();

    private static int blockColor(String block, Biome biome, int wx, int wz) {
        String path = block.substring(block.indexOf(':') + 1);
        if (biome != null) {
            if (path.equals("grass_block") || path.equals("short_grass") || path.equals("tall_grass") || path.equals("fern") || path.equals("large_fern") || path.equals("sugar_cane"))
                return mix(biome.getGrassColor(wx, wz), 0x000000, 0.12);
            if (path.equals("vine") || path.equals("oak_leaves") || path.equals("jungle_leaves") || path.equals("acacia_leaves") || path.equals("dark_oak_leaves") || path.equals("mangrove_leaves"))
                return mix(biome.getFoliageColor(), 0x000000, 0.22);
        }
        if (path.equals("spruce_leaves")) return 0x4F7A4F;
        if (path.equals("birch_leaves")) return 0x6D8F48;
        // El color de mapa del micelio es morado puro; la textura real es gris violáceo.
        int rgb = path.equals("mycelium") ? 0x6F6369 : BASE.computeIfAbsent(block, b -> {
            try { MapColor mc = BuiltInRegistries.BLOCK.getValue(Identifier.parse(b)).defaultMapColor(); return mc == MapColor.NONE ? 0x7E7E7E : mc.col; } catch (Exception e) { return 0x7E7E7E; }
        });
        return scale(rgb, grain(wx, wz));
    }

    /** Variación de brillo casi imperceptible por bloque (±1,4 %) para que las superficies grandes no sean planas. */
    static double grain(int wx, int wz) {
        long h = wx * 0x9E3779B97F4A7C15L ^ wz * 0xC2B2AE3D27D4EB4FL;
        h ^= h >>> 31; h *= 0xBF58476D1CE4E5B9L; h ^= h >>> 29;
        return 1 + ((h >>> 61) - 3.5) * 0.004;
    }

    static int mix(int a, int b, double t) {
        int r = (int) Math.round((a >> 16 & 255) * (1 - t) + (b >> 16 & 255) * t), g = (int) Math.round((a >> 8 & 255) * (1 - t) + (b >> 8 & 255) * t), bl = (int) Math.round((a & 255) * (1 - t) + (b & 255) * t);
        return (r << 16) | (g << 8) | bl;
    }

    static int scale(int rgb, double f) {
        int r = Math.max(0, Math.min(255, (int) Math.round((rgb >> 16 & 255) * f))), g = Math.max(0, Math.min(255, (int) Math.round((rgb >> 8 & 255) * f))), b = Math.max(0, Math.min(255, (int) Math.round((rgb & 255) * f)));
        return (r << 16) | (g << 8) | b;
    }

    // ---------------------------------------------------------------- chunks en memoria (cliente)

    private static final Map<Block, String> NAMES = new ConcurrentHashMap<>();
    private static String name(BlockState state) { return NAMES.computeIfAbsent(state.getBlock(), b -> BuiltInRegistries.BLOCK.getKey(b).toString()); }

    /** Vista directa de un chunk cargado, sin copiarlo. Solo se usa en el hilo que es dueño del chunk (el del cliente). */
    public static ChunkView live(LevelChunk chunk) {
        LevelChunkSection[] sections = chunk.getSections(); int minY = chunk.getMinY();
        int baseX = chunk.getPos().getMinBlockX(), baseZ = chunk.getPos().getMinBlockZ();
        return new ChunkView() {
            public int baseX() { return baseX; }
            public int baseZ() { return baseZ; }
            private LevelChunkSection section(int y) { int i = (y - minY) >> 4; return y < minY || i >= sections.length ? null : sections[i]; }
            public int top(int x, int z) {
                for (int i = sections.length - 1; i >= 0; i--) {
                    LevelChunkSection s = sections[i]; if (s == null || s.hasOnlyAir()) continue;
                    for (int ly = 15; ly >= 0; ly--) if (!s.getBlockState(x, ly, z).isAir()) return minY + i * 16 + ly;
                }
                return minY;
            }
            public String block(int y, int x, int z) { LevelChunkSection s = section(y); return s == null ? "minecraft:air" : name(s.getBlockState(x, y & 15, z)); }
            public boolean emptySection(int y) { LevelChunkSection s = section(y); return s == null || s.hasOnlyAir(); }
            public Biome biome(int x, int y, int z) { LevelChunkSection s = section(y); return s == null ? null : s.getBiome(x & 15, y & 15, z & 15).value(); }
            public Surface highest(int x, int z) {
                for (int i = sections.length - 1; i >= 0; i--) {
                    LevelChunkSection s = sections[i]; if (s == null || s.hasOnlyAir()) continue;
                    for (int ly = 15; ly >= 0; ly--) { BlockState st = s.getBlockState(x, ly, z); if (!st.isAir()) return new Surface(name(st), minY + i * 16 + ly); }
                }
                return new Surface("minecraft:air", 0);
            }
        };
    }

    // ---------------------------------------------------------------- chunks del .mca (servidor)

    /** Vista de un chunk leído del .mca; null si le faltan datos. */
    public static ChunkView nbt(CompoundTag chunk, Registry<Biome> registry) {
        long[] heights = chunk.getCompound("Heightmaps").flatMap(h -> h.getLongArray("WORLD_SURFACE")).orElse(null);
        ListTag sections = chunk.getList("sections").orElse(null);
        if (heights == null || sections == null) return null;
        int baseX = chunk.getInt("xPos").orElse(0) * 16, baseZ = chunk.getInt("zPos").orElse(0) * 16;
        Map<Integer, CompoundTag> byY = sectionsByY(sections);
        List<Section> ordered = new ArrayList<>();
        byY.forEach((sy, data) -> ordered.add(new Section(data, sy)));
        ordered.sort(Comparator.comparingInt(Section::y).reversed());
        return new ChunkView() {
            public int baseX() { return baseX; }
            public int baseZ() { return baseZ; }
            public int top(int x, int z) { return height(heights, x + z * 16) - 64; }
            public String block(int y, int x, int z) { CompoundTag sec = byY.get(Math.floorDiv(y, 16)); return sec == null ? "minecraft:air" : blockAt(sec, Math.floorMod(y, 16), x, z); }
            public boolean emptySection(int y) { CompoundTag sec = byY.get(Math.floorDiv(y, 16)); return sec == null || emptyNbtSection(sec); }
            public Biome biome(int x, int y, int z) { if (registry == null) return null; String name = biomeName(byY, x, y, z); return name == null ? null : registry.getValue(Identifier.parse(name)); }
            public Surface highest(int x, int z) { return highestSurface(ordered, x, z); }
        };
    }

    /** Secciones del chunk por su Y (en secciones de 16). */
    private static Map<Integer, CompoundTag> sectionsByY(ListTag sections) {
        Map<Integer, CompoundTag> byY = new java.util.HashMap<>();
        for (int i = 0; i < sections.size(); i++) { CompoundTag section = sections.getCompound(i).orElse(null); if (section != null) byY.put((int) section.getByte("Y").orElse((byte) 0), section); }
        return byY;
    }

    /**
     * Id del bioma de cada columna de un chunk guardado (índice x + z * 16), a la altura de su superficie; null si al
     * chunk le faltan datos.
     */
    public static String[] surfaceBiomes(CompoundTag chunk) {
        ChunkView view = nbt(chunk, null);
        ListTag sections = chunk.getList("sections").orElse(null);
        if (view == null || sections == null) return null;
        Map<Integer, CompoundTag> byY = sectionsByY(sections);
        String[] out = new String[256];
        for (int z = 0; z < 16; z++) {
            for (int x = 0; x < 16; x++) {
                out[x + z * 16] = biomeName(byY, x, view.highest(x, z).y(), z);
            }
        }
        return out;
    }

    private static String biomeName(Map<Integer, CompoundTag> byY, int x, int y, int z) {
        try {
            CompoundTag section = byY.get(Math.floorDiv(y, 16));
            if (section != null) {
                CompoundTag b = section.getCompound("biomes").orElse(null); if (b == null) return null;
                ListTag palette = b.getList("palette").orElse(null); if (palette == null || palette.isEmpty()) return null;
                int pi = 0;
                if (palette.size() > 1) {
                    long[] data = b.getLongArray("data").orElse(new long[0]);
                    // Desde 26.4 cada sección guarda un bioma por bloque (16³); los chunks sin convertir aún traen
                    // uno por cuarto (4³). Se distingue por el tamaño del array.
                    int min = 32 - Integer.numberOfLeadingZeros(palette.size() - 1);
                    boolean full = false; int bits = 0;
                    for (int n : new int[] {4096, 64}) {
                        for (int bb = min; bb <= 32 && bits == 0; bb++) if ((n + 64 / bb - 1) / (64 / bb) == data.length) { bits = bb; full = n == 4096; }
                        if (bits != 0) break;
                    }
                    if (bits != 0) {
                        int per = 64 / bits;
                        int index = full ? Math.floorMod(y, 16) * 256 + z * 16 + x : (Math.floorMod(y, 16) >> 2) * 16 + (z >> 2) * 4 + (x >> 2), slot = index / per;
                        if (slot < data.length) pi = (int) ((data[slot] >>> ((index % per) * bits)) & ((1L << bits) - 1));
                    }
                }
                return palette.getString(Math.min(pi, palette.size() - 1)).orElse(null);
            }
        } catch (Exception ignored) { }
        return null;
    }

    private record Section(CompoundTag data, int y) { }

    private static Surface highestSurface(List<Section> ordered, int x, int z) {
        for (Section section : ordered) for (int localY = 15; localY >= 0; localY--) { String block = blockAt(section.data, localY, x, z); if (!air(block)) return new Surface(block, section.y * 16 + localY); }
        return new Surface("minecraft:air", 0);
    }

    private static int height(long[] values, int index) { int bits = Math.max(1, (values.length * 64) / 256), per = 64 / bits, slot = index / per; return slot >= values.length ? 63 : (int) ((values[slot] >>> ((index % per) * bits)) & ((1L << bits) - 1)) - 1; }

    private static boolean emptyNbtSection(CompoundTag section) {
        ListTag palette = section.getCompound("block_states").flatMap(st -> st.getList("palette")).orElse(null);
        return palette == null || palette.isEmpty() || (palette.size() == 1 && air(paletteName(palette, 0)));
    }

    private static String blockAt(CompoundTag section, int localY, int x, int z) {
        CompoundTag states = section.getCompound("block_states").orElse(null); if (states == null) return "minecraft:air";
        ListTag palette = states.getList("palette").orElse(null); if (palette == null || palette.isEmpty()) return "minecraft:air";
        int index = localY * 256 + z * 16 + x, pi = 0;
        if (palette.size() > 1) { long[] data = states.getLongArray("data").orElse(new long[0]); int bits = Math.max(4, 32 - Integer.numberOfLeadingZeros(palette.size() - 1)), per = 64 / bits, slot = index / per; if (slot >= data.length) return "minecraft:air"; pi = (int) ((data[slot] >>> ((index % per) * bits)) & ((1L << bits) - 1)); }
        return pi >= palette.size() ? "minecraft:air" : paletteName(palette, pi);
    }

    /** Nombre del bloque de una entrada de paleta: 26.x guarda strings («minecraft:dirt»), antes era {Name:…}. */
    static String paletteName(ListTag palette, int index) {
        String name = palette.getString(index).orElse(null);
        // 26.3 mezcla strings (bloques sin propiedades) con {id, properties}; las versiones viejas usaban {Name, Properties}.
        if (name == null) name = palette.getCompound(index).flatMap(p -> p.getString("id").or(() -> p.getString("Name"))).orElse("minecraft:air");
        int bracket = name.indexOf('[');
        return bracket < 0 ? name : name.substring(0, bracket);
    }
}
