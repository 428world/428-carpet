package smp.carpet428.client;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;

import com.google.gson.Gson;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.network.chat.Component;
import smp.carpet428.client.ui.Theme428;
import smp.carpet428.client.ui.UiButton;
import smp.carpet428.client.ui.UiScreen;
import smp.carpet428.client.ui.UiTextField;
import smp.carpet428.network.PerimeterActionPayload;
import smp.carpet428.network.PerimeterNetworking.DataSnapshot;
import smp.carpet428.perimeters.BlockCluster;
import smp.carpet428.perimeters.Perimeter;

/**
 * Perímetros: lista de zonas a la izquierda y, para la zona elegida, dos pestañas en la cabecera.
 * Análisis va de arriba abajo: paleta, escaneo y resultados. Vigilancia es el monitor de World Eater.
 */
public final class PerimetersScreen extends UiScreen {
    private static final Gson GSON = new Gson();
    private static final int SIDEBAR_W = 168;
    private static final int ZONE_H = 42;
    private static final int ZONE_GAP = 4;
    private static final int NEW_ZONE_H = 30;
    private static final int CHIP_H = 18;
    private static final int CHIP_GAP = 4;
    private static final int CHIP_ROWS = 2;
    private static final int BLOCK_ROW_H = 14;
    private static final int CLUSTER_H = 30;
    private static final int CLUSTER_GAP = 3;
    private static final int PRESET_ROW_H = 16;
    private static final int FOOTER_H = 26;
    private static final int BAR_FILL = 0xFF9E9EAE;
    private static final int STALLED = 0xFFE89A9A;
    private static final int LOW_Y = 0xFF8FD6A0;
    private static final int AMBER = 0xFFE8C07A;
    private static final int TAB_ANALYSIS = 0;
    private static final int TAB_MONITOR = 1;

    private DataSnapshot data;
    private boolean canDelete;
    private String selectedId;
    private int activeTab = TAB_ANALYSIS;
    private boolean savingPreset;
    private boolean editingBounds;
    private boolean presetMenuOpen;
    private String lastPresetName = "";
    private UiTextField presetNameField;
    private final UiTextField[] boundFields = new UiTextField[6];
    private UiTextField targetYField;
    private UiTextField stallSecField;
    private String syncedMonitorPerimeterId;

    private UiButton tabAnalysisBtn, tabMonitorBtn, hudBtn;
    private UiButton regionBtn, addBlockBtn, presetBtn, savePresetBtn, scanBtn, showAllBtn, hideAllBtn;
    /** Pestañas de Resultados: lo que hay de la paleta, o de qué está hecha toda la zona. */
    private UiButton paletteViewBtn, zoneViewBtn;
    private boolean zoneView;
    private static final int COMP_ROW_H = 18;
    private UiButton weToggleBtn, spawnBotsBtn, killBotsBtn, autoYBtn, applyCfgBtn;

    private double sidebarScroll, targetSidebarScroll;
    private double listScroll, targetListScroll;
    private boolean draggingScrollbar;

    /** Para estimar cuánto falta del escaneo en curso. */
    private String etaId;
    private long etaStartMs;
    private int etaStartChunks;

    public PerimetersScreen(String json, boolean canDelete) {
        super(Component.literal("Perímetros"));
        this.canDelete = canDelete;
        this.data = decode(json);
        pickDefaultSelection();
    }

    public void replaceData(String json, boolean canDelete) {
        boolean hadDelete = this.canDelete;
        this.canDelete = canDelete;
        this.data = decode(json);
        pickDefaultSelection();
        if (this.minecraft != null && this.minecraft.gui.screen() instanceof BlockPalettePickerScreen picker) {
            Perimeter sel = selectedPerimeter();
            if (sel != null) picker.syncFromParent(sel.palette);
        }
        if (hadDelete != canDelete && this.minecraft != null && this.minecraft.gui.screen() == this) init();
        syncMonitorFields(false);
    }

    public DataSnapshot currentData() {
        return data;
    }

    private void pickDefaultSelection() {
        if (data.perimeters == null || data.perimeters.isEmpty()) {
            selectedId = null;
            return;
        }
        if (selectedId != null && selectedPerimeter() != null) return;
        selectedId = (data.pinnedId != null && findPerimeter(data.pinnedId) != null)
            ? data.pinnedId
            : data.perimeters.get(0).id;
    }

    private Perimeter findPerimeter(String id) {
        if (data.perimeters == null || id == null) return null;
        for (Perimeter p : data.perimeters) {
            if (id.equals(p.id)) return p;
        }
        return null;
    }

    private Perimeter selectedPerimeter() {
        return findPerimeter(selectedId);
    }

    private List<Perimeter> perimeters() {
        return data.perimeters != null ? data.perimeters : List.of();
    }

    // ---------------------------------------------------------------- geometría

    private void layoutPanel() {
        computeStandardPanel();
    }

    private int contentX() { return panelX + SIDEBAR_W + 12; }
    private int contentW() { return panelW - SIDEBAR_W - 26; }
    private int bodyTop() { return panelY + 52; }
    private int bodyBottom() { return panelY + panelH - FOOTER_H - 6; }
    private int sidebarTop() { return panelY + 50; }
    private int sidebarBottom() { return panelY + panelH - FOOTER_H - 2; }

    private int boundsCardY() { return bodyTop() + 24; }
    private int paletteLabelY() { return bodyTop() + (editingBounds ? 24 + 62 + 8 : 26); }
    private int chipsTop() { return paletteLabelY() + 22; }
    private int chipsH() { return CHIP_ROWS * (CHIP_H + CHIP_GAP) - CHIP_GAP; }
    private int scanLabelY() { return chipsTop() + chipsH() + 8; }
    private int scanRowY() { return scanLabelY() + 12; }
    private int resultsLabelY() { return scanRowY() + 26; }
    private int listTop() { return resultsLabelY() + 20; }
    private int listBottom() { return bodyBottom(); }

    // ---------------------------------------------------------------- init

    @Override
    protected void init() {
        clearWidgets();
        layoutPanel();
        presetMenuOpen = false;
        Perimeter sel = selectedPerimeter();
        if (sel == null) {
            editingBounds = false;
            savingPreset = false;
        }

        int right = panelX + panelW - 36;
        hudBtn = UiButton.secondary(right - 50, panelY + 11, 50, 22, "HUD", b -> togglePin());
        tabMonitorBtn = UiButton.secondary(hudBtn.getX() - 4 - 78, panelY + 11, 78, 22, "Vigilancia", b -> switchTab(TAB_MONITOR));
        tabAnalysisBtn = UiButton.secondary(tabMonitorBtn.getX() - 4 - 70, panelY + 11, 70, 22, "Análisis", b -> switchTab(TAB_ANALYSIS));
        tabAnalysisBtn.setVariant(activeTab == TAB_ANALYSIS ? UiButton.Variant.PRIMARY : UiButton.Variant.SECONDARY);
        tabMonitorBtn.setVariant(activeTab == TAB_MONITOR ? UiButton.Variant.PRIMARY : UiButton.Variant.SECONDARY);
        addRenderableWidget(tabAnalysisBtn);
        addRenderableWidget(tabMonitorBtn);
        addRenderableWidget(hudBtn);

        int cx = contentX();
        int cw = contentW();

        // Análisis
        regionBtn = UiButton.secondary(cx + cw - 76, bodyTop(), 76, 18, "", b -> toggleBoundsEditor());
        addBlockBtn = UiButton.secondary(0, 0, 66, 18, "+ Bloque", b -> openPicker());
        presetBtn = UiButton.secondary(0, 0, 90, 18, "", b -> presetMenuOpen = !presetMenuOpen);
        savePresetBtn = UiButton.ghost(0, 0, 120, 18, "Guardar como preset", b -> {
            savingPreset = true;
            editingBounds = false;
            init();
        });
        scanBtn = UiButton.primary(0, 0, 96, 18, "", b -> toggleScan());
        showAllBtn = UiButton.ghost(0, 0, 80, 16, "Mostrar todo", b -> PerimeterGuide.selectAll(sortedClusters(selectedPerimeter())));
        hideAllBtn = UiButton.ghost(0, 0, 80, 16, "Ocultar todo", b -> PerimeterGuide.clear());
        paletteViewBtn = UiButton.secondary(0, 0, 50, 16, "Paleta", b -> setZoneView(false));
        zoneViewBtn = UiButton.secondary(0, 0, 78, 16, "Toda la zona", b -> setZoneView(true));
        for (UiButton b : List.of(regionBtn, addBlockBtn, presetBtn, savePresetBtn, scanBtn, showAllBtn, hideAllBtn, paletteViewBtn, zoneViewBtn)) {
            addRenderableWidget(b);
        }

        presetNameField = null;
        if (activeTab == TAB_ANALYSIS && savingPreset && sel != null) {
            int y = paletteLabelY();
            int fx = cx + 110;
            int fw = Math.max(80, cw - 110 - 136);
            presetNameField = new UiTextField(font, fx, y - 1, fw, 20, "Nombre del preset…");
            presetNameField.setMaxLength(40);
            if (!lastPresetName.isEmpty()) presetNameField.setValue(lastPresetName);
            addRenderableWidget(presetNameField);
            setFocused(presetNameField);
            presetNameField.setFocused(true);
            addRenderableWidget(UiButton.primary(cx + cw - 132, y - 1, 64, 20, "Guardar", b -> submitSavePreset()));
            addRenderableWidget(UiButton.secondary(cx + cw - 64, y - 1, 64, 20, "Cancelar", b -> {
                savingPreset = false;
                init();
            }));
        }

        for (int i = 0; i < 6; i++) boundFields[i] = null;
        if (activeTab == TAB_ANALYSIS && editingBounds && sel != null) {
            int by = boundsCardY();
            int[] vals = {sel.minX, sel.minY, sel.minZ, sel.maxX, sel.maxY, sel.maxZ};
            String[] ph = {"X1", "Y1", "Z1", "X2", "Y2", "Z2"};
            for (int i = 0; i < 6; i++) {
                UiTextField tf = new UiTextField(font, boundFieldX(cx, i), boundFieldY(by, i), 58, 17, ph[i]);
                tf.setMaxLength(9);
                tf.setFilter(s -> s.isEmpty() || s.matches("-?\\d{0,8}"));
                tf.setValue(String.valueOf(vals[i]));
                addRenderableWidget(tf);
                boundFields[i] = tf;
            }
            int btnX = cx + cw - 142;
            addRenderableWidget(UiButton.primary(btnX, by + 17, 66, 18, "Aplicar", b -> submitBounds()));
            addRenderableWidget(UiButton.secondary(btnX + 70, by + 17, 66, 18, "Restaurar", b -> resetBounds()));
            addRenderableWidget(UiButton.ghost(btnX, by + 39, 136, 18, "Cancelar", b -> {
                editingBounds = false;
                init();
            }));
        }

        // Vigilancia
        int c1Y = bodyTop();
        int c2Y = c1Y + 86;
        int c3Y = c2Y + 64;
        weToggleBtn = UiButton.secondary(cx + cw - 110, c1Y + 8, 100, 20, "", b -> sendAction("we_toggle", ""));
        spawnBotsBtn = UiButton.secondary(cx + cw - 178, c2Y + 18, 84, 20, "Spawn bots", b -> sendAction("we_spawn_bots", ""));
        killBotsBtn = UiButton.secondary(cx + cw - 90, c2Y + 18, 80, 20, "Matar bots", b -> sendAction("we_kill_bots", ""));
        autoYBtn = UiButton.ghost(cx + cw - 58, c3Y + 23, 48, 18, "Auto", b -> applyAutoY());
        applyCfgBtn = UiButton.primary(cx + cw - 58, c3Y + 46, 48, 18, "Aplicar", b -> submitWeConfig());
        for (UiButton b : List.of(weToggleBtn, spawnBotsBtn, killBotsBtn, autoYBtn, applyCfgBtn)) {
            addRenderableWidget(b);
        }

        if (activeTab == TAB_MONITOR && sel != null) {
            int fieldX = cx + cw - 120;
            targetYField = new UiTextField(font, fieldX, c3Y + 23, 56, 18, "-64..320");
            targetYField.setMaxLength(4);
            targetYField.setFilter(s -> s.isEmpty() || s.matches("-?\\d{0,3}"));
            addRenderableWidget(targetYField);

            stallSecField = new UiTextField(font, fieldX, c3Y + 46, 56, 18, "5..600");
            stallSecField.setMaxLength(3);
            stallSecField.setFilter(s -> s.isEmpty() || s.matches("\\d{0,3}"));
            addRenderableWidget(stallSecField);

            syncMonitorFields(true);
        } else {
            targetYField = null;
            stallSecField = null;
            syncedMonitorPerimeterId = null;
        }
        layoutControls();
    }

    private static int boundFieldX(int cx, int i) { return cx + 28 + (i % 3) * 64; }
    private static int boundFieldY(int by, int i) { return by + 18 + (i / 3) * 21; }

    /** Coloca y muestra/oculta los botones según el estado actual. Se llama en cada frame. */
    private void layoutControls() {
        Perimeter sel = selectedPerimeter();
        boolean has = sel != null;
        boolean analysis = has && activeTab == TAB_ANALYSIS;
        boolean monitor = has && activeTab == TAB_MONITOR;
        int cx = contentX();
        int cw = contentW();

        tabAnalysisBtn.setVisible(has);
        tabMonitorBtn.setVisible(has);
        hudBtn.setVisible(has);
        if (has) {
            boolean pinned = sel.id.equals(data.pinnedId);
            hudBtn.setLabel(pinned ? "• HUD" : "HUD");
            hudBtn.setVariant(pinned ? UiButton.Variant.PRIMARY : UiButton.Variant.SECONDARY);
        }

        regionBtn.setVisible(analysis && canDelete && !editingBounds);
        regionBtn.setLabel("Región ▾");
        regionBtn.setX(cx + cw - regionBtn.getWidth());
        regionBtn.setY(bodyTop());

        // Fila de la paleta: + Bloque · Preset ▾ · Guardar como preset, alineados a la derecha.
        boolean paletteBar = analysis && !savingPreset;
        int py = paletteLabelY() - 1;
        boolean hasPresets = data.presets != null && !data.presets.isEmpty();
        savePresetBtn.setVisible(paletteBar && !sel.palette.isEmpty());
        presetBtn.setVisible(paletteBar && hasPresets);
        addBlockBtn.setVisible(paletteBar);
        if (!presetBtn.isVisible()) presetMenuOpen = false;
        String presetLabel = (!lastPresetName.isEmpty() && hasPresets && data.presets.containsKey(lastPresetName))
            ? "Preset: " + Theme428.ellipsize(font, lastPresetName, 70) + " ▾"
            : "Presets ▾";
        presetBtn.setLabel(presetLabel);
        presetBtn.setWidth(font.width(presetLabel) + 16);
        int x = cx + cw;
        for (UiButton b : List.of(savePresetBtn, presetBtn, addBlockBtn)) {
            if (!b.isVisible()) continue;
            x -= b.getWidth();
            b.setX(x);
            b.setY(py);
            x -= 4;
        }

        scanBtn.setVisible(analysis);
        if (analysis) {
            scanBtn.setLabel(sel.scanning ? "Cancelar"
                : (sel.dirtyChunkCount > 0 ? "↻ Update (" + sel.dirtyChunkCount + ")" : "↻ Update"));
            scanBtn.setVariant(sel.scanning ? UiButton.Variant.SECONDARY : UiButton.Variant.PRIMARY);
            scanBtn.setWidth(Math.max(80, font.width(scanBtn.getMessage().getString()) + 18));
            scanBtn.setX(cx + cw - scanBtn.getWidth());
            scanBtn.setY(scanRowY());
        }

        paletteViewBtn.setVisible(analysis);
        zoneViewBtn.setVisible(analysis);
        if (analysis) {
            int tx = cx + font.width("RESULTADOS") + 8;
            paletteViewBtn.setWidth(font.width("Paleta") + 14);
            zoneViewBtn.setWidth(font.width("Toda la zona") + 14);
            paletteViewBtn.setX(tx);
            zoneViewBtn.setX(tx + paletteViewBtn.getWidth() + 4);
            paletteViewBtn.setY(resultsLabelY() - 4);
            zoneViewBtn.setY(resultsLabelY() - 4);
            paletteViewBtn.setVariant(zoneView ? UiButton.Variant.SECONDARY : UiButton.Variant.PRIMARY);
            zoneViewBtn.setVariant(zoneView ? UiButton.Variant.PRIMARY : UiButton.Variant.SECONDARY);
        }

        boolean anyClusters = analysis && !zoneView && !sel.clusters.isEmpty();
        showAllBtn.setVisible(anyClusters);
        hideAllBtn.setVisible(anyClusters && PerimeterGuide.count() > 0);
        hideAllBtn.setX(cx + cw - hideAllBtn.getWidth());
        hideAllBtn.setY(resultsLabelY() - 4);
        showAllBtn.setX(hideAllBtn.isVisible() ? hideAllBtn.getX() - 4 - showAllBtn.getWidth() : cx + cw - showAllBtn.getWidth());
        showAllBtn.setY(resultsLabelY() - 4);

        weToggleBtn.setVisible(monitor);
        spawnBotsBtn.setVisible(monitor);
        killBotsBtn.setVisible(monitor && sel.weActiveBots > 0);
        autoYBtn.setVisible(monitor);
        applyCfgBtn.setVisible(monitor);
        if (monitor) {
            weToggleBtn.setLabel(sel.weEnabled ? "Vigilar: ON" : "Vigilar: OFF");
            weToggleBtn.setVariant(sel.weEnabled ? UiButton.Variant.PRIMARY : UiButton.Variant.SECONDARY);
            spawnBotsBtn.setX(killBotsBtn.isVisible() ? cx + cw - 178 : cx + cw - 94);
        }
    }

    // ---------------------------------------------------------------- acciones

    private void switchTab(int tab) {
        if (activeTab == tab) return;
        activeTab = tab;
        savingPreset = false;
        editingBounds = false;
        init();
    }

    private void togglePin() {
        Perimeter sel = selectedPerimeter();
        if (sel == null) return;
        String nextPin = sel.id.equals(data.pinnedId) ? "" : sel.id;
        ClientPlayNetworking.send(new PerimeterActionPayload("pin_hud", nextPin, "", ""));
    }

    private void toggleBoundsEditor() {
        editingBounds = !editingBounds;
        savingPreset = false;
        init();
    }

    private void openPicker() {
        Perimeter sel = selectedPerimeter();
        if (sel != null && this.minecraft != null) {
            this.minecraft.gui.setScreen(new BlockPalettePickerScreen(this, sel));
        }
    }

    private void toggleScan() {
        Perimeter sel = selectedPerimeter();
        if (sel == null) return;
        sendAction(sel.scanning ? "cancel" : "update", "");
    }

    private void sendAction(String action, String arg) {
        Perimeter sel = selectedPerimeter();
        if (sel == null) return;
        ClientPlayNetworking.send(new PerimeterActionPayload(action, sel.id, arg, ""));
    }

    private void setZoneView(boolean on) {
        if (zoneView == on) return;
        zoneView = on;
        listScroll = targetListScroll = 0;
        init();
    }

    /** Tipos de bloque de la zona, de más a menos. */
    private static List<Map.Entry<String, Long>> composition(Perimeter p) {
        if (p.composition == null || p.composition.isEmpty()) return List.of();
        List<Map.Entry<String, Long>> out = new ArrayList<>(p.composition.entrySet());
        out.sort((a, b) -> Long.compare(b.getValue(), a.getValue()));
        return out;
    }

    private void selectZone(Perimeter p) {
        if (p.id.equals(selectedId)) return;
        selectedId = p.id;
        listScroll = targetListScroll = 0;
        init();
    }

    private void openNewZoneChat() {
        // Con el mapa disponible se marca ahí; si no, queda el comando.
        if (ExplorationMapScreen.openPicker(ExplorationMapScreen.Kind.PERIMETER, null, this, "perimeters")) return;
        if (this.minecraft != null) {
            this.minecraft.gui.setScreen(new ChatScreen("/perimeter ", false));
        }
    }

    private void syncMonitorFields(boolean force) {
        if (activeTab != TAB_MONITOR || targetYField == null || stallSecField == null) return;
        Perimeter sel = selectedPerimeter();
        if (sel == null) return;
        boolean changedPerimeter = !sel.id.equals(syncedMonitorPerimeterId);
        if (force || changedPerimeter || (!targetYField.isFocused() && !stallSecField.isFocused())) {
            targetYField.setValue(String.valueOf(sel.effectiveTargetLowY()));
            stallSecField.setValue(String.valueOf(sel.weStallSeconds));
            syncedMonitorPerimeterId = sel.id;
        }
    }

    private void submitSavePreset() {
        Perimeter p = selectedPerimeter();
        if (p == null || presetNameField == null) return;
        String name = presetNameField.getValue().trim();
        if (name.isEmpty()) return;
        lastPresetName = name;
        ClientPlayNetworking.send(new PerimeterActionPayload("save_preset", p.id, name, ""));
        savingPreset = false;
        init();
    }

    private int parseIntOr(UiTextField field, int fallback) {
        if (field == null) return fallback;
        String raw = field.getValue().trim();
        if (raw.isEmpty() || "-".equals(raw)) return fallback;
        try {
            return Integer.parseInt(raw);
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    private void applyAutoY() {
        Perimeter sel = selectedPerimeter();
        if (sel == null) return;
        int autoY = Perimeter.defaultLowYFor(sel.dimension);
        int stall = Math.max(5, Math.min(600, parseIntOr(stallSecField, sel.weStallSeconds)));
        if (targetYField != null) targetYField.setValue(String.valueOf(autoY));
        if (stallSecField != null) stallSecField.setValue(String.valueOf(stall));
        setFocused(null);
        sendWeConfig(sel, autoY, stall);
    }

    private void submitWeConfig() {
        Perimeter sel = selectedPerimeter();
        if (sel == null) return;
        int y = Math.max(-64, Math.min(320, parseIntOr(targetYField, sel.effectiveTargetLowY())));
        int s = Math.max(5, Math.min(600, parseIntOr(stallSecField, sel.weStallSeconds)));
        if (targetYField != null) targetYField.setValue(String.valueOf(y));
        if (stallSecField != null) stallSecField.setValue(String.valueOf(s));
        setFocused(null);
        sendWeConfig(sel, y, s);
    }

    private void sendWeConfig(Perimeter sel, int targetY, int stallSec) {
        int clampedY = Math.max(-64, Math.min(320, targetY));
        int clampedS = Math.max(5, Math.min(600, stallSec));
        ClientPlayNetworking.send(new PerimeterActionPayload("we_config", sel.id, String.valueOf(clampedY), String.valueOf(clampedS)));
    }

    private void submitBounds() {
        Perimeter sel = selectedPerimeter();
        if (sel == null) return;
        int[] cur = {sel.minX, sel.minY, sel.minZ, sel.maxX, sel.maxY, sel.maxZ};
        int[] next = new int[6];
        for (int i = 0; i < 6; i++) {
            next[i] = parseIntOr(boundFields[i], cur[i]);
        }
        String packed = next[0] + "," + next[1] + "," + next[2] + "," + next[3] + "," + next[4] + "," + next[5];
        ClientPlayNetworking.send(new PerimeterActionPayload("set_bounds", sel.id, packed, ""));
        editingBounds = false;
        init();
    }

    private void resetBounds() {
        Perimeter sel = selectedPerimeter();
        if (sel == null) return;
        ClientPlayNetworking.send(new PerimeterActionPayload("reset_bounds", sel.id, "", ""));
        editingBounds = false;
        init();
    }

    // ---------------------------------------------------------------- datos derivados

    private static List<BlockCluster> sortedClusters(Perimeter p) {
        if (p == null || p.clusters == null) return List.of();
        Minecraft mc = Minecraft.getInstance();
        List<BlockCluster> copy = new ArrayList<>(p.clusters);
        if (mc.player != null) {
            copy.sort(Comparator.comparingDouble(cl -> {
                double dx = cl.centerX - mc.player.getX();
                double dy = cl.centerY - mc.player.getY();
                double dz = cl.centerZ - mc.player.getZ();
                return dx * dx + dy * dy + dz * dz;
            }));
        }
        return copy;
    }

    /** Total por bloque, de mayor a menor. */
    private static List<Map.Entry<String, Integer>> blockTotals(Perimeter p) {
        Map<String, Integer> totals = new LinkedHashMap<>();
        if (p != null && p.clusters != null) {
            for (BlockCluster cl : p.clusters) totals.merge(cl.blockId, cl.count, Integer::sum);
        }
        List<Map.Entry<String, Integer>> out = new ArrayList<>(totals.entrySet());
        out.sort((a, b) -> Integer.compare(b.getValue(), a.getValue()));
        return out;
    }

    /** «Seleccionado: N bloques · M de T grupos» para los grupos resaltados de la zona, o null si no hay ninguno. */
    private static String selectionSummary(Perimeter p) {
        if (p == null || p.clusters == null || p.clusters.isEmpty()) return null;
        int groups = 0;
        long blocks = 0;
        for (BlockCluster cl : p.clusters) {
            if (PerimeterGuide.isSelected(cl)) {
                groups++;
                blocks += cl.count;
            }
        }
        if (groups == 0) return null;
        return "Seleccionado: " + fmt((int) Math.min(Integer.MAX_VALUE, blocks)) + (blocks == 1 ? " bloque · " : " bloques · ")
            + groups + " de " + p.clusters.size() + (p.clusters.size() == 1 ? " grupo" : " grupos");
    }

    private static boolean partial(Perimeter p) {
        return !p.complete && p.totalChunks > 0;
    }

    private int summaryH(Perimeter p, int blocks) {
        if (blocks == 0) return 0;
        return blocks * BLOCK_ROW_H + (partial(p) ? 12 : 0) + 8;
    }

    private int listContentH(Perimeter p) {
        if (zoneView) return p.composition == null ? 0 : p.composition.size() * COMP_ROW_H;
        List<BlockCluster> cl = p.clusters != null ? p.clusters : List.of();
        if (cl.isEmpty()) return 0;
        return summaryH(p, blockTotals(p).size()) + cl.size() * (CLUSTER_H + CLUSTER_GAP) - CLUSTER_GAP;
    }

    private int maxListScroll(Perimeter p) {
        if (p == null) return 0;
        return Math.max(0, listContentH(p) - (listBottom() - listTop()));
    }

    private int sidebarContentH() {
        return perimeters().size() * (ZONE_H + ZONE_GAP) + NEW_ZONE_H;
    }

    private int maxSidebarScroll() {
        return Math.max(0, sidebarContentH() - (sidebarBottom() - sidebarTop()));
    }

    private static String prettyDimension(String dim) {
        if (dim == null) return "?";
        return switch (dim) {
            case "minecraft:overworld" -> "Overworld";
            case "minecraft:the_nether" -> "Nether";
            case "minecraft:the_end" -> "End";
            default -> dim.contains(":") ? dim.substring(dim.indexOf(':') + 1) : dim;
        };
    }

    private static String sizeText(Perimeter p) {
        return (p.maxX - p.minX + 1) + "×" + (p.maxY - p.minY + 1) + "×" + (p.maxZ - p.minZ + 1);
    }

    /** Bloques reales de la zona en formato corto, o el estado del conteo si aún no hay cifra. */
    private static String solidText(Perimeter p) {
        if (p.solidCounted) return compact(p.solidBlocks) + " bloques";
        if (p.scanning) return "Contando… " + compact(p.solidBlocks);
        return "Sin contar";
    }

    /** Bloques que caben en la zona (ancho × alto × fondo). */
    private static long volume(Perimeter p) {
        return (long) (p.maxX - p.minX + 1) * (p.maxY - p.minY + 1) * (p.maxZ - p.minZ + 1);
    }

    /** 950 · 12.4K · 1.2M · 3.5MM (mil millones). */
    private static String compact(long n) {
        if (n < 1_000) return String.valueOf(n);
        double v;
        String suffix;
        if (n < 1_000_000) { v = n / 1e3; suffix = "K"; }
        else if (n < 1_000_000_000L) { v = n / 1e6; suffix = "M"; }
        else { v = n / 1e9; suffix = "MM"; }
        String num = v >= 100 ? String.valueOf(Math.round(v)) : String.format(java.util.Locale.ROOT, "%.1f", v);
        if (num.endsWith(".0")) num = num.substring(0, num.length() - 2);
        return num + suffix;
    }

    private static String fmtLong(long n) {
        return String.format(java.util.Locale.ROOT, "%,d", n).replace(',', '.');
    }

    private static int chunkCount(Perimeter p) {
        if (p.totalChunks > 0) return p.totalChunks;
        return ((Math.floorDiv(p.maxX, 16) - Math.floorDiv(p.minX, 16)) + 1)
            * ((Math.floorDiv(p.maxZ, 16) - Math.floorDiv(p.minZ, 16)) + 1);
    }

    private static String formatWeStatus(String status) {
        if (status == null) return "INACTIVO";
        return switch (status) {
            case "RUNNING" -> "ACTIVO";
            case "STALLED" -> "ATASCADO";
            case "LOW_Y" -> "CAPA BAJA";
            case "UNLOADED" -> "DESCARGADA";
            default -> "INACTIVO";
        };
    }

    private static int weStatusColor(String status) {
        return switch (status != null ? status : "IDLE") {
            case "STALLED" -> STALLED;
            case "LOW_Y" -> LOW_Y;
            case "RUNNING" -> Theme428.TEXT_PRIMARY;
            case "UNLOADED" -> Theme428.TEXT_MUTED;
            default -> Theme428.TEXT_SECONDARY;
        };
    }

    private static String fmt(int n) {
        return String.format(java.util.Locale.ROOT, "%,d", n).replace(',', '.');
    }

    private static String ago(long whenMs) {
        long s = Math.max(0, (System.currentTimeMillis() - whenMs) / 1000);
        if (s < 60) return "hace un momento";
        if (s < 3600) return "hace " + (s / 60) + " min";
        if (s < 86400) return "hace " + (s / 3600) + " h";
        return "hace " + (s / 86400) + " d";
    }

    /** Estimación de lo que falta, a partir del ritmo observado desde que se abrió la pantalla. */
    private String eta(Perimeter p) {
        if (!p.scanning || p.totalChunks <= 0) {
            etaId = null;
            return "";
        }
        long now = System.currentTimeMillis();
        if (!p.id.equals(etaId) || p.scannedChunks < etaStartChunks) {
            etaId = p.id;
            etaStartMs = now;
            etaStartChunks = p.scannedChunks;
            return "";
        }
        double secs = (now - etaStartMs) / 1000.0;
        int done = p.scannedChunks - etaStartChunks;
        if (secs < 2 || done <= 0) return "";
        double left = (p.totalChunks - p.scannedChunks) / (done / secs);
        if (left < 60) return " · ~" + Math.max(1, (int) Math.round(left)) + " s";
        if (left < 3600) return " · ~" + (int) Math.round(left / 60) + " min";
        return " · ~" + String.format(java.util.Locale.ROOT, "%.1f", left / 3600) + " h";
    }

    // ---------------------------------------------------------------- render

    @Override
    public void extractRenderState(GuiGraphicsExtractor c) {
        int mx = c.mouseX();
        int my = c.mouseY();
        float delta = c.partialTicks();
        layoutPanel();
        layoutControls();
        Perimeter sel = selectedPerimeter();

        targetSidebarScroll = Math.max(0, Math.min(targetSidebarScroll, maxSidebarScroll()));
        sidebarScroll += (targetSidebarScroll - sidebarScroll) * Math.min(1.0, delta * 0.45 + 0.25);
        targetListScroll = Math.max(0, Math.min(targetListScroll, maxListScroll(sel)));
        listScroll += (targetListScroll - listScroll) * Math.min(1.0, delta * 0.45 + 0.25);

        extractBackground(c);
        int n = perimeters().size();
        String subtitle = n + (n == 1 ? " zona" : " zonas") + (sel != null ? " · " + sel.name : "");
        drawWindowFrame(c, "Perímetros", subtitle);
        drawCloseButton(c, mx, my);

        String tooltip = renderSidebar(c, mx, my);

        int cx = contentX();
        int cw = contentW();
        if (sel == null) {
            int midY = (bodyTop() + bodyBottom()) / 2;
            c.centeredText(font, "Todavía no hay zonas.", cx + cw / 2, midY - 12, Theme428.TEXT_SECONDARY);
            c.centeredText(font, "Crea una con «+ Nueva zona» o /perimeter <nombre> <esquina1> <esquina2>.",
                cx + cw / 2, midY + 4, Theme428.TEXT_MUTED);
        } else if (activeTab == TAB_ANALYSIS) {
            String t = renderAnalysis(c, sel, cx, cw, mx, my, delta);
            if (t != null) tooltip = t;
        } else {
            renderMonitor(c, sel, cx, cw, mx, my, delta);
        }

        Theme428.drawFooter(c, panelX, panelY + panelH - FOOTER_H, panelW, panelY + panelH);
        String footer = activeTab == TAB_MONITOR && sel != null
            ? "Vigilancia en game-ticks reales · Los avisos van al bot de Discord"
            : "Clic en un resultado para resaltarlo en el mundo · Update re-escanea al instante";
        int footY = panelY + panelH - FOOTER_H + 9;
        String picked = activeTab == TAB_ANALYSIS ? selectionSummary(sel) : null;
        if (picked != null) {
            int pw = font.width(picked);
            c.text(font, picked, panelX + 14, footY, Theme428.TEXT_PRIMARY, false);
            int room = panelW - 28 - pw - 16;
            if (room > 60) {
                String hint = Theme428.ellipsize(font, footer, room);
                c.text(font, hint, panelX + panelW - 14 - font.width(hint), footY, Theme428.TEXT_MUTED, false);
            }
        } else {
            c.text(font, Theme428.ellipsize(font, footer, panelW - 28), panelX + 14, footY, Theme428.TEXT_MUTED, false);
        }

        super.extractRenderState(c);

        if (presetMenuOpen && sel != null) {
            String t = renderPresetMenu(c, mx, my);
            if (t != null) tooltip = t;
        }
        if (tooltip == null) tooltip = buttonTooltip(mx, my);
        if (tooltip != null) c.setTooltipForNextFrame(font, Component.literal(tooltip), mx, my);
    }

    private String buttonTooltip(int mx, int my) {
        if (isCloseButtonHit(mx, my)) return "Cerrar";
        if (hudBtn.isVisible() && hudBtn.isMouseOver(mx, my)) return "Mostrar esta zona en el HUD";
        if (regionBtn.isVisible() && regionBtn.isMouseOver(mx, my)) return "Cambiar las esquinas de la zona";
        if (addBlockBtn.isVisible() && addBlockBtn.isMouseOver(mx, my)) return "Elegir bloques o #tags para contar";
        if (savePresetBtn.isVisible() && savePresetBtn.isMouseOver(mx, my)) return "Guardar esta paleta para usarla en otras zonas";
        if (scanBtn.isVisible() && scanBtn.isMouseOver(mx, my)) {
            Perimeter sel = selectedPerimeter();
            if (sel != null && sel.scanning) return "Parar el escaneo";
            return sel != null && sel.dirtyChunkCount > 0
                ? "Re-escanear los " + sel.dirtyChunkCount + " chunks que han cambiado"
                : "Volver a escanear la zona";
        }
        if (showAllBtn.isVisible() && showAllBtn.isMouseOver(mx, my)) return "Resaltar todos los resultados en el mundo";
        if (hideAllBtn.isVisible() && hideAllBtn.isMouseOver(mx, my)) return "Quitar todos los resaltados";
        if (killBotsBtn.isVisible() && killBotsBtn.isMouseOver(mx, my)) return "Desconectar los bots de esta zona";
        if (spawnBotsBtn.isVisible() && spawnBotsBtn.isMouseOver(mx, my)) return "Conectar los bots que mantienen la zona cargada";
        if (autoYBtn.isVisible() && autoYBtn.isMouseOver(mx, my)) return "Usar la capa baja por defecto de la dimensión";
        return null;
    }

    private String renderSidebar(GuiGraphicsExtractor c, int mx, int my) {
        String tooltip = null;
        c.fill(panelX + 1, panelY + 44, panelX + SIDEBAR_W, panelY + panelH - FOOTER_H, Theme428.SIDEBAR_BG);
        c.fill(panelX + SIDEBAR_W, panelY + 44, panelX + SIDEBAR_W + 1, panelY + panelH - FOOTER_H, Theme428.BORDER_SUBTLE);

        int top = sidebarTop(), bot = sidebarBottom();
        int x = panelX + 6;
        int w = SIDEBAR_W - 12;
        boolean inSide = mx >= x && mx < x + w && my >= top && my < bot;
        List<Perimeter> list = perimeters();
        c.enableScissor(panelX + 2, top, panelX + SIDEBAR_W - 1, bot);
        for (int i = 0; i < list.size(); i++) {
            Perimeter p = list.get(i);
            int y = top + i * (ZONE_H + ZONE_GAP) - (int) Math.round(sidebarScroll);
            if (y + ZONE_H < top || y > bot) continue;
            boolean isSel = p.id.equals(selectedId);
            boolean hover = inSide && my >= y && my < y + ZONE_H;
            Theme428.drawCard(c, x, y, w, ZONE_H,
                isSel ? Theme428.CARD_SELECTED : (hover ? Theme428.CARD_HOVER : Theme428.CARD_BG),
                isSel ? Theme428.BORDER_BRIGHT : Theme428.BORDER_SUBTLE);
            if (isSel) c.fill(x, y, x + 2, y + ZONE_H, Theme428.ACCENT_GOLD);

            int nameRight = x + w - 8;
            if (p.weEnabled) nameRight -= font.width("WE") + 14;
            if (canDelete && hover) nameRight -= 12;
            String prefix = p.id.equals(data.pinnedId) ? "• " : "";
            c.text(font, Theme428.ellipsize(font, prefix + p.name, nameRight - x - 8), x + 7, y + 5,
                isSel ? Theme428.TEXT_PRIMARY : Theme428.TEXT_SECONDARY);
            int bx = x + w - 6;
            if (canDelete && hover) {
                bx -= 10;
                boolean overDel = mx >= bx - 2;
                c.text(font, "×", bx + 2, y + 5, overDel ? STALLED : Theme428.TEXT_MUTED, false);
                if (overDel) tooltip = "Borrar la zona «" + p.name + "»";
                bx -= 4;
            }
            if (p.weEnabled) {
                int bw = font.width("WE") + 10;
                Theme428.drawBadge(c, font, bx - bw, y + 3, "WE", Theme428.CARD_ALT_BG, weStatusColor(p.weStatus));
            }
            c.text(font, Theme428.ellipsize(font, sizeText(p) + " · " + solidText(p), w - 14),
                x + 7, y + 17, Theme428.TEXT_MUTED, false);
            String third;
            int thirdColor = Theme428.TEXT_MUTED;
            if (p.scanning && p.totalChunks > 0) {
                third = "Escaneando " + (p.scannedChunks * 100 / p.totalChunks) + "%";
                thirdColor = Theme428.TEXT_SECONDARY;
            } else if (p.weEnabled) {
                third = "WE " + formatWeStatus(p.weStatus).toLowerCase(java.util.Locale.ROOT);
                thirdColor = weStatusColor(p.weStatus);
            } else {
                third = prettyDimension(p.dimension) + " · " + fmt(chunkCount(p)) + " chunks";
            }
            c.text(font, Theme428.ellipsize(font, third, w - 14), x + 7, y + 29, thirdColor, false);
        }

        int ny = top + list.size() * (ZONE_H + ZONE_GAP) - (int) Math.round(sidebarScroll);
        if (ny < bot && ny + NEW_ZONE_H > top) {
            boolean hover = inSide && my >= ny && my < ny + NEW_ZONE_H;
            drawDashedCard(c, x, ny, w, NEW_ZONE_H, hover ? Theme428.BORDER_BRIGHT : Theme428.BORDER_SUBTLE, hover ? Theme428.CARD_HOVER : 0);
            c.centeredText(font, "+ Nueva zona", x + w / 2, ny + 6, hover ? Theme428.TEXT_PRIMARY : Theme428.TEXT_SECONDARY);
            c.centeredText(font, "con /perimeter", x + w / 2, ny + 18, Theme428.TEXT_MUTED);
            if (hover) tooltip = "Abre el chat con /perimeter <nombre> <esquina1> <esquina2>";
        }
        c.disableScissor();
        Theme428.drawScrollbar(c, panelX + SIDEBAR_W - 5, top, bot, sidebarContentH(), bot - top, sidebarScroll, false);
        return tooltip;
    }

    private static void drawDashedCard(GuiGraphicsExtractor c, int x, int y, int w, int h, int color, int bg) {
        if (bg != 0) c.fill(x, y, x + w, y + h, bg);
        for (int i = x; i < x + w; i += 4) {
            int e = Math.min(i + 2, x + w);
            c.fill(i, y, e, y + 1, color);
            c.fill(i, y + h - 1, e, y + h, color);
        }
        for (int j = y; j < y + h; j += 4) {
            int e = Math.min(j + 2, y + h);
            c.fill(x, j, x + 1, e, color);
            c.fill(x + w - 1, j, x + w, e, color);
        }
    }

    private void drawLabel(GuiGraphicsExtractor c, String text, int x, int y) {
        c.text(font, text, x, y, Theme428.TEXT_MUTED, false);
    }

    private String renderAnalysis(GuiGraphicsExtractor c, Perimeter sel, int cx, int cw, int mx, int my, float delta) {
        String tooltip = null;

        // Esquinas
        String coords = "[" + sel.minX + ", " + sel.minY + ", " + sel.minZ + "] → [" + sel.maxX + ", " + sel.maxY + ", " + sel.maxZ + "]";
        int coordsRight = regionBtn.isVisible() ? regionBtn.getX() - 8 : cx + cw;
        // Volumen destacado a la izquierda; luego esquinas y dimensión.
        long vol = volume(sel);
        String volTxt = solidText(sel);
        int volW = font.width(volTxt);
        int rowY = bodyTop() + 5;
        c.text(font, volTxt, cx, rowY, Theme428.TEXT_PRIMARY);
        if (mx >= cx && mx < cx + volW && my >= rowY - 2 && my < rowY + 10) {
            tooltip = sel.solidCounted
                ? fmtLong(sel.solidBlocks) + " bloques reales (sin aire, bedrock ni líquidos) de " + fmtLong(vol) + " posibles"
                : (sel.scanning ? "Contando bloques reales: " + fmtLong(sel.solidBlocks) + " por ahora"
                    : "Pulsa Update para contar los bloques reales (sin aire, bedrock ni líquidos)");
        }
        int restX = cx + volW + 4;
        if (coordsRight - restX > 20) {
            c.text(font, Theme428.ellipsize(font, "· " + coords + " · " + prettyDimension(sel.dimension), coordsRight - restX),
                restX, rowY, Theme428.TEXT_SECONDARY, false);
        }

        if (editingBounds) {
            int by = boundsCardY();
            Theme428.drawCard(c, cx, by, cw, 62, Theme428.CARD_BG, Theme428.BORDER_SUBTLE);
            int rx1 = sel.hasOrigBounds ? sel.origMinX : sel.minX;
            int ry1 = sel.hasOrigBounds ? sel.origMinY : sel.minY;
            int rz1 = sel.hasOrigBounds ? sel.origMinZ : sel.minZ;
            int rx2 = sel.hasOrigBounds ? sel.origMaxX : sel.maxX;
            int ry2 = sel.hasOrigBounds ? sel.origMaxY : sel.maxY;
            int rz2 = sel.hasOrigBounds ? sel.origMaxZ : sel.maxZ;
            String refTxt = "Al crearla: [" + rx1 + ", " + ry1 + ", " + rz1 + "] → [" + rx2 + ", " + ry2 + ", " + rz2 + "]";
            c.text(font, Theme428.ellipsize(font, refTxt, cw - 16), cx + 8, by + 5, Theme428.TEXT_MUTED, false);
            c.text(font, "P1", cx + 8, by + 22, Theme428.TEXT_SECONDARY, false);
            c.text(font, "P2", cx + 8, by + 43, Theme428.TEXT_SECONDARY, false);
            for (int i = 0; i < 6; i++) {
                if (boundFields[i] != null) {
                    boundFields[i].renderBox(c, boundFieldX(cx, i), boundFieldY(by, i), 58, 17, mx, my, delta);
                }
            }
        }

        // Paleta
        int ly = paletteLabelY();
        drawLabel(c, "PALETA A CONTAR" + (sel.palette.isEmpty() ? "" : " (" + sel.palette.size() + ")"), cx, ly + 4);
        if (savingPreset && presetNameField != null) {
            presetNameField.renderBox(c, cx + 110, ly - 1, Math.max(80, cw - 110 - 136), 20, mx, my, delta);
        }
        String t = renderChips(c, sel, cx, cw, mx, my);
        if (t != null) tooltip = t;

        // Escaneo
        int sy = scanLabelY();
        drawLabel(c, "ESCANEO", cx, sy);
        int ry = scanRowY();
        String scanText;
        float ratio;
        if (sel.scanning || partial(sel)) {
            scanText = fmt(sel.scannedChunks) + " / " + fmt(sel.totalChunks) + " chunks" + eta(sel);
            ratio = sel.totalChunks > 0 ? (float) sel.scannedChunks / sel.totalChunks : 0f;
        } else if (sel.complete) {
            scanText = "Completo · " + fmt(chunkCount(sel)) + " chunks"
                + (sel.lastScanAt > 0 ? " · " + ago(sel.lastScanAt) : "")
                + (sel.dirtyChunkCount > 0 ? " · " + sel.dirtyChunkCount + " cambiados" : "");
            ratio = 1f;
        } else {
            scanText = "Sin escanear";
            ratio = 0f;
        }
        int textRight = scanBtn.isVisible() ? scanBtn.getX() - 8 : cx + cw;
        int maxText = Math.max(60, (textRight - cx) * 3 / 5);
        String shown = Theme428.ellipsize(font, scanText, maxText);
        int tw = font.width(shown);
        int barRight = textRight - tw - 8;
        if (barRight - cx >= 30) {
            Theme428.drawProgressBar(c, cx, ry + 5, barRight - cx, 8, ratio, ratio >= 1f ? LOW_Y : BAR_FILL);
            c.text(font, shown, textRight - tw, ry + 5, Theme428.TEXT_SECONDARY, false);
        } else {
            c.text(font, shown, cx, ry + 5, Theme428.TEXT_SECONDARY, false);
        }

        // Resultados
        List<BlockCluster> clusters = sortedClusters(sel);
        int rly = resultsLabelY();
        drawLabel(c, "RESULTADOS", cx, rly);
        int infoX = zoneViewBtn.getX() + zoneViewBtn.getWidth() + 8;
        int resRight = showAllBtn.isVisible() ? showAllBtn.getX() - 8 : cx + cw;
        String resInfo = zoneView
            ? (sel.composition == null || sel.composition.isEmpty() ? "" : sel.composition.size() + (sel.composition.size() == 1 ? " tipo de bloque" : " tipos de bloque"))
            : (clusters.isEmpty() ? "" : clusters.size() + (clusters.size() == 1 ? " grupo · " : " grupos · ") + fmt(sel.totalMatchedBlocks) + " bloques");
        if (!resInfo.isEmpty() && resRight - infoX > 30) {
            drawLabel(c, Theme428.ellipsize(font, resInfo, resRight - infoX), infoX, rly);
        }
        if (zoneView) {
            String compTip = renderComposition(c, sel, cx, cw, mx, my);
            return compTip != null ? compTip : tooltip;
        }

        int lTop = listTop(), lBot = listBottom();
        if (clusters.isEmpty()) {
            String msg = sel.palette.isEmpty() ? "Añade bloques a la paleta para ver dónde están."
                : (sel.scanning ? "Buscando…" : (sel.complete ? "No hay bloques de la paleta en la zona." : "Sin resultados todavía: pulsa Update."));
            c.centeredText(font, msg, cx + cw / 2, lTop + Math.max(6, (lBot - lTop) / 2 - 4), Theme428.TEXT_MUTED);
            return tooltip;
        }

        List<Map.Entry<String, Integer>> totals = blockTotals(sel);
        int maxTotal = totals.isEmpty() ? 1 : Math.max(1, totals.get(0).getValue());
        int rowW = cw - 8;
        boolean inList = my >= lTop && my < lBot && mx >= cx && mx < cx + rowW;
        c.enableScissor(cx, lTop, cx + cw, lBot);
        int y = lTop - (int) Math.round(listScroll);
        int nameW = Math.min(120, rowW / 3);
        int numW = font.width("000.000") + 4;
        for (Map.Entry<String, Integer> e : totals) {
            if (y + BLOCK_ROW_H >= lTop && y <= lBot) {
                boolean hover = inList && my >= y && my < y + BLOCK_ROW_H;
                boolean allOn = clusters.stream().filter(cl -> e.getKey().equals(cl.blockId)).allMatch(PerimeterGuide::isSelected);
                if (hover) c.fill(cx, y, cx + rowW, y + BLOCK_ROW_H, Theme428.CARD_HOVER);
                c.text(font, Theme428.ellipsize(font, PerimeterHudOverlay.shortName(e.getKey()), nameW - 4), cx + 4, y + 3,
                    allOn ? Theme428.TEXT_PRIMARY : Theme428.TEXT_SECONDARY, false);
                int barX = cx + nameW;
                int barW = rowW - nameW - numW - 4;
                if (barW > 10) {
                    Theme428.drawProgressBar(c, barX, y + 4, barW, 6, (float) e.getValue() / maxTotal, allOn ? Theme428.TEXT_PRIMARY : BAR_FILL);
                }
                String num = fmt(e.getValue());
                c.text(font, num, cx + rowW - 4 - font.width(num), y + 3, Theme428.TEXT_SECONDARY, false);
                if (hover) tooltip = allOn ? "Clic para dejar de resaltar todos los grupos de este bloque" : "Clic para resaltar todos los grupos de este bloque";
            }
            y += BLOCK_ROW_H;
        }
        if (partial(sel)) {
            c.text(font, "Parcial: se completan al terminar el escaneo", cx + 4, y + 2, AMBER, false);
            y += 12;
        }
        y += 8;

        for (BlockCluster cl : clusters) {
            if (y + CLUSTER_H >= lTop && y <= lBot) {
                boolean on = PerimeterGuide.isSelected(cl);
                boolean hover = inList && my >= y && my < y + CLUSTER_H;
                Theme428.drawCard(c, cx, y, rowW, CLUSTER_H,
                    on ? Theme428.CARD_SELECTED : (hover ? Theme428.CARD_HOVER : Theme428.CARD_BG),
                    on ? Theme428.ACCENT_GOLD : Theme428.BORDER_SUBTLE);
                c.item(PerimeterHudOverlay.iconForEntry(cl.blockId), cx + 6, y + 7);
                String tag = on ? "Resaltado" : "Resaltar";
                int tagW = font.width(tag);
                int textW = rowW - 30 - tagW - 16;
                c.text(font, Theme428.ellipsize(font, PerimeterHudOverlay.shortName(cl.blockId) + "  ×" + fmt(cl.count), textW),
                    cx + 28, y + 5, Theme428.TEXT_PRIMARY);
                String where = "[" + cl.centerX + ", " + cl.centerY + ", " + cl.centerZ + "]  "
                    + (cl.maxX - cl.minX + 1) + "×" + (cl.maxY - cl.minY + 1) + "×" + (cl.maxZ - cl.minZ + 1);
                c.text(font, Theme428.ellipsize(font, where, textW), cx + 28, y + 17, Theme428.TEXT_MUTED, false);
                c.text(font, tag, cx + rowW - tagW - 8, y + 11, on ? Theme428.TEXT_PRIMARY : (hover ? Theme428.TEXT_SECONDARY : Theme428.TEXT_MUTED), false);
            }
            y += CLUSTER_H + CLUSTER_GAP;
        }
        c.disableScissor();
        Theme428.drawScrollbar(c, cx + cw - 4, lTop, lBot, listContentH(sel), lBot - lTop, listScroll, draggingScrollbar);
        return tooltip;
    }

    /** «Toda la zona»: cada tipo de bloque real con su cantidad y su parte del total. */
    private String renderComposition(GuiGraphicsExtractor c, Perimeter sel, int cx, int cw, int mx, int my) {
        int lTop = listTop(), lBot = listBottom();
        List<Map.Entry<String, Long>> rows = composition(sel);
        if (rows.isEmpty()) {
            String msg = sel.scanning ? "Contando…" : "Pulsa Update para ver de qué está hecha la zona.";
            c.centeredText(font, msg, cx + cw / 2, lTop + Math.max(6, (lBot - lTop) / 2 - 4), Theme428.TEXT_MUTED);
            return null;
        }
        String tooltip = null;
        long total = Math.max(1, rows.stream().mapToLong(Map.Entry::getValue).sum());
        int rowW = cw - 8;
        boolean inList = my >= lTop && my < lBot && mx >= cx && mx < cx + rowW;
        int pctW = font.width("100%");
        int numW = font.width("999.9K");
        c.enableScissor(cx, lTop, cx + cw, lBot);
        int y = lTop - (int) Math.round(listScroll);
        for (Map.Entry<String, Long> e : rows) {
            if (y + COMP_ROW_H >= lTop && y <= lBot) {
                String id = e.getKey();
                boolean inPalette = sel.palette.contains(id);
                boolean hover = inList && my >= y && my < y + COMP_ROW_H;
                if (hover) c.fill(cx, y, cx + rowW, y + COMP_ROW_H, Theme428.CARD_HOVER);
                c.item(PerimeterHudOverlay.iconForEntry(id), cx + 4, y + 1);
                int nameRight = cx + rowW - 8 - pctW - 10 - numW;
                String name = PerimeterHudOverlay.shortName(id) + (inPalette ? "  · en la paleta" : "");
                c.text(font, Theme428.ellipsize(font, name, nameRight - (cx + 26)), cx + 26, y + 5,
                    inPalette ? Theme428.TEXT_PRIMARY : Theme428.TEXT_SECONDARY, false);
                String num = compact(e.getValue());
                c.text(font, num, cx + rowW - 8 - pctW - 10 - font.width(num), y + 5, Theme428.TEXT_PRIMARY, false);
                double pct = e.getValue() * 100.0 / total;
                String pctTxt = pct >= 1 ? Math.round(pct) + "%" : (pct >= 0.1 ? String.format(java.util.Locale.ROOT, "%.1f%%", pct) : "<0.1%");
                c.text(font, pctTxt, cx + rowW - 4 - font.width(pctTxt), y + 5, Theme428.TEXT_MUTED, false);
                if (hover) {
                    tooltip = fmtLong(e.getValue()) + " bloques · " + (inPalette ? "ya está en la paleta" : "clic para añadirlo a la paleta y ver dónde está");
                }
            }
            y += COMP_ROW_H;
        }
        c.disableScissor();
        Theme428.drawScrollbar(c, cx + cw - 4, lTop, lBot, listContentH(sel), lBot - lTop, listScroll, draggingScrollbar);
        return tooltip;
    }

    /** Un chip de paleta: icono + nombre + ×. */
    private int chipWidth(String entry) {
        return 20 + font.width(Theme428.ellipsize(font, PerimeterHudOverlay.shortName(entry), 90)) + 14;
    }

    /** Posiciones de los chips visibles; el último puede ser "+N" (índice -1) si no caben todos. */
    private List<int[]> chipLayout(Perimeter sel, int cx, int cw) {
        List<int[]> out = new ArrayList<>();
        int x = cx, row = 0;
        int moreW = font.width("+999 más") + 12;
        for (int i = 0; i < sel.palette.size(); i++) {
            int w = chipWidth(sel.palette.get(i));
            boolean lastRow = row == CHIP_ROWS - 1;
            boolean restAfter = i < sel.palette.size() - 1;
            int limit = cx + cw - (lastRow && restAfter ? moreW + CHIP_GAP : 0);
            if (x + w > limit && x > cx) {
                if (lastRow) {
                    out.add(new int[]{-1, x, chipsTop() + row * (CHIP_H + CHIP_GAP), moreW, sel.palette.size() - i});
                    return out;
                }
                row++;
                x = cx;
            }
            out.add(new int[]{i, x, chipsTop() + row * (CHIP_H + CHIP_GAP), Math.min(w, cw), 0});
            x += w + CHIP_GAP;
        }
        return out;
    }

    private String renderChips(GuiGraphicsExtractor c, Perimeter sel, int cx, int cw, int mx, int my) {
        if (sel.palette.isEmpty()) {
            c.text(font, "Paleta vacía: pulsa «+ Bloque» o elige un preset.", cx, chipsTop() + 5, Theme428.TEXT_SECONDARY, false);
            return null;
        }
        String tooltip = null;
        for (int[] ch : chipLayout(sel, cx, cw)) {
            int x = ch[1], y = ch[2], w = ch[3];
            boolean hover = !presetMenuOpen && mx >= x && mx < x + w && my >= y && my < y + CHIP_H;
            Theme428.drawCard(c, x, y, w, CHIP_H, hover ? Theme428.CARD_HOVER : Theme428.CARD_BG, hover ? Theme428.BORDER_BRIGHT : Theme428.BORDER_SUBTLE);
            if (ch[0] < 0) {
                String more = "+" + ch[4] + " más";
                c.text(font, more, x + 6, y + 5, Theme428.TEXT_SECONDARY, false);
                if (hover) tooltip = "Ver toda la paleta";
                continue;
            }
            String entry = sel.palette.get(ch[0]);
            c.item(PerimeterHudOverlay.iconForEntry(entry), x + 2, y + 1);
            String name = Theme428.ellipsize(font, (entry.startsWith("#") ? "#" : "") + PerimeterHudOverlay.shortName(entry), 90);
            c.text(font, name, x + 20, y + 5, Theme428.TEXT_PRIMARY, false);
            c.text(font, "×", x + w - 10, y + 5, hover ? STALLED : Theme428.TEXT_MUTED, false);
            if (hover) tooltip = entry + " · clic para quitarlo";
        }
        return tooltip;
    }

    private int presetMenuW() {
        int w = presetBtn.getWidth();
        if (data.presets != null) {
            for (String name : data.presets.keySet()) {
                w = Math.max(w, font.width(Theme428.ellipsize(font, name, 160)) + 30);
            }
        }
        return w;
    }

    private String renderPresetMenu(GuiGraphicsExtractor c, int mx, int my) {
        if (data.presets == null || data.presets.isEmpty()) return null;
        int w = presetMenuW();
        int x = Math.min(presetBtn.getX(), contentX() + contentW() - w);
        int y = presetBtn.getY() + presetBtn.getHeight() + 2;
        int h = data.presets.size() * PRESET_ROW_H + 4;
        c.nextStratum();
        Theme428.drawCard(c, x, y, w, h, Theme428.HEADER_BG, Theme428.BORDER_BRIGHT);
        String tooltip = null;
        int ry = y + 2;
        for (Map.Entry<String, List<String>> e : data.presets.entrySet()) {
            String name = e.getKey();
            boolean hover = mx >= x && mx < x + w && my >= ry && my < ry + PRESET_ROW_H;
            boolean overDel = hover && mx >= x + w - 16;
            boolean active = name.equals(lastPresetName);
            if (hover) c.fill(x + 1, ry, x + w - 1, ry + PRESET_ROW_H, Theme428.CARD_HOVER);
            c.text(font, Theme428.ellipsize(font, (active ? "• " : "") + name, w - 26), x + 6, ry + 4,
                active ? Theme428.TEXT_PRIMARY : Theme428.TEXT_SECONDARY, false);
            c.text(font, "×", x + w - 11, ry + 4, overDel ? STALLED : Theme428.TEXT_MUTED, false);
            if (overDel) tooltip = "Borrar el preset «" + name + "»";
            else if (hover) tooltip = e.getValue().size() + " bloque(s) · clic para cargarlo en esta zona";
            ry += PRESET_ROW_H;
        }
        return tooltip;
    }

    private void renderMonitor(GuiGraphicsExtractor c, Perimeter sel, int cx, int cw, int mx, int my, float delta) {
        int c1Y = bodyTop();
        Theme428.drawCard(c, cx, c1Y, cw, 78, Theme428.CARD_BG, sel.weEnabled ? Theme428.BORDER_BRIGHT : Theme428.BORDER_SUBTLE);
        c.text(font, "Monitor de World Eater", cx + 10, c1Y + 8, Theme428.TEXT_PRIMARY);
        int stColor = weStatusColor(sel.weStatus);
        Theme428.drawBadge(c, font, cx + 10, c1Y + 22, formatWeStatus(sel.weStatus), Theme428.CARD_ALT_BG, stColor);
        String tntY = sel.weCurrentTntY == Integer.MIN_VALUE ? "--" : String.valueOf(sel.weCurrentTntY);
        c.text(font, Theme428.ellipsize(font, "TNT en Y " + tntY + " · objetivo Y ≤ " + sel.effectiveTargetLowY()
            + " · " + sel.weLoadedPct + "% cargado", cw - 20), cx + 10, c1Y + 41, Theme428.TEXT_SECONDARY, false);
        if (sel.weHint != null && !sel.weHint.isEmpty()) {
            c.text(font, Theme428.ellipsize(font, "Posible bloqueo: " + sel.weHint, cw - 20), cx + 10, c1Y + 58, AMBER, false);
        } else {
            c.text(font, Theme428.ellipsize(font, "La detección de atascos se pausa sola si la zona se descarga.", cw - 20),
                cx + 10, c1Y + 58, Theme428.TEXT_MUTED, false);
        }

        int c2Y = c1Y + 86;
        Theme428.drawCard(c, cx, c2Y, cw, 56, Theme428.CARD_BG, Theme428.BORDER_SUBTLE);
        c.text(font, "Bots (cuadrícula con el mínimo solape)", cx + 10, c2Y + 8, Theme428.TEXT_PRIMARY);
        int textW = spawnBotsBtn.getX() - cx - 18;
        c.text(font, Theme428.ellipsize(font, "Hacen falta " + sel.wePreviewBots + " · conectados " + sel.weActiveBots, textW),
            cx + 10, c2Y + 23, Theme428.TEXT_SECONDARY, false);
        c.text(font, Theme428.ellipsize(font, "Al reiniciar vuelven con reloadFakePlayers.", textW),
            cx + 10, c2Y + 37, Theme428.TEXT_MUTED, false);

        int c3Y = c2Y + 64;
        Theme428.drawCard(c, cx, c3Y, cw, 72, Theme428.CARD_BG, Theme428.BORDER_SUBTLE);
        c.text(font, "Avisos", cx + 10, c3Y + 8, Theme428.TEXT_PRIMARY);
        int fieldX = cx + cw - 120;
        c.text(font, "Capa baja (Y objetivo)", cx + 10, c3Y + 28, Theme428.TEXT_SECONDARY, false);
        if (targetYField != null) targetYField.renderBox(c, fieldX, c3Y + 23, 56, 18, mx, my, delta);
        c.text(font, "Atasco tras (s) sin explosiones", cx + 10, c3Y + 51, Theme428.TEXT_SECONDARY, false);
        if (stallSecField != null) stallSecField.renderBox(c, fieldX, c3Y + 46, 56, 18, mx, my, delta);
    }

    // ---------------------------------------------------------------- ratón y teclado

    @Override
    public boolean mouseClicked(MouseButtonEvent event428, boolean doubleClick428) {
        double mx = event428.x(), my = event428.y(); int button = MouseButtons428.classic(event428);
        if (button == 0 && isCloseButtonHit(mx, my)) {
            onClose();
            return true;
        }
        if (presetMenuOpen) {
            if (button == 0 && clickPresetMenu(mx, my)) return true;
            if (!presetBtn.isMouseOver(mx, my)) {
                presetMenuOpen = false;
                return true;
            }
        }
        if (super.mouseClicked(event428, doubleClick428)) return true;
        if (button != 0) return false;

        if (clickSidebar(mx, my)) return true;

        Perimeter sel = selectedPerimeter();
        if (sel == null || activeTab != TAB_ANALYSIS) return false;
        int cx = contentX();
        int cw = contentW();

        for (int[] ch : chipLayout(sel, cx, cw)) {
            if (mx >= ch[1] && mx < ch[1] + ch[3] && my >= ch[2] && my < ch[2] + CHIP_H) {
                if (ch[0] < 0) openPicker();
                else ClientPlayNetworking.send(new PerimeterActionPayload("remove_palette", sel.id, sel.palette.get(ch[0]), ""));
                return true;
            }
        }

        int lTop = listTop(), lBot = listBottom();
        if (maxListScroll(sel) > 0 && mx >= cx + cw - 7 && mx <= cx + cw + 2 && my >= lTop && my < lBot) {
            draggingScrollbar = true;
            updateListScroll(my);
            return true;
        }
        if (my >= lTop && my < lBot && mx >= cx && mx < cx + cw - 8) {
            return clickResult(sel, (int) (my - lTop + listScroll));
        }
        return false;
    }

    private boolean clickPresetMenu(double mx, double my) {
        Perimeter sel = selectedPerimeter();
        if (sel == null || data.presets == null) return false;
        int w = presetMenuW();
        int x = Math.min(presetBtn.getX(), contentX() + contentW() - w);
        int y = presetBtn.getY() + presetBtn.getHeight() + 2 + 2;
        if (mx < x || mx >= x + w || my < y) return false;
        int idx = (int) ((my - y) / PRESET_ROW_H);
        if (idx < 0 || idx >= data.presets.size()) return false;
        String name = new ArrayList<>(data.presets.keySet()).get(idx);
        if (mx >= x + w - 16) {
            if (name.equals(lastPresetName)) lastPresetName = "";
            ClientPlayNetworking.send(new PerimeterActionPayload("delete_preset", sel.id, name, ""));
        } else {
            lastPresetName = name;
            ClientPlayNetworking.send(new PerimeterActionPayload("apply_preset", sel.id, name, ""));
            presetMenuOpen = false;
        }
        return true;
    }

    private boolean clickSidebar(double mx, double my) {
        int top = sidebarTop(), bot = sidebarBottom();
        int x = panelX + 6;
        int w = SIDEBAR_W - 12;
        if (mx < x || mx >= x + w || my < top || my >= bot) return false;
        int rel = (int) (my - top + sidebarScroll);
        List<Perimeter> list = perimeters();
        int stride = ZONE_H + ZONE_GAP;
        int idx = rel / stride;
        if (idx < list.size()) {
            if (rel % stride >= ZONE_H) return true;
            Perimeter p = list.get(idx);
            if (canDelete && mx >= x + w - 18) {
                ClientPlayNetworking.send(new PerimeterActionPayload("delete", p.id, "", ""));
                return true;
            }
            selectZone(p);
            return true;
        }
        int ny = list.size() * stride;
        if (rel >= ny && rel < ny + NEW_ZONE_H) {
            openNewZoneChat();
            return true;
        }
        return false;
    }

    private boolean clickResult(Perimeter sel, int relY) {
        if (zoneView) {
            List<Map.Entry<String, Long>> rows = composition(sel);
            int idx = relY / COMP_ROW_H;
            if (relY < 0 || idx >= rows.size()) return false;
            String id = rows.get(idx).getKey();
            if (!sel.palette.contains(id)) ClientPlayNetworking.send(new PerimeterActionPayload("add_palette", sel.id, id, ""));
            return true;
        }
        List<BlockCluster> clusters = sortedClusters(sel);
        if (clusters.isEmpty()) return false;
        List<Map.Entry<String, Integer>> totals = blockTotals(sel);
        if (relY < totals.size() * BLOCK_ROW_H) {
            String block = totals.get(relY / BLOCK_ROW_H).getKey();
            List<BlockCluster> ofBlock = clusters.stream().filter(cl -> block.equals(cl.blockId)).toList();
            boolean allOn = ofBlock.stream().allMatch(PerimeterGuide::isSelected);
            for (BlockCluster cl : ofBlock) {
                if (PerimeterGuide.isSelected(cl) == allOn) PerimeterGuide.toggle(cl);
            }
            return true;
        }
        int rel = relY - summaryH(sel, totals.size());
        if (rel < 0) return false;
        int stride = CLUSTER_H + CLUSTER_GAP;
        int idx = rel / stride;
        if (idx < clusters.size() && rel % stride < CLUSTER_H) {
            PerimeterGuide.toggle(clusters.get(idx));
            return true;
        }
        return false;
    }

    @Override
    public boolean keyPressed(KeyEvent event428) {
        int keyCode = event428.key(), scanCode = event428.keycode(), modifiers = event428.modifiers();
        if (presetMenuOpen && keyCode == InputConstants.KEY_ESCAPE) {
            presetMenuOpen = false;
            return true;
        }
        if (savingPreset && (keyCode == InputConstants.KEY_RETURN || keyCode == InputConstants.KEY_NUMPADENTER)) {
            submitSavePreset();
            return true;
        }
        if (savingPreset && keyCode == InputConstants.KEY_ESCAPE) {
            savingPreset = false;
            init();
            return true;
        }
        if (editingBounds && keyCode == InputConstants.KEY_ESCAPE) {
            editingBounds = false;
            init();
            return true;
        }
        if (editingBounds && (keyCode == InputConstants.KEY_RETURN || keyCode == InputConstants.KEY_NUMPADENTER)) {
            submitBounds();
            return true;
        }
        if (activeTab == TAB_MONITOR && (keyCode == InputConstants.KEY_RETURN || keyCode == InputConstants.KEY_NUMPADENTER)
                && ((targetYField != null && targetYField.isFocused())
                    || (stallSecField != null && stallSecField.isFocused()))) {
            submitWeConfig();
            return true;
        }
        return super.keyPressed(event428);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double h, double v) {
        if (v == 0) return super.mouseScrolled(mx, my, h, v);
        if (presetMenuOpen) return true;
        if (mx >= panelX && mx < panelX + SIDEBAR_W && my >= sidebarTop() && my < sidebarBottom()) {
            targetSidebarScroll = Math.max(0, Math.min(maxSidebarScroll(), targetSidebarScroll - v * 24));
            return true;
        }
        Perimeter sel = selectedPerimeter();
        if (activeTab == TAB_ANALYSIS && sel != null && mx >= contentX() && mx < panelX + panelW && my >= listTop() && my < listBottom()) {
            targetListScroll = Math.max(0, Math.min(maxListScroll(sel), targetListScroll - v * 28));
            return true;
        }
        return super.mouseScrolled(mx, my, h, v);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event428, double dx, double dy) {
        double mx = event428.x(), my = event428.y(); int button = MouseButtons428.classic(event428);
        if (draggingScrollbar && button == 0) {
            updateListScroll(my);
            return true;
        }
        return super.mouseDragged(event428, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event428) {
        double mx = event428.x(), my = event428.y(); int button = MouseButtons428.classic(event428);
        if (button == 0 && draggingScrollbar) {
            draggingScrollbar = false;
            return true;
        }
        return super.mouseReleased(event428);
    }

    private void updateListScroll(double my) {
        Perimeter sel = selectedPerimeter();
        int max = maxListScroll(sel);
        if (sel == null || max == 0) return;
        int top = listTop();
        int viewH = listBottom() - top;
        int totalH = listContentH(sel);
        int barH = Math.max(22, viewH * viewH / Math.max(1, totalH));
        double frac = (my - top - barH / 2.0) / Math.max(1.0, viewH - barH);
        targetListScroll = Math.max(0, Math.min(1, frac)) * max;
        listScroll = targetListScroll;
    }

    private static DataSnapshot decode(String json) {
        try {
            DataSnapshot s = GSON.fromJson(json, DataSnapshot.class);
            if (s != null) {
                if (s.perimeters == null) s.perimeters = new ArrayList<>();
                if (s.presets == null) s.presets = Map.of();
                return s;
            }
        } catch (Exception ignored) {}
        return new DataSnapshot();
    }
}
