package smp.carpet428.client;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import org.jetbrains.annotations.Nullable;
import smp.carpet428.client.ui.Theme428;
import smp.carpet428.client.ui.UiTextField;
import smp.carpet428.network.PerimeterActionPayload;
import smp.carpet428.perimeters.Perimeter;

/**
 * Paleta de un perímetro: arriba lo que ya está en la paleta (clic para quitar), recientes, pestañas por categoría
 * y la rejilla de bloques y #tags. Cada clic se aplica al momento en el servidor.
 */
public final class BlockPalettePickerScreen extends MenuSubScreen {
    private static final List<String> COMMON_TAGS = List.of(
        "#minecraft:logs", "#minecraft:leaves", "#minecraft:planks", "#minecraft:base_stone_overworld",
        "#minecraft:coal_ores", "#minecraft:iron_ores", "#minecraft:diamond_ores", "#minecraft:gold_ores",
        "#minecraft:wool", "#minecraft:fire"
    );
    private static final List<String> EXTRA_NON_ITEM_BLOCKS = List.of(
        "minecraft:lava", "minecraft:water", "minecraft:powder_snow", "minecraft:fire", "minecraft:soul_fire",
        "minecraft:nether_portal", "minecraft:end_portal", "minecraft:end_gateway", "minecraft:bubble_column",
        "minecraft:frosted_ice", "minecraft:piston_head", "minecraft:moving_piston"
    );
    private static final int CELL = 22, GAP = 3, STRIDE = CELL + GAP;
    private static final int SMALL = 18;
    private static final int GREEN = 0xFF5FD38A, GREEN_BG = 0xFF1F3A2A, GREEN_TEXT = 0xFFC8F5D8;
    private static final int AMBER = 0xFFF0B44C;
    private static final int MAX_RECENT = 16;

    /** Últimos bloques que has tocado en cualquier perímetro durante la sesión (el más nuevo primero). */
    private static final LinkedHashSet<String> RECENT = new LinkedHashSet<>();

    private record Entry(String id, String label, boolean isTag, boolean special) {}

    private enum Tab {
        ALL("Todos", e -> true),
        TAGS("#Tags", Entry::isTag),
        ORES("Minerales", e -> !e.isTag() && has(e, "_ore", "ancient_debris", "raw_", "amethyst")),
        WOOD("Madera", e -> !e.isTag() && has(e, "log", "_wood", "planks", "leaves", "stem", "hyphae", "sapling", "bamboo")),
        STONE("Piedra", e -> !e.isTag() && has(e, "stone", "deepslate", "granite", "diorite", "andesite", "tuff", "calcite",
            "cobble", "blackstone", "basalt", "netherrack", "end_stone", "dripstone", "obsidian")),
        GROUND("Tierra", e -> !e.isTag() && has(e, "dirt", "grass_block", "sand", "gravel", "clay", "mud", "podzol",
            "mycelium", "snow", "ice", "moss", "nylium", "soul_soil")),
        SPECIAL("Especiales", Entry::special);

        final String label;
        final Predicate<Entry> test;

        Tab(String label, Predicate<Entry> test) {
            this.label = label;
            this.test = test;
        }

        private static boolean has(Entry e, String... parts) {
            for (String p : parts) if (e.id().contains(p)) return true;
            return false;
        }
    }

    private final String perimeterId;
    private final String perimeterName;
    private List<String> palette;
    private final List<Entry> all = new ArrayList<>();
    private Tab tab = Tab.ALL;
    private UiTextField search;
    private int scroll;
    private @Nullable Entry hovered;
    private @Nullable String hoveredId;

    public BlockPalettePickerScreen(PerimetersScreen parentScreen, Perimeter perimeter) {
        super("Paleta de bloques", parentScreen);
        this.perimeterId = perimeter.id;
        this.perimeterName = perimeter.name != null ? perimeter.name : perimeter.id;
        this.palette = new ArrayList<>(perimeter.palette != null ? perimeter.palette : List.of());
        buildCatalog();
    }

    public void syncFromParent(List<String> updatedPalette) {
        this.palette = new ArrayList<>(updatedPalette != null ? updatedPalette : List.of());
    }

    public void onServerSnapshot(String json, boolean canDelete) {
        if (parent instanceof PerimetersScreen p) p.replaceData(json, canDelete);
    }

    private void buildCatalog() {
        all.clear();
        for (String tag : COMMON_TAGS) all.add(new Entry(tag, PerimeterHudOverlay.shortName(tag), true, false));
        for (String idStr : EXTRA_NON_ITEM_BLOCKS) {
            Identifier id = Identifier.tryParse(idStr);
            if (id != null) BuiltInRegistries.BLOCK.getOptional(id).ifPresent(b -> all.add(new Entry(id.toString(), b.getName().getString(), false, true)));
        }
        for (Block block : BuiltInRegistries.BLOCK) {
            if (block == Blocks.AIR || block == Blocks.CAVE_AIR || block == Blocks.VOID_AIR || block.asItem() == Items.AIR) continue;
            Identifier id = BuiltInRegistries.BLOCK.getKey(block);
            all.add(new Entry(id.toString(), block.getName().getString(), false, false));
        }
    }

    @Override
    protected void init() {
        layout();
        String q = search != null ? search.getValue() : "";
        search = new UiTextField(font, 0, 0, 100, 18, "Buscar bloque o #tag (lava, logs…)");
        search.setMaxLength(80);
        search.setValue(q);
        search.setResponder(s -> scroll = 0);
        addWidget(search);
        setFocused(search);
        search.setFocused(true);
    }

    private void toggle(String id) {
        if (palette.contains(id)) {
            palette.remove(id);
            ClientPlayNetworking.send(new PerimeterActionPayload("remove_palette", perimeterId, id, ""));
        } else {
            palette.add(id);
            ClientPlayNetworking.send(new PerimeterActionPayload("add_palette", perimeterId, id, ""));
        }
        RECENT.remove(id);
        List<String> rest = new ArrayList<>(RECENT);
        RECENT.clear();
        RECENT.add(id);
        for (String r : rest) if (RECENT.size() < MAX_RECENT) RECENT.add(r);
    }

    private @Nullable Entry entry(String id) {
        for (Entry e : all) if (e.id().equals(id)) return e;
        return null;
    }

    private List<Entry> filtered() {
        String q = search != null ? search.getValue().strip().toLowerCase(Locale.ROOT) : "";
        List<Entry> out = new ArrayList<>();
        for (Entry e : all) {
            if (!tab.test.test(e)) continue;
            if (!q.isEmpty() && !e.id().toLowerCase(Locale.ROOT).contains(q) && !e.label().toLowerCase(Locale.ROOT).contains(q)) continue;
            out.add(e);
        }
        return out;
    }

    // ---------------------------------------------------------------- render

    @Override
    public void extractRenderState(GuiGraphicsExtractor c) {
        int mx = c.mouseX();
        int my = c.mouseY();
        float delta = c.partialTicks();
        super.extractRenderState(c);
        hits.clear();
        hovered = null;
        hoveredId = null;
        layout();
        drawFrame(c, "PALETA DE BLOQUES", perimeterName + " · " + palette.size() + (palette.size() == 1 ? " bloque" : " bloques") + " en la paleta",
            "Clic para añadir o quitar · los cambios se aplican al momento", mx, my);

        int x = panelX + 12, w = panelW - 24;
        int y = bodyTop() + 8;

        // Buscar + Listo
        String done = "Listo";
        int doneW = font.width(done) + 24;
        search.setBoxBounds(x, y, w - doneW - 6, 18);
        search.renderBox(c, x, y, w - doneW - 6, 18, mx, my, delta);
        int bx = x + w - doneW;
        boolean hd = over(bx, y, doneW, 18, mx, my);
        Theme428.drawCard(c, bx, y, doneW, 18, hd ? 0xFF28503A : GREEN_BG, GREEN);
        c.text(font, done, bx + 12, y + 5, GREEN_TEXT, false);
        hits.add(new Hit(bx, y, doneW, 18, this::onClose));
        y += 24;

        // En la paleta
        label(c, "EN LA PALETA · " + palette.size(), x, y);
        y += 11;
        y = drawStrip(c, palette, x, y, w, mx, my, palette.isEmpty() ? "Vacía: pulsa bloques de abajo para añadirlos." : null) + 6;

        // Recientes que no están ya en la paleta
        List<String> recent = new ArrayList<>();
        for (String r : RECENT) if (!palette.contains(r)) recent.add(r);
        if (!recent.isEmpty()) {
            label(c, "RECIENTES", x, y);
            y += 11;
            y = drawStrip(c, recent, x, y, w, mx, my, null) + 6;
        }

        // Pestañas
        int tx = x;
        for (Tab t : Tab.values()) {
            int tw = font.width(t.label) + 14;
            if (tx + tw > x + w) break;
            final Tab target = t;
            button(c, tx, y, tw, 16, t.label, tab == t, mx, my, () -> { tab = target; scroll = 0; });
            tx += tw + 3;
        }
        y += 22;

        drawGrid(c, filtered(), x, y, w, bodyBottom() - 6, mx, my);

        if (hovered != null || hoveredId != null) {
            String id = hovered != null ? hovered.id() : hoveredId;
            Entry e = hovered != null ? hovered : entry(id);
            boolean in = palette.contains(id);
            List<Component> tip = new ArrayList<>();
            tip.add(Component.literal(e != null ? e.label() : PerimeterHudOverlay.shortName(id)));
            tip.add(Component.literal(id).withColor(Theme428.TEXT_MUTED));
            tip.add(Component.literal(in ? "Clic: quitar de la paleta" : "Clic: añadir a la paleta").withColor(in ? AMBER : GREEN));
            c.setComponentTooltipForNextFrame(font, tip, mx, my);
        }
    }

    /** Fila de iconos pequeños (paleta o recientes); los que no caben se resumen en «+N». Devuelve la y final. */
    private int drawStrip(GuiGraphicsExtractor c, List<String> ids, int x, int y, int w, int mx, int my, @Nullable String empty) {
        if (ids.isEmpty()) {
            c.text(font, empty != null ? empty : "", x + 2, y + 5, Theme428.TEXT_MUTED, false);
            return y + SMALL;
        }
        int fit = Math.max(1, (w + 2) / (SMALL + 2));
        int count = ids.size() > fit ? fit - 1 : ids.size();
        for (int i = 0; i < count; i++) {
            String id = ids.get(i);
            int cx = x + i * (SMALL + 2);
            boolean in = palette.contains(id);
            boolean h = over(cx, y, SMALL, SMALL, mx, my);
            if (h) hoveredId = id;
            Theme428.drawCard(c, cx, y, SMALL, SMALL, h ? Theme428.CARD_HOVER : in ? Theme428.CARD_SELECTED : Theme428.CARD_BG,
                in ? GREEN : h ? Theme428.BORDER_BRIGHT : Theme428.BORDER_SUBTLE);
            c.item(PerimeterHudOverlay.iconForEntry(id), cx + 1, y + 1);
            if (id.startsWith("#")) c.text(font, "#", cx + 1, y + 1, AMBER, false);
            hits.add(new Hit(cx, y, SMALL, SMALL, () -> toggle(id)));
        }
        if (count < ids.size()) {
            String more = "+" + (ids.size() - count);
            int cx = x + count * (SMALL + 2);
            c.text(font, more, cx + 3, y + 5, Theme428.TEXT_MUTED, false);
        }
        return y + SMALL;
    }

    private void drawGrid(GuiGraphicsExtractor c, List<Entry> list, int x, int top, int w, int bottom, int mx, int my) {
        int view = bottom - top;
        int cols = Math.max(1, (w - 8 + GAP) / STRIDE);
        int rows = (list.size() + cols - 1) / cols;
        int contentH = rows * STRIDE;
        scroll = Math.max(0, Math.min(scroll, Math.max(0, contentH - view)));
        if (list.isEmpty()) {
            c.centeredText(font, "Nada coincide con la búsqueda.", x + w / 2, top + 20, Theme428.TEXT_MUTED);
            return;
        }
        boolean inGrid = my >= top && my < bottom;
        c.enableScissor(x, top, x + w, bottom);
        for (int i = 0; i < list.size(); i++) {
            int cx = x + (i % cols) * STRIDE;
            int cy = top + (i / cols) * STRIDE - scroll;
            if (cy + CELL < top || cy > bottom) continue;
            Entry e = list.get(i);
            boolean in = palette.contains(e.id());
            boolean h = inGrid && over(cx, cy, CELL, CELL, mx, my);
            if (h) hovered = e;
            Theme428.drawCard(c, cx, cy, CELL, CELL, in ? Theme428.CARD_SELECTED : h ? Theme428.CARD_HOVER : Theme428.CARD_BG,
                in ? GREEN : h ? Theme428.BORDER_BRIGHT : e.isTag() ? 0xFF4A3F2A : Theme428.BORDER_SUBTLE);
            c.item(PerimeterHudOverlay.iconForEntry(e.id()), cx + 3, cy + 3);
            if (e.isTag()) c.text(font, "#", cx + 2, cy + 2, AMBER, false);
            if (in) c.fill(cx + CELL - 5, cy + 2, cx + CELL - 2, cy + 5, GREEN);
            if (inGrid) hits.add(new Hit(cx, cy, CELL, CELL, () -> toggle(e.id())));
        }
        c.disableScissor();
        if (contentH > view) Theme428.drawScrollbar(c, x + w - 4, top, bottom, contentH, view, scroll, false);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double h, double v) {
        scroll = Math.max(0, scroll - (int) Math.signum(v) * STRIDE);
        return true;
    }
}
