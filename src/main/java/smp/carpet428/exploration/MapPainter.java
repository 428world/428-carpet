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
    /** Sube esto cuando cambie cómo se pinta una columna: invalida los resúmenes guardados en servidor y cliente. */
    public static final int FORMAT = 4;
    public static final byte PRESENT = 1, WATER = 2;

    private MapPainter() { }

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
    }

    public record Surface(String block, int y) { }

    /** Pinta un chunk en {@code out} a partir de la columna (offsetX, offsetZ). */
    public static void paint(ChunkView chunk, String dimension, Columns out, int offsetX, int offsetZ) {
        try {
            boolean scanSections = "minecraft:the_nether".equals(dimension) || "minecraft:the_end".equals(dimension);
            int baseX = chunk.baseX(), baseZ = chunk.baseZ();
            for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
                Surface surface = scanSections ? chunk.highest(x, z) : topSurface(chunk, chunk.top(x, z), x, z);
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

    private static Surface topSurface(ChunkView chunk, int y, int x, int z) {
        for (int current = y; current >= y - 24; current--) { String block = chunk.block(current, x, z); if (!air(block) && !invisible(block)) return new Surface(block, current); }
        return new Surface("minecraft:stone", y);
    }

    static boolean isWater(String b) { return b.equals("minecraft:water") || b.equals("minecraft:bubble_column") || b.equals("minecraft:kelp") || b.equals("minecraft:kelp_plant") || b.equals("minecraft:seagrass") || b.equals("minecraft:tall_seagrass"); }
    private static boolean invisible(String b) { return b.equals("minecraft:barrier") || b.equals("minecraft:light") || b.equals("minecraft:structure_void") || b.endsWith("glass_pane") || b.equals("minecraft:glass"); }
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
        int rgb = BASE.computeIfAbsent(block, b -> {
            try { MapColor mc = BuiltInRegistries.BLOCK.getValue(Identifier.parse(b)).defaultMapColor(); return mc == MapColor.NONE ? 0x7E7E7E : mc.col; } catch (Exception e) { return 0x7E7E7E; }
        });
        // Variación mínima por bloque para que las superficies grandes no sean planas.
        int noise = (int) ((wx * 73856093L ^ wz * 19349663L) & 7) - 3;
        return scale(rgb, 1 + noise * 0.012);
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
            public Biome biome(int x, int y, int z) { LevelChunkSection s = section(y); return s == null ? null : s.getNoiseBiome(x >> 2, (y & 15) >> 2, z >> 2).value(); }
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
        return new ChunkView() {
            public int baseX() { return baseX; }
            public int baseZ() { return baseZ; }
            public int top(int x, int z) { return height(heights, x + z * 16) - 64; }
            public String block(int y, int x, int z) { return topBlock(sections, y, x, z); }
            public Biome biome(int x, int y, int z) { return biomeAt(registry, sections, x, y, z); }
            public Surface highest(int x, int z) { return highestSurface(sections, x, z); }
        };
    }

    private static Biome biomeAt(Registry<Biome> registry, ListTag sections, int x, int y, int z) {
        if (registry == null) return null;
        String name = biomeName(sections, x, y, z);
        return name == null ? null : registry.getValue(Identifier.parse(name));
    }

    /**
     * Id del bioma de cada columna de un chunk guardado (índice x + z * 16), a la altura de su superficie; null si al
     * chunk le faltan datos.
     */
    public static String[] surfaceBiomes(CompoundTag chunk) {
        ChunkView view = nbt(chunk, null);
        ListTag sections = chunk.getList("sections").orElse(null);
        if (view == null || sections == null) return null;
        String[] out = new String[256];
        for (int z = 0; z < 16; z++) {
            for (int x = 0; x < 16; x++) {
                Surface surface = view.highest(x, z);
                int y = surface != null ? surface.y() : view.top(x, z);
                out[x + z * 16] = biomeName(sections, x, y, z);
            }
        }
        return out;
    }

    private static String biomeName(ListTag sections, int x, int y, int z) {
        try {
            for (int i = 0; i < sections.size(); i++) {
                CompoundTag section = sections.getCompound(i).orElse(null);
                if (section == null || section.getByte("Y").orElse((byte) 0) != (byte) Math.floorDiv(y, 16)) continue;
                CompoundTag b = section.getCompound("biomes").orElse(null); if (b == null) return null;
                ListTag palette = b.getList("palette").orElse(null); if (palette == null || palette.isEmpty()) return null;
                int pi = 0;
                if (palette.size() > 1) { long[] data = b.getLongArray("data").orElse(new long[0]); int bits = 32 - Integer.numberOfLeadingZeros(palette.size() - 1), per = 64 / bits; int index = (Math.floorMod(y, 16) >> 2) * 16 + (z >> 2) * 4 + (x >> 2), slot = index / per; if (slot < data.length) pi = (int) ((data[slot] >>> ((index % per) * bits)) & ((1L << bits) - 1)); }
                return palette.getString(Math.min(pi, palette.size() - 1)).orElse(null);
            }
        } catch (Exception ignored) { }
        return null;
    }

    private record Section(CompoundTag data, int y) { }

    private static Surface highestSurface(ListTag sections, int x, int z) {
        List<Section> ordered = new ArrayList<>();
        for (int i = 0; i < sections.size(); i++) { CompoundTag section = sections.getCompound(i).orElse(null); if (section != null) ordered.add(new Section(section, section.getByte("Y").orElse((byte) 0))); }
        ordered.sort(Comparator.comparingInt(Section::y).reversed());
        for (Section section : ordered) for (int localY = 15; localY >= 0; localY--) { String block = blockAt(section.data, localY, x, z); if (!air(block)) return new Surface(block, section.y * 16 + localY); }
        return new Surface("minecraft:air", 0);
    }

    private static int height(long[] values, int index) { int bits = Math.max(1, (values.length * 64) / 256), per = 64 / bits, slot = index / per; return slot >= values.length ? 63 : (int) ((values[slot] >>> ((index % per) * bits)) & ((1L << bits) - 1)) - 1; }

    private static String topBlock(ListTag sections, int y, int x, int z) {
        for (int i = 0; i < sections.size(); i++) { CompoundTag section = sections.getCompound(i).orElse(null); if (section == null || section.getByte("Y").orElse((byte) 0) != (byte) Math.floorDiv(y, 16)) continue; return blockAt(section, Math.floorMod(y, 16), x, z); }
        return "minecraft:air";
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
