package smp.carpet428.perimeters;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

/** Persistent perimeter region with block palette, cluster results, and World Eater monitor settings. */
public final class Perimeter {
    public String id;
    public String name;
    public String dimension;
    public int minX;
    public int minY;
    public int minZ;
    public int maxX;
    public int maxY;
    public int maxZ;
    public int origMinX;
    public int origMinY;
    public int origMinZ;
    public int origMaxX;
    public int origMaxY;
    public int origMaxZ;
    public boolean hasOrigBounds;
    public List<String> palette = new ArrayList<>();
    public int scannedChunks;
    public int totalChunks;
    public boolean complete;
    public int totalMatchedBlocks;
    public boolean resultsTruncated;
    public long createdAt;
    public long lastScanAt;
    public String requestedBy;
    public List<BlockCluster> clusters = new ArrayList<>();
    /** Bloques reales de la zona (sin aire, bedrock ni líquidos). Válido cuando solidCounted es true. */
    public long solidBlocks;
    public boolean solidCounted;
    /** Bloques reales por tipo («minecraft:stone» → 340000). Se rellena junto con solidBlocks. */
    public Map<String, Long> composition = new HashMap<>();

    // Fase 2: World Eater monitor & bot grid
    public boolean weEnabled;
    public int weTargetLowY = Integer.MIN_VALUE;
    public int weStallSeconds = 30;
    public String weStatus = "IDLE";
    public int weCurrentTntY = Integer.MIN_VALUE;
    public int weLoadedPct;
    public int weActiveBots;
    public int wePreviewBots;
    public String weHint = "";
    public boolean scanning;
    public int dirtyChunkCount;

    public Perimeter() {}

    public Perimeter(String id, String name, ResourceKey<Level> dimension, BlockPos first, BlockPos second) {
        this.id = id;
        this.name = name;
        this.createdAt = System.currentTimeMillis();
        setBounds(dimension, first, second);
        this.weTargetLowY = defaultLowYFor(this.dimension);
    }

    public static int defaultLowYFor(String dim) {
        if ("minecraft:the_nether".equals(dim)) return 8;
        if ("minecraft:the_end".equals(dim)) return 4;
        return -55;
    }

    public int effectiveTargetLowY() {
        return weTargetLowY == Integer.MIN_VALUE ? defaultLowYFor(dimension) : weTargetLowY;
    }

    public void setBounds(ResourceKey<Level> dimension, BlockPos first, BlockPos second) {
        this.dimension = dimension.identifier().toString();
        this.minX = Math.min(first.getX(), second.getX());
        this.minY = Math.min(first.getY(), second.getY());
        this.minZ = Math.min(first.getZ(), second.getZ());
        this.maxX = Math.max(first.getX(), second.getX());
        this.maxY = Math.max(first.getY(), second.getY());
        this.maxZ = Math.max(first.getZ(), second.getZ());
        if (!this.hasOrigBounds) {
            this.origMinX = this.minX;
            this.origMinY = this.minY;
            this.origMinZ = this.minZ;
            this.origMaxX = this.maxX;
            this.origMaxY = this.maxY;
            this.origMaxZ = this.maxZ;
            this.hasOrigBounds = true;
        }
        if (this.weTargetLowY == Integer.MIN_VALUE) {
            this.weTargetLowY = defaultLowYFor(this.dimension);
        }
        recomputeChunks();
        resetSolidCount();
    }

    /** Las esquinas han cambiado: el conteo de bloques reales deja de valer hasta el próximo escaneo. */
    public void resetSolidCount() {
        this.solidBlocks = 0;
        this.solidCounted = false;
        this.composition = new HashMap<>();
    }

    public void ensureOrigBounds() {
        if (!this.hasOrigBounds) {
            this.origMinX = this.minX;
            this.origMinY = this.minY;
            this.origMinZ = this.minZ;
            this.origMaxX = this.maxX;
            this.origMaxY = this.maxY;
            this.origMaxZ = this.maxZ;
            this.hasOrigBounds = true;
        }
    }

    public void recomputeChunks() {
        this.totalChunks = (Math.floorDiv(maxX, 16) - Math.floorDiv(minX, 16) + 1)
            * (Math.floorDiv(maxZ, 16) - Math.floorDiv(minZ, 16) + 1);
    }

    public boolean belongsTo(Level world) {
        return dimension != null && dimension.equals(world.dimension().identifier().toString());
    }

    /**
     * Si un jugador puede hacer lo que no se puede deshacer en este perímetro (borrarlo o redefinir sus límites con
     * el comando): el dueño ({@link #requestedBy}) o un gamemaster. Un perímetro sin dueño, solo un gamemaster.
     * Escanear, la paleta y el world eater son de todos.
     */
    public boolean canEdit(String playerUuid, boolean gamemaster) {
        return gamemaster || (requestedBy != null && requestedBy.equals(playerUuid));
    }

    /**
     * Tope de chunks por lado (1024 bloques). El límite de volumen no basta: un perímetro de un bloque de alto y de
     * ancho y millones de largo cabe en él y obliga a generar y recorrer millones de chunks.
     */
    public static final int MAX_CHUNKS_PER_SIDE = 64;

    /** Si el rectángulo de columnas de estas esquinas pasa del tope, el mensaje para el jugador; si no, null. */
    public static String chunkLimitError(int x1, int z1, int x2, int z2) {
        long spanX = Math.abs((long) Math.floorDiv(x2, 16) - Math.floorDiv(x1, 16)) + 1;
        long spanZ = Math.abs((long) Math.floorDiv(z2, 16) - Math.floorDiv(z1, 16)) + 1;
        if (spanX <= MAX_CHUNKS_PER_SIDE && spanZ <= MAX_CHUNKS_PER_SIDE) return null;
        return "El perímetro ocupa " + spanX + "×" + spanZ + " chunks y el máximo es " + MAX_CHUNKS_PER_SIDE + "×"
            + MAX_CHUNKS_PER_SIDE + " (" + MAX_CHUNKS_PER_SIDE * 16 + " bloques por lado).";
    }

    /** Si este perímetro pasa del tope de chunks; uno guardado antes del tope no se escanea ni se activa. */
    public String chunkLimitError() {
        return chunkLimitError(minX, minZ, maxX, maxZ);
    }
}
