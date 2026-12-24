package smp.carpet428.client;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import com.mojang.blaze3d.platform.InputConstants;
import smp.carpet428.client.ui.Theme428;
import smp.carpet428.client.ui.UiButton;
import smp.carpet428.client.ui.UiScreen;
import smp.carpet428.client.ui.UiTextField;
import smp.carpet428.motd.MotdMarkup;
import smp.carpet428.network.AreaContourPreviewPayload;
import smp.carpet428.network.ScreenOpenRequestPayload;
import smp.carpet428.network.StatsNetworking.CreateObjectiveRequest;
import smp.carpet428.network.StatsNetworking.DeleteScoreEntryRequest;
import smp.carpet428.network.StatsNetworking.EditObjectiveRequest;
import smp.carpet428.network.StatsNetworking.PlayerDetailSnapshot;
import smp.carpet428.network.StatsNetworking.PlayerStatSnapshot;
import smp.carpet428.network.StatsNetworking.ScanContourRequest;
import smp.carpet428.network.StatsNetworking.ScoreboardEntrySnapshot;
import smp.carpet428.network.StatsNetworking.ScoreboardObjectiveSnapshot;
import smp.carpet428.network.StatsNetworking;
import smp.carpet428.network.StatsNetworking.SetScoreRequest;
import smp.carpet428.network.StatsNetworking.StatsSnapshot;
import smp.carpet428.network.StatsRegistryActionPayload;
import smp.carpet428.stats.GeneratedObjectives;
import smp.carpet428.stats.LegacyObjectiveConversion;

/**
 * Stats · Scoreboards: lista de objetivos a la izquierda (fijados arriba), entradas del objetivo elegido
 * a la derecha y el formulario de crear/editar. El registro de jugadores está en {@link RegistryScreen}.
 */
public final class StatsScreen extends UiScreen {
    private static final Gson GSON = new Gson();
    private static final Type SCORE_ENTRY_LIST_TYPE = new TypeToken<List<ScoreboardEntrySnapshot>>() {}.getType();
    private static final int SIDEBAR_W = 160;
    private static final int SIDE_HEADER_H = 16;
    private static final int SIDE_ROW_H = 18;
    private static final int ROW_H = 20;
    private static final int ROW_STRIDE = 22;
    private static final int VALUE_COL_W = 48;
    private static final int POPUP_ROW_H = 16;
    private static final int RANK_GOLD = 0xFFE8C07A;
    private static final int DANGER = 0xFFE56B6B;
    private static final long STATUS_MS = 6000L;
    private static final long ARM_MS = 5000L;

    private enum SbPanelMode {
        VIEW,
        CREATE,
        EDIT
    }

    private enum ScoreFilter {
        ALL("Todos"),
        HUMAN("Humanos"),
        BOT("Bots"),
        BOTH("Ambos"),
        UNKNOWN("Sin clasificar");

        final String label;

        ScoreFilter(String label) {
            this.label = label;
        }
    }

    private enum ScoreSort {
        SCORE_DESC("Valor ↓"),
        SCORE_ASC("Valor ↑"),
        NAME("Nombre"),
        TYPE("Tipo");

        final String label;

        ScoreSort(String label) {
            this.label = label;
        }

        ScoreSort next() {
            ScoreSort[] vals = values();
            return vals[(ordinal() + 1) % vals.length];
        }
    }

    /** Fila de la barra lateral: cabecera de grupo (header != null) u objetivo. */
    private record SideRow(String header, ScoreboardObjectiveSnapshot obj, boolean pinned) {
        int height() {
            return header != null ? SIDE_HEADER_H : SIDE_ROW_H;
        }
    }

    private record PopupItem(String label, int color, Runnable action) {}

    private String lastJson = "{}";
    /** Vista por jugador: la barra lateral lista jugadores y el panel muestra sus puntuaciones. */
    private boolean playerMode;
    private List<ScoreboardEntrySnapshot> scorePlayers = List.of();
    private boolean playersLoaded;
    private String selectedPlayer;
    private String loadedPlayer;
    private List<ScoreboardEntrySnapshot> playerScores = List.of();
    /** Estadísticas del jugador (las mismas que el detalle de Registro), por categoría. */
    private static final String SCORES_CAT = "scores";
    private String playerCategory = "custom";
    private String playerDetailUuid;
    private PlayerDetailSnapshot playerDetail;
    private final Map<String, List<PlayerStatSnapshot>> playerStatsByCat = new HashMap<>();
    private record ChipHit(String cat, int x1, int x2) {}
    private final List<ChipHit> chipHits = new ArrayList<>();
    private record NameHit(String owner, int x1, int y1, int x2, int y2) {}
    private final List<NameHit> nameHits = new ArrayList<>();
    private static final java.util.regex.Pattern PLAYER_NAME = java.util.regex.Pattern.compile("[A-Za-z0-9_]{1,16}");
    private List<ScoreboardObjectiveSnapshot> scoreboards = List.of();
    private String selectedObjectiveName;
    private String loadedObjectiveName;
    private List<ScoreboardEntrySnapshot> selectedObjectiveEntries = List.of();
    private ScoreFilter activeScoreFilter = ScoreFilter.ALL;
    private ScoreSort activeScoreSort = ScoreSort.SCORE_DESC;
    private double sbSidebarScroll, targetSbSidebarScroll;
    private boolean draggingSbSidebarScrollbar;
    private double listScroll, targetListScroll;
    private boolean draggingScrollbar;
    private boolean showGeneratedObjectives;
    private String editingScoreOwner;
    private UiTextField inlineScoreField;
    private int inlineBoxX = -1, inlineBoxY = -1;
    private String armedDeleteScoreOwner;
    private long armedDeleteScoreUntilMs;
    private SbPanelMode sbPanelMode = SbPanelMode.VIEW;
    private String editingObjectiveName = "";
    private String editingObjectiveCriterion = "dummy";
    private boolean formFillFromStats;
    private final Set<String> formSlots = new LinkedHashSet<>();
    private boolean formTotalEnabled;
    private boolean formTotalHumans = true;
    private boolean formTotalBots;
    private boolean formTotalUnknown;
    private String formAreaMode = "NONE";
    private String formAreaDimension = "minecraft:overworld";
    private int formAreaPreviewCols;
    private int formAreaPreviewSize;
    private String formAreaPreviewGrid = "";
    private String formAreaBlockId = "";
    private int criterionSugScroll;
    private boolean draggingCriterionScrollbar;

    private String statusMessage = "";
    private boolean statusError;
    private String shownStatus = "";
    private long statusUntil;

    private List<PopupItem> popupItems;
    private int popupX, popupY, popupW;

    private UiButton registryButton;
    private UiTextField objectiveSearchField;
    private UiButton sbCreateButton;
    private UiButton editButton;
    private UiButton moreButton;
    private UiTextField scoreSearchField;
    private UiButton scoreSortButton;
    private UiButton scoreRefreshButton;
    private UiButton pinButton;
    private UiTextField sbNameField;
    private UiTextField sbDisplayField;
    private UiTextField sbCriterionField;
    private UiTextField sbAliasField;
    private UiTextField areaX1Field;
    private UiTextField areaZ1Field;
    private UiTextField areaX2Field;
    private UiTextField areaZ2Field;
    private UiTextField areaSeedXField;
    private UiTextField areaSeedYField;
    private UiTextField areaSeedZField;
    private UiButton sbSaveButton;
    private UiButton sbCancelButton;

    public StatsScreen(String json) {
        super(Component.literal("Stats"));
        applySnapshot(json);
        requestSelectedObjectiveDetail();
    }

    public void replaceData(String json, String status, boolean error) {
        applySnapshot(json);
        if (status != null && !status.isEmpty()) {
            this.statusMessage = status;
            this.statusError = error;
        }
        if (selectedObjectiveName != null && !selectedObjectiveName.equals(loadedObjectiveName)) {
            requestSelectedObjectiveDetail();
        }
    }

    private void applySnapshot(String json) {
        try {
            StatsSnapshot snap = GSON.fromJson(json, StatsSnapshot.class);
            if (snap == null) return;
            this.lastJson = json;
            this.scoreboards = snap.scoreboards != null ? snap.scoreboards : List.of();
            List<ScoreboardObjectiveSnapshot> visibleObjectives = filteredObjectives();
            if (visibleObjectives.isEmpty()) {
                this.selectedObjectiveName = null;
                this.loadedObjectiveName = null;
                this.selectedObjectiveEntries = List.of();
            } else if (this.selectedObjectiveName == null
                || visibleObjectives.stream().noneMatch(o -> o.name.equals(this.selectedObjectiveName))) {
                this.selectedObjectiveName = sideRows().stream()
                    .filter(r -> r.obj() != null).map(r -> r.obj().name).findFirst()
                    .orElse(visibleObjectives.get(0).name);
                this.loadedObjectiveName = null;
                this.selectedObjectiveEntries = List.of();
            }
        } catch (Exception ignored) {
        }
    }

    /** Sin OP la pantalla es solo de consulta: el servidor rechaza cualquier cambio, así que no se ofrecen. */
    private static boolean canEdit() {
        return DockOverlay428.state().isOp;
    }

    private void openRegistry() {
        if (minecraft == null) return;
        minecraft.gui.setScreen(new RegistryScreen(lastJson));
        ClientPlayNetworking.send(new ScreenOpenRequestPayload("registry"));
    }

    // ------------------------------------------------------------------ layout

    private int bodyTop() {
        return panelY + 44;
    }

    private int footerY() {
        return panelY + panelH - 32;
    }

    private int contentX() {
        return panelX + SIDEBAR_W + 10;
    }

    private int contentW() {
        return panelW - SIDEBAR_W - 22;
    }

    private int sideTop() {
        return bodyTop() + 54;
    }

    private int sideBottom() {
        return footerY() - (!playerMode && generatedCount() > 0 ? 22 : 4);
    }

    private int listTop() {
        return playerMode ? bodyTop() + 62 : bodyTop() + 82;
    }

    private int toggleY() {
        return bodyTop() + 32;
    }

    private List<ScoreboardEntrySnapshot> filteredPlayers() {
        String q = objectiveSearchField != null ? objectiveSearchField.getValue().trim().toLowerCase(Locale.ROOT) : "";
        if (q.isEmpty()) return scorePlayers;
        List<ScoreboardEntrySnapshot> out = new ArrayList<>();
        for (ScoreboardEntrySnapshot p : scorePlayers) {
            if (p.owner != null && p.owner.toLowerCase(Locale.ROOT).contains(q)) out.add(p);
        }
        return out;
    }

    private static boolean looksLikePlayer(String owner) {
        return owner != null && PLAYER_NAME.matcher(owner).matches();
    }

    private int listBottom() {
        return footerY() - 6;
    }

    private int rowW() {
        return contentW() - 6;
    }

    private int valueRight() {
        return contentX() + rowW() - 22;
    }

    private int generatedCount() {
        int n = 0;
        for (ScoreboardObjectiveSnapshot o : scoreboards) {
            if (o != null && GeneratedObjectives.isGenerated(o.name)) n++;
        }
        return n;
    }

    private static boolean inSidebarSlot(ScoreboardObjectiveSnapshot o) {
        return o != null && o.slots != null && o.slots.contains("SIDEBAR");
    }

    private List<SideRow> sideRows() {
        List<ScoreboardObjectiveSnapshot> objs = filteredObjectives();
        List<ScoreboardObjectiveSnapshot> pinned = new ArrayList<>();
        List<ScoreboardObjectiveSnapshot> rest = new ArrayList<>();
        for (ScoreboardObjectiveSnapshot o : objs) {
            if (o.slots != null && !o.slots.isEmpty()) pinned.add(o);
            else rest.add(o);
        }
        List<SideRow> rows = new ArrayList<>();
        if (!pinned.isEmpty()) {
            rows.add(new SideRow("FIJADOS", null, false));
            for (ScoreboardObjectiveSnapshot o : pinned) rows.add(new SideRow(null, o, true));
        }
        if (!rest.isEmpty()) {
            rows.add(new SideRow((pinned.isEmpty() ? "TODOS (" : "RESTO (") + rest.size() + ")", null, false));
            for (ScoreboardObjectiveSnapshot o : rest) rows.add(new SideRow(null, o, false));
        }
        return rows;
    }

    private static int sideContentH(List<SideRow> rows) {
        int h = 0;
        for (SideRow r : rows) h += r.height();
        return h;
    }

    private int maxSideScroll() {
        int h = playerMode ? filteredPlayers().size() * SIDE_ROW_H : sideContentH(sideRows());
        return Math.max(0, h - (sideBottom() - sideTop()));
    }

    private int maxListScroll() {
        if (playerMode) {
            if (selectedPlayer == null) return 0;
            if (!SCORES_CAT.equals(playerCategory)) {
                int rows = playerStatsByCat.getOrDefault(playerCategory, List.of()).size();
                return Math.max(0, rows * ROW_STRIDE - ROW_STRIDE + ROW_H - (listBottom() - listTop()));
            }
            if (!selectedPlayer.equals(loadedPlayer)) return 0;
            int rows = playerScores.size();
            return Math.max(0, rows * ROW_STRIDE - ROW_STRIDE + ROW_H - (listBottom() - listTop()));
        }
        ScoreboardObjectiveSnapshot sel = selectedObjectiveSnapshot();
        if (sel == null || !sel.name.equals(loadedObjectiveName)) return 0;
        int rows = filteredScoreEntries(sel).size() + (hasTotalRow(sel) ? 1 : 0);
        return Math.max(0, rows * ROW_STRIDE - ROW_STRIDE + ROW_H - (listBottom() - listTop()));
    }

    private static String slotLabel(String slot) {
        return switch (slot) {
            case "SIDEBAR" -> "sidebar";
            case "LIST" -> "tab";
            case "BELOW_NAME" -> "nombre";
            default -> slot.toLowerCase(Locale.ROOT);
        };
    }

    private static String abbrev(long v) {
        long a = Math.abs(v);
        if (a < 1000L) return String.valueOf(v);
        String[] units = {"k", "M", "B", "T"};
        double d = v;
        int u = -1;
        while (Math.abs(d) >= 1000.0 && u < units.length - 1) {
            d /= 1000.0;
            u++;
        }
        String s = Math.abs(d) >= 100 ? String.format(Locale.US, "%.0f", d) : String.format(Locale.US, "%.1f", d);
        if (s.endsWith(".0")) s = s.substring(0, s.length() - 2);
        return s + units[u];
    }

    private static String exact(long v) {
        return String.format(Locale.US, "%,d", v);
    }

    private static Component displayText(ScoreboardObjectiveSnapshot o) {
        if (o.displayNameMarkup != null && !o.displayNameMarkup.isEmpty()) return MotdMarkup.parse(o.displayNameMarkup);
        return Component.literal(o.displayName != null && !o.displayName.isEmpty() ? o.displayName : o.name);
    }

    private static int badgeBg(String badge) {
        return switch (badge) {
            case "HUMAN" -> 0xFF1A281E;
            case "BOT" -> 0xFF18222C;
            case "AMBOS" -> Theme428.BRAND_BG;
            default -> 0xFF1A1A20;
        };
    }

    private static int badgeFg(String badge) {
        return switch (badge) {
            case "HUMAN" -> 0xFF9DF0B4;
            case "BOT" -> 0xFF9CD0FF;
            case "AMBOS" -> Theme428.BRAND;
            default -> Theme428.TEXT_SECONDARY;
        };
    }

    // ------------------------------------------------------------------ init

    @Override
    protected void init() {
        String prevScoreQuery = scoreSearchField != null ? scoreSearchField.getValue() : "";
        String prevObjQuery = objectiveSearchField != null ? objectiveSearchField.getValue() : "";
        String prevInline = inlineScoreField != null ? inlineScoreField.getValue() : "";
        String prevSbName = sbNameField != null ? sbNameField.getValue() : "";
        String prevSbDisplay = sbDisplayField != null ? sbDisplayField.getValue() : "";
        String prevSbCriterion = sbCriterionField != null ? sbCriterionField.getValue() : "";
        String prevSbAlias = sbAliasField != null ? sbAliasField.getValue() : "";
        String prevAreaX1 = areaX1Field != null ? areaX1Field.getValue() : "0";
        String prevAreaZ1 = areaZ1Field != null ? areaZ1Field.getValue() : "0";
        String prevAreaX2 = areaX2Field != null ? areaX2Field.getValue() : "0";
        String prevAreaZ2 = areaZ2Field != null ? areaZ2Field.getValue() : "0";
        String prevSeedX = areaSeedXField != null ? areaSeedXField.getValue() : "";
        String prevSeedY = areaSeedYField != null ? areaSeedYField.getValue() : "";
        String prevSeedZ = areaSeedZField != null ? areaSeedZField.getValue() : "";
        clearWidgets();
        computeStandardPanel();
        popupItems = null;

        int contentTop = bodyTop();
        int fy = footerY();
        int contentX = contentX();
        int contentW = contentW();
        inlineScoreField = null;
        scoreSearchField = null;
        scoreSortButton = null;
        editButton = null;
        moreButton = null;
        sbNameField = null;
        sbDisplayField = null;
        sbCriterionField = null;
        sbAliasField = null;
        areaX1Field = null;
        areaZ1Field = null;
        areaX2Field = null;
        areaZ2Field = null;
        areaSeedXField = null;
        areaSeedYField = null;
        areaSeedZField = null;
        sbSaveButton = null;
        sbCancelButton = null;

        int regW = font.width("Registro") + 20;
        registryButton = null;
        if (canEdit()) {
            registryButton = UiButton.secondary(panelX + panelW - 34 - regW, panelY + 12, regW, 20, "Registro", b -> openRegistry());
            addRenderableWidget(registryButton);
        }

        objectiveSearchField = new UiTextField(font, panelX + 8, contentTop + 8, playerMode ? SIDEBAR_W - 16 : SIDEBAR_W - 38, 18, playerMode ? "Jugador…" : "Objetivo…");
        objectiveSearchField.setMaxLength(64);
        objectiveSearchField.setValue(prevObjQuery);
        objectiveSearchField.setResponder(s -> {
            targetSbSidebarScroll = 0;
            sbSidebarScroll = 0;
        });
        addWidget(objectiveSearchField);

        sbCreateButton = null;
        if (canEdit()) {
            sbCreateButton = UiButton.primary(panelX + SIDEBAR_W - 26, contentTop + 8, 18, 18, "+", b -> openCreateObjectiveForm());
            addRenderableWidget(sbCreateButton);
        }

        scoreRefreshButton = UiButton.secondary(panelX + panelW - 14 - 80, fy + 6, 80, 20, "Refrescar", b -> {
            statusMessage = "Actualizando scoreboards…";
            statusError = false;
            loadedObjectiveName = null;
            ClientPlayNetworking.send(new StatsRegistryActionPayload("refresh_scoreboards", "", ""));
            if (playerMode) {
                ClientPlayNetworking.send(new StatsRegistryActionPayload("list_score_players", "", ""));
                if (selectedPlayer != null) {
                    ClientPlayNetworking.send(new StatsRegistryActionPayload("select_score_player", "", selectedPlayer));
                    playerDetailUuid = null;
                    requestPlayerDetailIfNeeded();
                }
            }
        });
        addRenderableWidget(scoreRefreshButton);

        int pinW = font.width("Mostrar en sidebar") + 20;
        pinButton = UiButton.secondary(panelX + panelW - 14 - 80 - 6 - pinW, fy + 6, pinW, 20, "Mostrar en sidebar", b -> {
            ScoreboardObjectiveSnapshot sel = selectedObjectiveSnapshot();
            if (sel != null) toggleSidebarSlot(sel);
        });
        addRenderableWidget(pinButton);

        if (sbPanelMode == SbPanelMode.VIEW) {
            inlineScoreField = new UiTextField(font, 0, 0, 64, 18, "Valor");
            inlineScoreField.setMaxLength(16);
            inlineScoreField.setValue(prevInline);
            inlineScoreField.setVisible(editingScoreOwner != null);
            addWidget(inlineScoreField);

            int moreW = 22;
            moreButton = UiButton.secondary(contentX + contentW - moreW, contentTop + 8, moreW, 20, "···", b -> openMorePopup());
            addRenderableWidget(moreButton);
            int editW = font.width("Editar") + 20;
            editButton = UiButton.secondary(contentX + contentW - moreW - 4 - editW, contentTop + 8, editW, 20, "Editar", b -> {
                ScoreboardObjectiveSnapshot sel = selectedObjectiveSnapshot();
                if (sel != null) openEditObjectiveForm(sel);
            });
            addRenderableWidget(editButton);

            int sortW = 110;
            int searchW = Math.max(100, contentW - sortW - 6);
            scoreSearchField = new UiTextField(font, contentX, contentTop + 34, searchW, 20, "Entrada…");
            scoreSearchField.setMaxLength(80);
            scoreSearchField.setValue(prevScoreQuery);
            scoreSearchField.setResponder(s -> {
                targetListScroll = 0;
                listScroll = 0;
            });
            addWidget(scoreSearchField);

            scoreSortButton = UiButton.secondary(contentX + searchW + 6, contentTop + 34, sortW, 20, "Orden: " + activeScoreSort.label, b -> {
                activeScoreSort = activeScoreSort.next();
                b.setLabel("Orden: " + activeScoreSort.label);
                targetListScroll = 0;
                listScroll = 0;
            });
            addRenderableWidget(scoreSortButton);
        } else {
            int dispLabelY = formDisplayLabelY(contentTop);
            sbNameField = new UiTextField(font, contentX, contentTop + 35, contentW, 18, "ej: dig_diamantes");
            sbNameField.setMaxLength(128);
            sbNameField.setValue(prevSbName);
            addWidget(sbNameField);

            sbCriterionField = new UiTextField(font, contentX, contentTop + 69, contentW, 18, "vacío = dummy");
            sbCriterionField.setMaxLength(128);
            sbCriterionField.setValue(prevSbCriterion);
            sbCriterionField.setResponder(s -> criterionSugScroll = 0);
            addWidget(sbCriterionField);

            sbDisplayField = new UiTextField(font, contentX, dispLabelY + 11, contentW, 18, "Ej: \\gold\\boldMi Scoreboard (vacío = ID)");
            sbDisplayField.setMaxLength(128);
            sbDisplayField.setValue(prevSbDisplay);
            addWidget(sbDisplayField);

            int aliasY = dispLabelY + 60;
            sbAliasField = new UiTextField(font, contentX, aliasY, 150, 18, "ej: gold (vacío = sin atajo)");
            sbAliasField.setMaxLength(32);
            sbAliasField.setValue(prevSbAlias);
            addWidget(sbAliasField);

            if ("RECTANGLE".equals(formAreaMode)) {
                int rectY = contentTop + 278;
                areaX1Field = areaField(contentX + 16, rectY, 54, "X1", prevAreaX1);
                areaZ1Field = areaField(contentX + 88, rectY, 54, "Z1", prevAreaZ1);
                int x2Start = contentX + 196;
                areaX2Field = areaField(x2Start + 16, rectY, 54, "X2", prevAreaX2);
                areaZ2Field = areaField(x2Start + 88, rectY, 54, "Z2", prevAreaZ2);
            } else if ("CUSTOM".equals(formAreaMode)) {
                int seedY = contentTop + 254;
                areaSeedXField = areaField(contentX + 12, seedY, 56, "X", prevSeedX);
                areaSeedYField = areaField(contentX + 82, seedY, 48, "Y", prevSeedY);
                areaSeedYField.setMaxLength(6);
                areaSeedZField = areaField(contentX + 144, seedY, 56, "Z", prevSeedZ);
            }

            sbSaveButton = UiButton.primary(panelX + panelW - 14 - 80 - 6 - 80, fy + 6, 80, 20,
                sbPanelMode == SbPanelMode.CREATE ? "Crear" : "Guardar", b -> submitScoreboardForm());
            sbCancelButton = UiButton.secondary(panelX + panelW - 14 - 80, fy + 6, 80, 20, "Cancelar", b -> {
                sbPanelMode = SbPanelMode.VIEW;
                init();
            });
            addRenderableWidget(sbSaveButton);
            addRenderableWidget(sbCancelButton);
        }
        updateButtons();
    }

    private UiTextField areaField(int x, int y, int w, String placeholder, String text) {
        UiTextField f = new UiTextField(font, x, y, w, 18, placeholder);
        f.setMaxLength(10);
        f.setValue(text);
        addWidget(f);
        return f;
    }

    /** Visibilidad de los botones según el modo y el objetivo elegido (nada en gris: lo que no aplica se oculta). */
    private void updateButtons() {
        ScoreboardObjectiveSnapshot sel = playerMode ? null : selectedObjectiveSnapshot();
        boolean view = sbPanelMode == SbPanelMode.VIEW;
        boolean edit = canEdit();
        if (moreButton != null) moreButton.setVisible(edit && view && !playerMode && generatedCount() > 0);
        if (sbCreateButton != null) sbCreateButton.setVisible(!playerMode);
        if (editButton != null) {
            editButton.setVisible(edit && view && sel != null);
            int right = contentX() + contentW();
            editButton.setX((moreButton != null && moreButton.isVisible() ? moreButton.getX() - 4 : right) - editButton.getWidth());
        }
        if (scoreSearchField != null) scoreSearchField.setVisible(view && sel != null);
        if (scoreSortButton != null) scoreSortButton.setVisible(view && sel != null);
        if (scoreRefreshButton != null) scoreRefreshButton.setVisible(view);
        if (pinButton != null) pinButton.setVisible(edit && view && sel != null && !inSidebarSlot(sel));
    }

    // ------------------------------------------------------------------ acciones

    private void selectObjective(String name) {
        if (name == null) return;
        boolean changed = !name.equals(selectedObjectiveName);
        if (sbPanelMode != SbPanelMode.VIEW) {
            sbPanelMode = SbPanelMode.VIEW;
            selectedObjectiveName = name;
            init();
        }
        if (!changed && name.equals(loadedObjectiveName)) return;
        selectedObjectiveName = name;
        loadedObjectiveName = null;
        selectedObjectiveEntries = List.of();
        clearInlineScoreEdit();
        armedDeleteScoreOwner = null;
        activeScoreFilter = ScoreFilter.ALL;
        listScroll = targetListScroll = 0;
        requestSelectedObjectiveDetail();
    }

    /** Pone o quita el objetivo de la sidebar reenviando su configuración actual con el slot cambiado. */
    private void toggleSidebarSlot(ScoreboardObjectiveSnapshot obj) {
        EditObjectiveRequest req = new EditObjectiveRequest();
        req.originalName = obj.name;
        req.name = obj.name;
        req.criterion = obj.criterion != null ? obj.criterion : "dummy";
        req.displayName = obj.displayNameMarkup != null && !obj.displayNameMarkup.isEmpty()
            ? obj.displayNameMarkup
            : (obj.displayName != null ? obj.displayName : "");
        List<String> slots = new ArrayList<>(obj.slots != null ? obj.slots : List.of());
        boolean wasOn = slots.remove("SIDEBAR");
        if (!wasOn) slots.add("SIDEBAR");
        req.slots = slots;
        req.chatAlias = obj.chatAlias != null ? obj.chatAlias : "";
        req.totalEnabled = obj.totalEnabled;
        req.totalHumans = obj.totalHumans;
        req.totalBots = obj.totalBots;
        req.totalUnknown = obj.totalUnknown;
        req.areaMode = obj.areaMode != null ? obj.areaMode : "NONE";
        req.areaDimension = obj.areaDimension != null && !obj.areaDimension.isEmpty() ? obj.areaDimension : "minecraft:overworld";
        req.areaX1 = obj.areaX1;
        req.areaZ1 = obj.areaZ1;
        req.areaX2 = obj.areaX2;
        req.areaZ2 = obj.areaZ2;
        statusMessage = wasOn ? "Quitando '" + obj.name + "' de la sidebar…" : "Mostrando '" + obj.name + "' en la sidebar…";
        statusError = false;
        ClientPlayNetworking.send(new StatsRegistryActionPayload("edit_objective", "", GSON.toJson(req)));
    }

    private void openPopup(int x, int y, List<PopupItem> items) {
        int w = 120;
        for (PopupItem it : items) w = Math.max(w, font.width(it.label()) + 20);
        popupW = w;
        popupX = Math.max(panelX + 4, Math.min(x, panelX + panelW - w - 4));
        popupY = Math.max(panelY + 4, Math.min(y, panelY + panelH - items.size() * POPUP_ROW_H - 8));
        popupItems = items;
    }

    private void openObjectiveMenu(ScoreboardObjectiveSnapshot obj, int x, int y, boolean confirmDelete) {
        List<PopupItem> items = new ArrayList<>();
        items.add(new PopupItem("Editar", Theme428.TEXT_PRIMARY, () -> {
            selectObjective(obj.name);
            openEditObjectiveForm(obj);
        }));
        items.add(new PopupItem(inSidebarSlot(obj) ? "Quitar de sidebar" : "Mostrar en sidebar", Theme428.TEXT_PRIMARY,
            () -> toggleSidebarSlot(obj)));
        if (confirmDelete) {
            items.add(new PopupItem("Confirmar: borrar '" + obj.name + "'", DANGER, () -> {
                statusMessage = "Borrando '" + obj.name + "'…";
                statusError = false;
                ClientPlayNetworking.send(new StatsRegistryActionPayload("delete_objective", "", obj.name));
            }));
        } else {
            items.add(new PopupItem("Borrar…", DANGER, () -> openObjectiveMenu(obj, popupX, popupY, true)));
        }
        openPopup(x, y, items);
    }

    private void openMorePopup() {
        openMorePopup(false);
    }

    private void openMorePopup(boolean confirm) {
        if (moreButton == null) return;
        int n = generatedCount();
        List<PopupItem> items = new ArrayList<>();
        if (confirm) {
            items.add(new PopupItem("Confirmar: borrar " + n + " scoreboards " + GeneratedObjectives.PATTERN, DANGER, () -> {
                statusMessage = "Limpiando scoreboards " + GeneratedObjectives.PATTERN + "…";
                statusError = false;
                ClientPlayNetworking.send(new StatsRegistryActionPayload("clear_generated_objectives", "", ""));
            }));
        } else {
            items.add(new PopupItem("Limpiar " + GeneratedObjectives.PATTERN + " (" + n + ")", DANGER, () -> openMorePopup(true)));
        }
        int w = 120;
        for (PopupItem it : items) w = Math.max(w, font.width(it.label()) + 20);
        openPopup(moreButton.getX() + moreButton.getWidth() - w, moreButton.getY() + 22, items);
    }

    // ------------------------------------------------------------------ render

    @Override
    public void extractRenderState(GuiGraphicsExtractor c) {
        int mouseX = c.mouseX();
        int mouseY = c.mouseY();
        float delta = c.partialTicks();
        boolean popupOpen = popupItems != null;
        int mx = popupOpen ? -10000 : mouseX;
        int my = popupOpen ? -10000 : mouseY;
        if (armedDeleteScoreOwner != null && System.currentTimeMillis() > armedDeleteScoreUntilMs) {
            armedDeleteScoreOwner = null;
        }
        updateButtons();

        extractBackground(c);
        drawWindowFrame(c, "Stats · Scoreboards", subtitle());
        drawCloseButton(c, mx, my);

        String tooltip = drawSidebar(c, mx, my, delta);
        if (sbPanelMode == SbPanelMode.VIEW) {
            String t = playerMode ? drawPlayerView(c, mx, my, delta) : drawView(c, mx, my, delta);
            if (t != null) tooltip = t;
        } else {
            renderScoreboardForm(c, mx, my);
            renderFormFields(c, mx, my, delta);
        }
        drawFooter(c);
        super.extractRenderState(c);

        if (sbPanelMode != SbPanelMode.VIEW && sbCriterionField != null && sbCriterionField.isFocused()) {
            renderCriterionSuggestions(c, mx, my);
        }
        if (popupOpen) {
            drawPopup(c, mouseX, mouseY);
        } else if (isCloseButtonHit(mx, my)) {
            c.setTooltipForNextFrame(font, Component.literal("Cerrar"), mx, my);
        } else if (sbCreateButton != null && sbCreateButton.isHovered()) {
            c.setTooltipForNextFrame(font, Component.literal("Crear scoreboard"), mx, my);
        } else if (registryButton != null && registryButton.isHovered()) {
            c.setTooltipForNextFrame(font, Component.literal("Registro de jugadores, archivos raros y consultas"), mx, my);
        } else if (moreButton != null && moreButton.isVisible() && moreButton.isHovered()) {
            c.setTooltipForNextFrame(font, Component.literal("Más acciones"), mx, my);
        } else if (tooltip != null) {
            c.setTooltipForNextFrame(font, Component.literal(tooltip), mx, my);
        }
    }

    private String subtitle() {
        if (playerMode) {
            return scorePlayers.size() + (scorePlayers.size() == 1 ? " jugador" : " jugadores") + " con puntuaciones  ·  "
                + scoreboards.size() + " objetivos";
        }
        String inSidebar = null;
        for (ScoreboardObjectiveSnapshot o : scoreboards) {
            if (inSidebarSlot(o)) {
                inSidebar = o.name;
                break;
            }
        }
        return scoreboards.size() + " objetivos  ·  " + (inSidebar != null ? inSidebar + " en sidebar" : "sidebar vacía");
    }

    private String drawSidebar(GuiGraphicsExtractor c, int mx, int my, float delta) {
        int bodyTop = bodyTop();
        int fy = footerY();
        c.fill(panelX + 1, bodyTop, panelX + SIDEBAR_W, fy, Theme428.SIDEBAR_BG);
        c.fill(panelX + SIDEBAR_W, bodyTop, panelX + SIDEBAR_W + 1, fy, Theme428.BORDER_SUBTLE);
        if (objectiveSearchField != null) {
            objectiveSearchField.renderBox(c, panelX + 8, bodyTop + 8, playerMode ? SIDEBAR_W - 16 : SIDEBAR_W - 38, 18, mx, my, delta);
        }
        String toggleTip = drawModeToggle(c, mx, my);
        if (playerMode) {
            String t = drawPlayerSidebar(c, mx, my, delta);
            return t != null ? t : toggleTip;
        }

        List<SideRow> rows = sideRows();
        int sTop = sideTop(), sBottom = sideBottom();
        int maxS = Math.max(0, sideContentH(rows) - (sBottom - sTop));
        targetSbSidebarScroll = Math.max(0, Math.min(targetSbSidebarScroll, maxS));
        sbSidebarScroll += (targetSbSidebarScroll - sbSidebarScroll) * Math.min(1.0, delta * 0.45 + 0.25);
        sbSidebarScroll = Math.max(0, Math.min(sbSidebarScroll, maxS));

        String tip = null;
        if (rows.isEmpty()) {
            boolean searching = objectiveSearchField != null && !objectiveSearchField.getValue().isBlank();
            c.text(font, searching ? "Nada coincide" : "Sin scoreboards", panelX + 12, sTop + 6, Theme428.TEXT_MUTED, false);
        } else {
            boolean inSide = mx >= panelX + 4 && mx < panelX + SIDEBAR_W - 4 && my >= sTop && my < sBottom;
            c.enableScissor(panelX + 2, sTop, panelX + SIDEBAR_W - 1, sBottom);
            int y = sTop - (int) Math.round(sbSidebarScroll);
            int right = panelX + SIDEBAR_W - (maxS > 0 ? 9 : 6);
            for (SideRow row : rows) {
                int h = row.height();
                if (y + h >= sTop && y <= sBottom) {
                    if (row.header() != null) {
                        c.text(font, row.header(), panelX + 10, y + 5, Theme428.TEXT_MUTED, false);
                    } else {
                        ScoreboardObjectiveSnapshot obj = row.obj();
                        boolean sel = obj.name.equals(selectedObjectiveName);
                        boolean hover = inSide && my >= y && my < y + h;
                        if (sel) {
                            c.fill(panelX + 4, y, right, y + h, Theme428.CARD_SELECTED);
                            c.fill(panelX + 4, y, panelX + 6, y + h, Theme428.ACCENT_GOLD);
                        } else if (hover) {
                            c.fill(panelX + 4, y, right, y + h, Theme428.CARD_HOVER);
                        }
                        int rightW;
                        if (row.pinned()) {
                            String chip = slotLabel(obj.slots.get(0)) + (obj.slots.size() > 1 ? "+" : "");
                            rightW = font.width(chip) + 10;
                            Theme428.drawBadge(c, font, right - 3 - rightW, y + 3, chip,
                                inSidebarSlot(obj) ? Theme428.BRAND_BG : Theme428.CARD_ALT_BG,
                                inSidebarSlot(obj) ? Theme428.BRAND : Theme428.TEXT_SECONDARY);
                        } else {
                            String count = abbrev(obj.entryCount);
                            rightW = font.width(count);
                            c.text(font, count, right - 4 - rightW, y + 5, Theme428.TEXT_MUTED, false);
                        }
                        String label = Theme428.ellipsize(font, obj.name, right - 10 - rightW - (panelX + 10));
                        c.text(font, label, panelX + 10, y + 5, sel ? Theme428.TEXT_PRIMARY : Theme428.TEXT_SECONDARY, false);
                        if (hover && !label.equals(obj.name)) tip = obj.name;
                    }
                }
                y += h;
            }
            c.disableScissor();
            if (maxS > 0) {
                Theme428.drawScrollbar(c, panelX + SIDEBAR_W - 6, sTop, sBottom, sideContentH(rows), sBottom - sTop,
                    sbSidebarScroll, draggingSbSidebarScrollbar);
            }
        }

        int generated = generatedCount();
        if (generated > 0) {
            int ay = fy - 20;
            boolean hover = mx >= panelX + 4 && mx < panelX + SIDEBAR_W - 4 && my >= ay && my < ay + 18;
            if (hover) c.fill(panelX + 4, ay, panelX + SIDEBAR_W - 4, ay + 18, Theme428.CARD_HOVER);
            c.fill(panelX + 4, ay - 2, panelX + SIDEBAR_W - 4, ay - 1, Theme428.BORDER_SUBTLE);
            String dot = showGeneratedObjectives ? "●" : "○";
            c.text(font, dot, panelX + 10, ay + 5, showGeneratedObjectives ? Theme428.BRAND : Theme428.TEXT_MUTED, false);
            c.text(font, GeneratedObjectives.PATTERN + " " + (showGeneratedObjectives ? "visibles" : "ocultos") + " (" + generated + ")",
                panelX + 10 + font.width("● "), ay + 5, hover ? Theme428.TEXT_PRIMARY : Theme428.TEXT_SECONDARY, false);
            if (hover) tip = (showGeneratedObjectives ? "Ocultar de" : "Mostrar en") + " la lista los objetivos " + GeneratedObjectives.PATTERN;
        }
        return tip != null ? tip : toggleTip;
    }

    /** Selector Objetivos | Jugadores encima de la lista lateral. */
    private String drawModeToggle(GuiGraphicsExtractor c, int mx, int my) {
        int x = panelX + 8, w = SIDEBAR_W - 16, y = toggleY(), h = 16;
        Theme428.drawCard(c, x, y, w, h, Theme428.CARD_ALT_BG, Theme428.BORDER_SUBTLE);
        int half = w / 2;
        String[] labels = {"Objetivos", "Jugadores"};
        String tip = null;
        for (int i = 0; i < 2; i++) {
            int sx = x + i * half, sw = i == 0 ? half : w - half;
            boolean on = (i == 1) == playerMode;
            boolean over = mx >= sx && mx < sx + sw && my >= y && my < y + h;
            if (on) Theme428.drawCard(c, sx + 1, y + 1, sw - 2, h - 2, Theme428.CARD_SELECTED, Theme428.ACCENT_GOLD);
            else if (over) c.fill(sx + 1, y + 1, sx + sw - 1, y + h - 1, Theme428.CARD_HOVER);
            int lw = font.width(labels[i]);
            c.text(font, labels[i], sx + (sw - lw) / 2, y + 4, on ? Theme428.TEXT_PRIMARY : Theme428.TEXT_SECONDARY, false);
            if (over && !on) tip = i == 1 ? "Ver las puntuaciones de cada jugador" : "Ver los objetivos";
        }
        return tip;
    }

    private String drawPlayerSidebar(GuiGraphicsExtractor c, int mx, int my, float delta) {
        List<ScoreboardEntrySnapshot> players = filteredPlayers();
        int sTop = sideTop(), sBottom = sideBottom();
        int contentH = players.size() * SIDE_ROW_H;
        int maxS = Math.max(0, contentH - (sBottom - sTop));
        targetSbSidebarScroll = Math.max(0, Math.min(targetSbSidebarScroll, maxS));
        sbSidebarScroll += (targetSbSidebarScroll - sbSidebarScroll) * Math.min(1.0, delta * 0.45 + 0.25);
        sbSidebarScroll = Math.max(0, Math.min(sbSidebarScroll, maxS));
        if (players.isEmpty()) {
            boolean searching = objectiveSearchField != null && !objectiveSearchField.getValue().isBlank();
            String msg = !playersLoaded ? "Cargando…" : searching ? "Nada coincide" : "Sin jugadores";
            c.text(font, msg, panelX + 12, sTop + 6, Theme428.TEXT_MUTED, false);
            return null;
        }
        String tip = null;
        boolean inSide = mx >= panelX + 4 && mx < panelX + SIDEBAR_W - 4 && my >= sTop && my < sBottom;
        c.enableScissor(panelX + 2, sTop, panelX + SIDEBAR_W - 1, sBottom);
        int y = sTop - (int) Math.round(sbSidebarScroll);
        int right = panelX + SIDEBAR_W - (maxS > 0 ? 9 : 6);
        for (ScoreboardEntrySnapshot p : players) {
            int h = SIDE_ROW_H;
            if (y + h >= sTop && y <= sBottom) {
                boolean sel = p.owner.equalsIgnoreCase(selectedPlayer != null ? selectedPlayer : "");
                boolean hover = inSide && my >= y && my < y + h;
                if (sel) {
                    c.fill(panelX + 4, y, right, y + h, Theme428.CARD_SELECTED);
                    c.fill(panelX + 4, y, panelX + 6, y + h, Theme428.ACCENT_GOLD);
                } else if (hover) {
                    c.fill(panelX + 4, y, right, y + h, Theme428.CARD_HOVER);
                }
                PlayerFaces.draw(c, p.owner, p.uuid, panelX + 10, y + 4, 10);
                String count = p.score > 0 ? String.valueOf(p.score) : "";
                int cw = font.width(count);
                c.text(font, count, right - 4 - cw, y + 5, Theme428.TEXT_MUTED, false);
                int nx = panelX + 25;
                String label = Theme428.ellipsize(font, p.owner, right - 10 - cw - nx);
                c.text(font, label, nx, y + 5, sel ? Theme428.TEXT_PRIMARY : Theme428.TEXT_SECONDARY, false);
                if (hover) tip = p.owner + (p.score > 0 ? "  ·  en " + p.score + (p.score == 1 ? " objetivo" : " objetivos") : "  ·  sin puntuaciones");
            }
            y += h;
        }
        c.disableScissor();
        if (maxS > 0) {
            Theme428.drawScrollbar(c, panelX + SIDEBAR_W - 6, sTop, sBottom, contentH, sBottom - sTop,
                sbSidebarScroll, draggingSbSidebarScrollbar);
        }
        return tip;
    }

    private ScoreboardEntrySnapshot selectedPlayerSnapshot() {
        if (selectedPlayer == null) return null;
        for (ScoreboardEntrySnapshot p : scorePlayers) {
            if (p.owner.equalsIgnoreCase(selectedPlayer)) return p;
        }
        return null;
    }

    /** Panel derecho en modo Jugadores: cara, nombre, sus estadísticas (como en Registro) y sus puntuaciones. */
    private String drawPlayerView(GuiGraphicsExtractor c, int mx, int my, float delta) {
        int bodyTop = bodyTop();
        int cx = contentX(), cw = contentW();
        inlineBoxX = -1;
        if (inlineScoreField != null) inlineScoreField.setVisible(false);
        if (selectedPlayer == null) {
            String msg = playersLoaded && scorePlayers.isEmpty() ? "Sin jugadores." : "Selecciona un jugador.";
            c.centeredText(font, msg, cx + cw / 2, bodyTop + (footerY() - bodyTop) / 2 - 4, Theme428.TEXT_SECONDARY);
            return null;
        }
        ScoreboardEntrySnapshot snap = selectedPlayerSnapshot();
        String uuid = snap != null ? snap.uuid : "";
        Theme428.drawCard(c, cx - 1, bodyTop + 5, 30, 30, Theme428.CARD_ALT_BG, Theme428.BORDER_SUBTLE);
        PlayerFaces.draw(c, selectedPlayer, uuid, cx + 2, bodyTop + 8, 24);
        int tx = cx + 38;
        c.text(font, selectedPlayer, tx, bodyTop + 9, Theme428.TEXT_PRIMARY);
        int metaX = tx;
        if (snap != null && snap.badge != null) {
            Theme428.drawBadge(c, font, tx + font.width(selectedPlayer) + 8, bodyTop + 7, snap.badge,
                badgeBg(snap.badge), badgeFg(snap.badge));
        }
        boolean online = minecraft != null && minecraft.getConnection() != null
            && minecraft.getConnection().getPlayerInfo(selectedPlayer) != null;
        String meta;
        if (!selectedPlayer.equals(loadedPlayer)) {
            meta = "Cargando…";
        } else {
            int firsts = 0;
            for (ScoreboardEntrySnapshot e : playerScores) if (e.rank == 1) firsts++;
            meta = playerScores.size() + (playerScores.size() == 1 ? " objetivo" : " objetivos")
                + (firsts > 0 ? "  ·  " + firsts + (firsts == 1 ? " primer puesto" : " primeros puestos") : "")
                + playTimeMeta()
                + (online ? "  ·  conectado" : "");
        }
        c.text(font, Theme428.ellipsize(font, meta, cx + cw - metaX), metaX, bodyTop + 22, Theme428.TEXT_MUTED, false);

        String chipTip = drawPlayerChips(c, mx, my, bodyTop + 40);
        int lTop = listTop(), lBottom = listBottom();
        int viewH = Math.max(1, lBottom - lTop);
        if (!SCORES_CAT.equals(playerCategory)) {
            String t = drawPlayerStats(c, mx, my, delta, lTop, lBottom);
            return t != null ? t : chipTip;
        }
        if (!selectedPlayer.equals(loadedPlayer)) return null;
        if (playerScores.isEmpty()) {
            c.centeredText(font, "Sin puntuaciones.", cx + cw / 2, lTop + viewH / 2 - 4, Theme428.TEXT_SECONDARY);
            return null;
        }
        int maxL = maxListScroll();
        targetListScroll = Math.max(0, Math.min(targetListScroll, maxL));
        listScroll += (targetListScroll - listScroll) * Math.min(1.0, delta * 0.45 + 0.25);
        listScroll = Math.max(0, Math.min(listScroll, maxL));

        int rowX = cx, rowW = rowW();
        int valueRight = contentX() + rowW - 8;
        int rankColW = font.width("#000") + 8;
        int barW = Math.max(40, Math.min(120, cw / 5));
        int ofW = font.width("de 0000") + 8;
        boolean inArea = my >= lTop && my < lBottom;
        String tip = null;
        c.enableScissor(panelX + SIDEBAR_W + 2, lTop, panelX + panelW - 4, lBottom);
        int scroll = (int) Math.round(listScroll);
        for (int i = 0; i < playerScores.size(); i++) {
            int y = lTop + i * ROW_STRIDE - scroll;
            if (y + ROW_H < lTop || y > lBottom) continue;
            ScoreboardEntrySnapshot e = playerScores.get(i);
            boolean hover = inArea && mx >= rowX && mx < rowX + rowW && my >= y && my < y + ROW_H;
            Theme428.drawCard(c, rowX, y, rowW, ROW_H, hover ? Theme428.CARD_HOVER : Theme428.CARD_BG,
                hover ? Theme428.BORDER_BRIGHT : Theme428.BORDER_SUBTLE);
            int rankColor = switch (e.rank) {
                case 1 -> RANK_GOLD;
                case 2 -> 0xFFD8DEE9;
                case 3 -> 0xFFD08A4A;
                default -> Theme428.TEXT_MUTED;
            };
            c.text(font, "#" + e.rank, rowX + 8, y + 6, rankColor, false);
            int nameX = rowX + 8 + rankColW;
            int barRight = valueRight - VALUE_COL_W - 6;
            int barLeft = barRight - barW;
            int ofRight = barLeft - 8;
            if (ofRight - ofW - nameX < 50) {
                barLeft = barRight;
                ofRight = barRight;
            }
            String of = "de " + e.of;
            c.text(font, of, ofRight - font.width(of), y + 6, Theme428.TEXT_MUTED, false);
            String name = Theme428.ellipsize(font, e.owner, Math.max(30, ofRight - ofW - nameX));
            c.text(font, name, nameX, y + 6, hover ? Theme428.TEXT_PRIMARY : Theme428.TEXT_SECONDARY, false);
            if (barLeft < barRight) {
                c.fill(barLeft, y + 8, barRight, y + 12, 0xFF22222A);
                double frac = e.max > 0 ? Math.max(0, e.score) / (double) e.max : 0;
                int fill = (int) Math.round((barRight - barLeft) * Math.min(1.0, frac));
                if (fill > 0) c.fill(barLeft, y + 8, barLeft + fill, y + 12, e.rank <= 3 ? rankColor : 0xFF7C828C);
            }
            String val = abbrev(e.score);
            c.text(font, val, valueRight - font.width(val), y + 6, Theme428.TEXT_PRIMARY, false);
            if (hover) tip = e.owner + ": " + exact(e.score) + "  ·  puesto " + e.rank + " de " + e.of + "  ·  clic para abrir el objetivo";
        }
        c.disableScissor();
        if (maxL > 0) {
            Theme428.drawScrollbar(c, panelX + panelW - 10, lTop, lBottom, playerScores.size() * ROW_STRIDE, viewH, listScroll, draggingScrollbar);
        }
        return tip;
    }

    private String playTimeMeta() {
        for (PlayerStatSnapshot st : playerStatsByCat.getOrDefault("custom", List.of())) {
            if ("minecraft:play_time".equals(st.key)) {
                return "  ·  " + RegistryScreen.formatStatValue(st.category, st.key, st.value) + " jugadas";
            }
        }
        return "";
    }

    /** Categorías con datos (más la activa): las de Registro y Puntuaciones al final. */
    private List<String[]> playerChips() {
        List<String[]> out = new ArrayList<>();
        for (String[] cat : RegistryScreen.PLAYER_STAT_CATEGORIES) {
            if (cat[0].equals(playerCategory) || !playerStatsByCat.getOrDefault(cat[0], List.of()).isEmpty()) out.add(cat);
        }
        if (SCORES_CAT.equals(playerCategory) || !playerScores.isEmpty()) out.add(new String[] {SCORES_CAT, "Puntuaciones"});
        return out;
    }

    private String drawPlayerChips(GuiGraphicsExtractor c, int mx, int my, int y) {
        chipHits.clear();
        int x = contentX();
        int maxX = contentX() + rowW();
        String tip = null;
        for (String[] cat : playerChips()) {
            int n = SCORES_CAT.equals(cat[0]) ? playerScores.size() : playerStatsByCat.getOrDefault(cat[0], List.of()).size();
            int w = font.width(cat[1]) + 10;
            if (x + w > maxX) break;
            boolean sel = cat[0].equals(playerCategory);
            boolean over = mx >= x && mx < x + w && my >= y && my < y + 16;
            Theme428.drawCard(c, x, y, w, 16,
                sel ? Theme428.CARD_SELECTED : (over ? Theme428.CARD_HOVER : Theme428.CARD_ALT_BG),
                sel ? Theme428.ACCENT_GOLD : Theme428.BORDER_SUBTLE);
            c.text(font, cat[1], x + 5, y + 4, sel ? Theme428.TEXT_PRIMARY : Theme428.TEXT_SECONDARY, false);
            chipHits.add(new ChipHit(cat[0], x, x + w));
            if (over) tip = cat[1] + ": " + n + (n == 1 ? " registro" : " registros");
            x += w + 4;
        }
        return tip;
    }

    /** Filas de estadísticas del jugador en la categoría activa, como en Registro. */
    private String drawPlayerStats(GuiGraphicsExtractor c, int mx, int my, float delta, int lTop, int lBottom) {
        int cx = contentX(), cw = contentW();
        int viewH = Math.max(1, lBottom - lTop);
        List<PlayerStatSnapshot> rows = playerStatsByCat.getOrDefault(playerCategory, List.of());
        String msg = null;
        if (playerDetailUuid == null) msg = playersLoaded ? "Sin UUID en el registro: no hay estadísticas." : "Cargando estadísticas…";
        else if (playerDetail == null) msg = "Cargando estadísticas…";
        else if (!playerDetail.hasStats) msg = "Sin archivo de estadísticas.";
        else if (rows.isEmpty()) msg = "Sin registros en esta categoría.";
        if (msg != null) {
            c.centeredText(font, msg, cx + cw / 2, lTop + viewH / 2 - 4, Theme428.TEXT_SECONDARY);
            return null;
        }
        int maxL = maxListScroll();
        targetListScroll = Math.max(0, Math.min(targetListScroll, maxL));
        listScroll += (targetListScroll - listScroll) * Math.min(1.0, delta * 0.45 + 0.25);
        listScroll = Math.max(0, Math.min(listScroll, maxL));
        int rowX = cx, rowW = rowW();
        int valueRight = rowX + rowW - 8;
        boolean inArea = my >= lTop && my < lBottom;
        String tip = null;
        c.enableScissor(panelX + SIDEBAR_W + 2, lTop, panelX + panelW - 4, lBottom);
        int scroll = (int) Math.round(listScroll);
        for (int i = 0; i < rows.size(); i++) {
            int y = lTop + i * ROW_STRIDE - scroll;
            if (y + ROW_H < lTop || y > lBottom) continue;
            PlayerStatSnapshot st = rows.get(i);
            boolean hover = inArea && mx >= rowX && mx < rowX + rowW && my >= y && my < y + ROW_H;
            Theme428.drawCard(c, rowX, y, rowW, ROW_H, hover ? Theme428.CARD_HOVER : Theme428.CARD_BG,
                hover ? Theme428.BORDER_BRIGHT : Theme428.BORDER_SUBTLE);
            String val = RegistryScreen.formatStatValue(st.category, st.key, st.value);
            int vw = font.width(val);
            c.text(font, val, valueRight - vw, y + 6, Theme428.BRAND, false);
            ItemStack icon = RegistryScreen.resolveStatIconStack(st.category, st.key);
            int labelX = rowX + 8;
            if (!icon.isEmpty()) {
                c.item(icon, rowX + 4, y + 2);
                labelX = rowX + 24;
            }
            String label = RegistryScreen.resolveStatDisplayName(st.category, st.key);
            c.text(font, Theme428.ellipsize(font, label, Math.max(30, valueRight - vw - labelX - 8)),
                labelX, y + 6, hover ? Theme428.TEXT_PRIMARY : Theme428.TEXT_SECONDARY, false);
            if (hover) tip = label + ": " + String.format(Locale.US, "%,d", st.value) + "  ·  " + st.key;
        }
        c.disableScissor();
        if (maxL > 0) {
            Theme428.drawScrollbar(c, panelX + panelW - 10, lTop, lBottom, rows.size() * ROW_STRIDE, viewH, listScroll, draggingScrollbar);
        }
        return tip;
    }

    /** Pide el detalle de Registro del jugador elegido en cuanto se conoce su UUID. */
    private void requestPlayerDetailIfNeeded() {
        if (selectedPlayer == null || playerDetailUuid != null) return;
        String uuid = null;
        for (ScoreboardEntrySnapshot p : scorePlayers) {
            if (p.owner.equalsIgnoreCase(selectedPlayer) && p.uuid != null && !p.uuid.isEmpty()) uuid = p.uuid;
        }
        if (uuid == null) {
            if (playersLoaded && !SCORES_CAT.equals(playerCategory)) playerCategory = SCORES_CAT;
            return;
        }
        playerDetailUuid = uuid;
        ClientPlayNetworking.send(new StatsRegistryActionPayload("request_player_detail", uuid, ""));
    }

    public void acceptPlayerDetail(String uuid, String json) {
        if (uuid == null || !uuid.equals(playerDetailUuid)) return;
        try {
            PlayerDetailSnapshot snap = GSON.fromJson(json, PlayerDetailSnapshot.class);
            if (snap == null) return;
            playerDetail = snap;
            playerStatsByCat.clear();
            if (snap.stats != null) {
                for (PlayerStatSnapshot st : snap.stats) {
                    playerStatsByCat.computeIfAbsent(st.category, k -> new ArrayList<>()).add(st);
                }
            }
            if (!SCORES_CAT.equals(playerCategory) && playerStatsByCat.getOrDefault(playerCategory, List.of()).isEmpty()) {
                playerCategory = playerStatsByCat.isEmpty() ? SCORES_CAT : firstStatCategory();
            }
        } catch (Exception ignored) {
        }
    }

    private String firstStatCategory() {
        for (String[] cat : RegistryScreen.PLAYER_STAT_CATEGORIES) {
            if (!playerStatsByCat.getOrDefault(cat[0], List.of()).isEmpty()) return cat[0];
        }
        return SCORES_CAT;
    }

    private void setPlayerMode(boolean on) {
        if (playerMode == on) return;
        playerMode = on;
        targetSbSidebarScroll = sbSidebarScroll = 0;
        listScroll = targetListScroll = 0;
        clearInlineScoreEdit();
        if (objectiveSearchField != null) objectiveSearchField.setValue("");
        if (sbPanelMode != SbPanelMode.VIEW) sbPanelMode = SbPanelMode.VIEW;
        if (on) ClientPlayNetworking.send(new StatsRegistryActionPayload("list_score_players", "", ""));
        init();
    }

    /** Abre la vista de un jugador (desde la lista lateral o desde su nombre en un objetivo). */
    private void openPlayer(String name) {
        if (name == null || name.isEmpty()) return;
        setPlayerMode(true);
        if (name.equals(selectedPlayer) && name.equals(loadedPlayer)) return;
        selectedPlayer = name;
        loadedPlayer = null;
        playerScores = List.of();
        playerDetail = null;
        playerDetailUuid = null;
        playerStatsByCat.clear();
        playerCategory = "custom";
        listScroll = targetListScroll = 0;
        ClientPlayNetworking.send(new StatsRegistryActionPayload("select_score_player", "", name));
        requestPlayerDetailIfNeeded();
    }

    /** Chips de filtro visibles (los vacíos se ocultan salvo Todos y el activo). */
    private List<ScoreFilter> visibleChips(ScoreboardObjectiveSnapshot sel) {
        List<ScoreFilter> out = new ArrayList<>();
        for (ScoreFilter sf : ScoreFilter.values()) {
            if (sf == ScoreFilter.ALL || sf == activeScoreFilter || countScoreFilter(sel, sf) > 0) out.add(sf);
        }
        return out;
    }

    private String chipLabel(ScoreboardObjectiveSnapshot sel, ScoreFilter sf) {
        return sf.label + "  " + countScoreFilter(sel, sf);
    }

    private String drawView(GuiGraphicsExtractor c, int mx, int my, float delta) {
        int bodyTop = bodyTop();
        int cx = contentX(), cw = contentW();
        ScoreboardObjectiveSnapshot sel = selectedObjectiveSnapshot();
        inlineBoxX = -1;
        if (sel == null) {
            String msg = scoreboards.isEmpty() ? "No hay scoreboards. Crea una con +" : "Selecciona una scoreboard.";
            c.centeredText(font, msg, cx + cw / 2, bodyTop + (footerY() - bodyTop) / 2 - 4, Theme428.TEXT_SECONDARY);
            return null;
        }

        // Cabecera del objetivo
        int titleRight = editButton != null && editButton.isVisible() ? editButton.getX() - 8 : cx + cw;
        List<FormattedCharSequence> titleLines = font.split(displayText(sel), Math.max(20, titleRight - cx));
        if (!titleLines.isEmpty()) c.text(font, titleLines.get(0), cx, bodyTop + 7, Theme428.TEXT_PRIMARY);
        StringBuilder meta = new StringBuilder();
        String crit = sel.criterion != null && !sel.criterion.isEmpty() ? sel.criterion : "dummy";
        meta.append(crit).append("  ·  ").append(exact(sel.entryCount)).append(sel.entryCount == 1 ? " entrada" : " entradas");
        if (sel.chatAlias != null && !sel.chatAlias.isEmpty()) meta.append("  ·  !!").append(sel.chatAlias);
        if (sel.areaMode != null && !"NONE".equals(sel.areaMode)) {
            meta.append("  ·  área ").append(shortDimName(sel.areaDimension));
        }
        c.text(font, Theme428.ellipsize(font, meta.toString(), titleRight - cx), cx, bodyTop + 20, Theme428.TEXT_MUTED, false);

        if (scoreSearchField != null) {
            scoreSearchField.renderBox(c, scoreSearchField.boxX(), scoreSearchField.boxY(), scoreSearchField.getWidth() + 12, 20, mx, my, delta);
        }

        // Chips de filtro
        int chipY = bodyTop + 60;
        int chipX = cx;
        for (ScoreFilter sf : visibleChips(sel)) {
            String label = chipLabel(sel, sf);
            int w = font.width(label) + 12;
            boolean on = sf == activeScoreFilter;
            boolean over = mx >= chipX && mx < chipX + w && my >= chipY && my < chipY + 16;
            Theme428.drawCard(c, chipX, chipY, w, 16,
                on ? Theme428.CARD_SELECTED : (over ? Theme428.CARD_HOVER : Theme428.CARD_ALT_BG),
                on ? Theme428.ACCENT_GOLD : Theme428.BORDER_SUBTLE);
            c.text(font, label, chipX + 6, chipY + 4, on ? Theme428.TEXT_PRIMARY : Theme428.TEXT_SECONDARY, false);
            chipX += w + 4;
        }

        int lTop = listTop(), lBottom = listBottom();
        int viewH = Math.max(1, lBottom - lTop);
        if (!sel.name.equals(loadedObjectiveName)) {
            if (inlineScoreField != null) inlineScoreField.setVisible(false);
            c.centeredText(font, "Cargando entradas…", cx + cw / 2, lTop + viewH / 2 - 4, Theme428.TEXT_SECONDARY);
            return null;
        }

        List<ScoreboardEntrySnapshot> shown = filteredScoreEntries(sel);
        boolean totalRow = hasTotalRow(sel);
        int totalRows = shown.size() + (totalRow ? 1 : 0);
        int maxL = maxListScroll();
        targetListScroll = Math.max(0, Math.min(targetListScroll, maxL));
        listScroll += (targetListScroll - listScroll) * Math.min(1.0, delta * 0.45 + 0.25);
        listScroll = Math.max(0, Math.min(listScroll, maxL));

        if (totalRows == 0) {
            if (inlineScoreField != null) inlineScoreField.setVisible(false);
            boolean searching = scoreSearchField != null && !scoreSearchField.getValue().isBlank();
            String msg = searching || activeScoreFilter != ScoreFilter.ALL ? "Ninguna entrada coincide." : "Sin entradas en esta scoreboard.";
            c.centeredText(font, msg, cx + cw / 2, lTop + viewH / 2 - 4, Theme428.TEXT_SECONDARY);
            return null;
        }

        Map<String, Integer> globalRank = new HashMap<>();
        int nextRank = 1;
        List<ScoreboardEntrySnapshot> ranked = new ArrayList<>(selectedObjectiveEntries);
        ranked.sort(Comparator.comparingInt((ScoreboardEntrySnapshot e) -> e.score).reversed());
        for (ScoreboardEntrySnapshot e : ranked) {
            if (e != null && e.owner != null && isIncludedInScoreboard(sel, e) && !globalRank.containsKey(e.owner)) {
                globalRank.put(e.owner, nextRank++);
            }
        }
        long maxAbs = 1;
        for (ScoreboardEntrySnapshot e : shown) maxAbs = Math.max(maxAbs, Math.abs((long) e.score));

        int rowX = cx, rowW = rowW();
        int valueRight = valueRight();
        int rankColW = font.width("000.") + 6;
        int barW = Math.max(40, Math.min(120, cw / 5));
        boolean inArea = my >= lTop && my < lBottom;
        boolean inlinePlaced = false;
        nameHits.clear();
        String tip = null;
        long now = System.currentTimeMillis();

        c.enableScissor(panelX + SIDEBAR_W + 2, lTop, panelX + panelW - 4, lBottom);
        int scroll = (int) Math.round(listScroll);
        if (totalRow) {
            int y = lTop - scroll;
            if (y + ROW_H >= lTop && y <= lBottom) {
                Theme428.drawCard(c, rowX, y, rowW, ROW_H, Theme428.BRAND_BG_DIM, Theme428.withAlpha(Theme428.BRAND, 0x80));
                c.text(font, "Σ Total", rowX + 8, y + 6, Theme428.BRAND, false);
                String tot = exact(computeObjectiveTotal(sel));
                c.text(font, tot, valueRight - font.width(tot), y + 6, Theme428.BRAND, false);
            }
        }
        for (int i = 0; i < shown.size(); i++) {
            int y = lTop + (i + (totalRow ? 1 : 0)) * ROW_STRIDE - scroll;
            if (y + ROW_H < lTop || y > lBottom) continue;
            ScoreboardEntrySnapshot item = shown.get(i);
            boolean hover = inArea && mx >= rowX && mx < rowX + rowW && my >= y && my < y + ROW_H;
            Theme428.drawCard(c, rowX, y, rowW, ROW_H, hover ? Theme428.CARD_HOVER : Theme428.CARD_BG,
                hover ? Theme428.BORDER_BRIGHT : Theme428.BORDER_SUBTLE);

            Integer rank = globalRank.get(item.owner);
            int rankColor = rank == null ? Theme428.TEXT_MUTED : switch (rank) {
                case 1 -> RANK_GOLD;
                case 2 -> 0xFFD8DEE9;
                case 3 -> 0xFFD08A4A;
                default -> Theme428.TEXT_MUTED;
            };
            c.text(font, rank != null ? rank + "." : "–", rowX + 8, y + 6, rankColor, false);

            int nameX = rowX + 8 + rankColW;
            boolean isPlayer = looksLikePlayer(item.owner);
            int faceX = nameX;
            if (isPlayer) nameX += 13;
            int barRight = valueRight - VALUE_COL_W - 6;
            int barLeft = barRight - barW;
            String badge = item.badge != null ? item.badge : "UNKNOWN";
            int badgeW = font.width(badge) + 10;
            if (barLeft - 8 - nameX - badgeW - 6 < 40) barLeft = barRight;
            int nameMax = Math.max(30, barLeft - 8 - nameX - badgeW - 6);
            String owner = Theme428.ellipsize(font, item.owner, nameMax);
            if (isPlayer) {
                int ow = font.width(owner);
                boolean overName = hover && mx >= faceX && mx < nameX + ow && my >= y + 2 && my < y + ROW_H - 2;
                PlayerFaces.draw(c, item.owner, item.uuid, faceX, y + 5, 10);
                c.text(font, owner, nameX, y + 6, overName ? Theme428.BRAND : Theme428.TEXT_PRIMARY, false);
                if (overName) {
                    c.fill(nameX, y + 15, nameX + ow, y + 16, Theme428.BRAND);
                    tip = "Ver stats de " + item.owner;
                }
                if (y >= lTop && y + ROW_H <= lBottom) nameHits.add(new NameHit(item.owner, faceX, y + 2, nameX + ow, y + ROW_H - 2));
            } else {
                c.text(font, owner, nameX, y + 6, Theme428.TEXT_PRIMARY, false);
            }
            int bx = nameX + font.width(owner) + 6;
            if (bx + badgeW <= (barLeft < barRight ? barLeft - 4 : valueRight - VALUE_COL_W)) {
                Theme428.drawBadge(c, font, bx, y + 4, badge, badgeBg(badge), badgeFg(badge));
            }
            if (barLeft < barRight) {
                c.fill(barLeft, y + 8, barRight, y + 12, 0xFF22222A);
                int fill = (int) Math.round((barRight - barLeft) * (Math.abs((long) item.score) / (double) maxAbs));
                if (fill > 0) c.fill(barLeft, y + 8, barLeft + fill, y + 12, rank != null && rank <= 3 ? rankColor : 0xFF7C828C);
            }

            if (item.owner.equals(editingScoreOwner) && inlineScoreField != null) {
                inlineBoxX = valueRight - 64;
                inlineBoxY = y + 1;
                inlineScoreField.setBoxBounds(inlineBoxX, inlineBoxY, 64, 18);
                inlinePlaced = y >= lTop && y + ROW_H <= lBottom;
            } else {
                String val = abbrev(item.score);
                int vw = font.width(val);
                boolean overVal = hover && canEdit() && mx >= valueRight - VALUE_COL_W && mx < valueRight + 2;
                c.text(font, val, valueRight - vw, y + 6, overVal ? Theme428.TEXT_PRIMARY : Theme428.TEXT_SECONDARY, false);
                if (overVal) {
                    c.fill(valueRight - vw, y + 15, valueRight, y + 16, Theme428.TEXT_PRIMARY);
                    tip = exact(item.score) + "  ·  clic para editar";
                }
            }

            boolean armed = item.owner.equals(armedDeleteScoreOwner) && now <= armedDeleteScoreUntilMs;
            if ((hover || armed) && canEdit()) {
                int delX = rowX + rowW - 18, delY = y + 3;
                boolean overDel = hover && mx >= delX && mx < delX + 14 && my >= delY && my < delY + 14;
                Theme428.drawCard(c, delX, delY, 14, 14,
                    armed ? 0xFF5A1D22 : (overDel ? 0xFF3A1A1F : Theme428.CARD_ALT_BG),
                    armed || overDel ? DANGER : Theme428.BORDER_SUBTLE);
                c.centeredText(font, armed ? "!" : "×", delX + 7, delY + 3, armed || overDel ? DANGER : Theme428.TEXT_MUTED);
                if (overDel) tip = armed ? "Clic otra vez para borrar la entrada" : "Borrar entrada";
            }
        }
        c.disableScissor();
        if (maxL > 0) {
            Theme428.drawScrollbar(c, panelX + panelW - 10, lTop, lBottom, totalRows * ROW_STRIDE, viewH, listScroll, draggingScrollbar);
        }
        if (inlineScoreField != null) {
            inlineScoreField.setVisible(inlinePlaced);
            if (inlinePlaced) inlineScoreField.renderBox(c, inlineBoxX, inlineBoxY, 64, 18, mx, my, delta);
        }
        return tip;
    }

    private void renderFormFields(GuiGraphicsExtractor c, int mx, int my, float delta) {
        UiTextField[] fields = {
            sbNameField, sbCriterionField, sbDisplayField, sbAliasField,
            areaX1Field, areaZ1Field, areaX2Field, areaZ2Field,
            areaSeedXField, areaSeedYField, areaSeedZField
        };
        for (UiTextField f : fields) {
            if (f != null) f.renderBox(c, f.boxX(), f.boxY(), f.getWidth() + 12, 18, mx, my, delta);
        }
    }

    private void drawFooter(GuiGraphicsExtractor c) {
        int fy = footerY();
        Theme428.drawFooter(c, panelX, fy, panelW, panelY + panelH);
        int ty = fy + 12;
        int textRight = panelX + panelW - 14;
        for (UiButton b : new UiButton[] {pinButton, scoreRefreshButton, sbSaveButton, sbCancelButton}) {
            if (b != null && b.isVisible()) textRight = Math.min(textRight, b.getX() - 10);
        }
        int avail = textRight - (panelX + 14);
        long now = System.currentTimeMillis();
        if (!statusMessage.equals(shownStatus)) {
            shownStatus = statusMessage;
            statusUntil = now + STATUS_MS;
        }
        if (!statusMessage.isEmpty() && now < statusUntil) {
            c.text(font, Theme428.ellipsize(font, statusMessage, avail), panelX + 14, ty,
                statusError ? DANGER : Theme428.TEXT_PRIMARY, false);
            return;
        }
        String hint;
        if (sbPanelMode != SbPanelMode.VIEW) {
            hint = "Esc para cancelar  ·  los cambios se aplican al pulsar " + (sbPanelMode == SbPanelMode.CREATE ? "Crear" : "Guardar");
        } else {
            hint = "Clic derecho en un objetivo: editar, sidebar, borrar  ·  clic en un valor para cambiarlo";
        }
        c.text(font, Theme428.ellipsize(font, hint, avail), panelX + 14, ty, Theme428.TEXT_MUTED, false);
    }

    private void drawPopup(GuiGraphicsExtractor c, int mx, int my) {
        c.nextStratum();
        int h = popupItems.size() * POPUP_ROW_H + 4;
        Theme428.drawCard(c, popupX, popupY, popupW, h, Theme428.HEADER_BG, Theme428.BORDER_BRIGHT);
        for (int i = 0; i < popupItems.size(); i++) {
            PopupItem it = popupItems.get(i);
            int ry = popupY + 2 + i * POPUP_ROW_H;
            boolean hover = mx >= popupX + 2 && mx < popupX + popupW - 2 && my >= ry && my < ry + POPUP_ROW_H;
            if (hover) c.fill(popupX + 2, ry, popupX + popupW - 2, ry + POPUP_ROW_H, Theme428.CARD_HOVER);
            c.text(font, it.label(), popupX + 8, ry + 4, it.color(), false);
        }
    }

    // ------------------------------------------------------------------ input

    @Override
    public boolean mouseClicked(MouseButtonEvent event428, boolean doubleClick428) {
        double mx = event428.x(), my = event428.y(); int button = MouseButtons428.classic(event428);
        if (popupItems != null) {
            List<PopupItem> items = popupItems;
            popupItems = null;
            int h = items.size() * POPUP_ROW_H + 4;
            if (button == 0 && mx >= popupX && mx < popupX + popupW && my >= popupY + 2 && my < popupY + h - 2) {
                int idx = (int) ((my - popupY - 2) / POPUP_ROW_H);
                if (idx >= 0 && idx < items.size()) items.get(idx).action().run();
            }
            return true;
        }
        if (button == 0 && isCloseButtonHit(mx, my)) {
            onClose();
            return true;
        }
        if (button == 0 && sbPanelMode != SbPanelMode.VIEW && handleCriterionSuggestionClick(mx, my)) {
            return true;
        }
        if (editingScoreOwner != null
            && !(inlineBoxX >= 0 && mx >= inlineBoxX && mx < inlineBoxX + 64 && my >= inlineBoxY && my < inlineBoxY + 18)) {
            clearInlineScoreEdit();
        }
        if (button == 0) clearTextFieldFocusIfOutside(mx, my);
        if (super.mouseClicked(event428, doubleClick428)) return true;

        // Selector Objetivos | Jugadores
        int ty = toggleY();
        if (button == 0 && mx >= panelX + 8 && mx < panelX + SIDEBAR_W - 8 && my >= ty && my < ty + 16) {
            setPlayerMode(mx >= panelX + 8 + (SIDEBAR_W - 16) / 2);
            return true;
        }

        // Barra lateral
        int sTop = sideTop(), sBottom = sideBottom();
        if (mx >= panelX + 2 && mx < panelX + SIDEBAR_W && my >= sTop && my < sBottom) {
            int maxS = maxSideScroll();
            if (button == 0 && maxS > 0 && mx >= panelX + SIDEBAR_W - 8) {
                draggingSbSidebarScrollbar = true;
                dragSidebarTo(my);
                return true;
            }
            if (playerMode) {
                int idx = (int) Math.floor((my - sTop + sbSidebarScroll) / SIDE_ROW_H);
                List<ScoreboardEntrySnapshot> players = filteredPlayers();
                if (button == 0 && idx >= 0 && idx < players.size()) openPlayer(players.get(idx).owner);
                return true;
            }
            int y = sTop - (int) Math.round(sbSidebarScroll);
            for (SideRow row : sideRows()) {
                if (my >= y && my < y + row.height()) {
                    if (row.obj() != null) {
                        if (button == 1 && canEdit()) openObjectiveMenu(row.obj(), (int) mx, (int) my, false);
                        else if (button == 0) selectObjective(row.obj().name);
                    }
                    return true;
                }
                y += row.height();
            }
            return true;
        }
        int fy = footerY();
        if (button == 0 && !playerMode && generatedCount() > 0 && mx >= panelX + 4 && mx < panelX + SIDEBAR_W - 4 && my >= fy - 20 && my < fy - 2) {
            showGeneratedObjectives = !showGeneratedObjectives;
            targetSbSidebarScroll = sbSidebarScroll = 0;
            applySnapshot(lastJson);
            if (selectedObjectiveName != null && !selectedObjectiveName.equals(loadedObjectiveName)) requestSelectedObjectiveDetail();
            return true;
        }
        if (button != 0) return false;

        if (sbPanelMode != SbPanelMode.VIEW) {
            return handleScoreboardFormClick(mx, my);
        }
        if (playerMode) return handlePlayerViewClick(mx, my);

        ScoreboardObjectiveSnapshot sel = selectedObjectiveSnapshot();
        if (sel == null) return false;

        // Chips
        int chipY = bodyTop() + 60;
        if (my >= chipY && my < chipY + 16) {
            int chipX = contentX();
            for (ScoreFilter sf : visibleChips(sel)) {
                int w = font.width(chipLabel(sel, sf)) + 12;
                if (mx >= chipX && mx < chipX + w) {
                    activeScoreFilter = sf;
                    listScroll = targetListScroll = 0;
                    return true;
                }
                chipX += w + 4;
            }
        }

        // Lista de entradas
        int lTop = listTop(), lBottom = listBottom();
        if (!sel.name.equals(loadedObjectiveName) || my < lTop || my >= lBottom) return false;
        if (maxListScroll() > 0 && mx >= panelX + panelW - 12 && mx < panelX + panelW - 4) {
            draggingScrollbar = true;
            dragListTo(my);
            return true;
        }
        int rowX = contentX(), rowW = rowW();
        if (mx < rowX || mx >= rowX + rowW) return false;
        double rel = my - lTop + listScroll;
        int idx = (int) Math.floor(rel / ROW_STRIDE);
        if (rel - idx * (double) ROW_STRIDE >= ROW_H) return false;
        boolean totalRow = hasTotalRow(sel);
        if (totalRow) idx--;
        List<ScoreboardEntrySnapshot> shown = filteredScoreEntries(sel);
        if (idx < 0 || idx >= shown.size()) return false;
        ScoreboardEntrySnapshot item = shown.get(idx);
        int y = lTop + (idx + (totalRow ? 1 : 0)) * ROW_STRIDE - (int) Math.round(listScroll);
        for (NameHit h : nameHits) {
            if (mx >= h.x1() && mx < h.x2() && my >= h.y1() && my < h.y2()) {
                openPlayer(h.owner());
                return true;
            }
        }

        if (!canEdit()) return false;
        int delX = rowX + rowW - 18, delY = y + 3;
        if (mx >= delX && mx < delX + 14 && my >= delY && my < delY + 14) {
            long now = System.currentTimeMillis();
            if (item.owner.equals(armedDeleteScoreOwner) && now <= armedDeleteScoreUntilMs) {
                armedDeleteScoreOwner = null;
                DeleteScoreEntryRequest req = new DeleteScoreEntryRequest();
                req.objective = sel.name;
                req.owner = item.owner;
                statusMessage = "Borrando " + item.owner + " de '" + sel.name + "'…";
                statusError = false;
                ClientPlayNetworking.send(new StatsRegistryActionPayload("delete_score_entry", "", GSON.toJson(req)));
            } else {
                armedDeleteScoreOwner = item.owner;
                armedDeleteScoreUntilMs = now + ARM_MS;
            }
            return true;
        }
        int valueRight = valueRight();
        if (mx >= valueRight - VALUE_COL_W && mx < valueRight + 2) {
            startInlineScoreEdit(item.owner, item.score);
            return true;
        }
        return false;
    }

    private boolean handlePlayerViewClick(double mx, double my) {
        if (selectedPlayer == null) return false;
        int chipY = bodyTop() + 40;
        if (my >= chipY && my < chipY + 16) {
            for (ChipHit h : chipHits) {
                if (mx >= h.x1() && mx < h.x2()) {
                    if (!h.cat().equals(playerCategory)) {
                        playerCategory = h.cat();
                        listScroll = targetListScroll = 0;
                    }
                    return true;
                }
            }
        }
        if (!SCORES_CAT.equals(playerCategory)) {
            int lTop = listTop(), lBottom = listBottom();
            if (my >= lTop && my < lBottom && maxListScroll() > 0 && mx >= panelX + panelW - 12 && mx < panelX + panelW - 4) {
                draggingScrollbar = true;
                dragListTo(my);
                return true;
            }
            return false;
        }
        if (!selectedPlayer.equals(loadedPlayer)) return false;
        int lTop = listTop(), lBottom = listBottom();
        if (my < lTop || my >= lBottom) return false;
        if (maxListScroll() > 0 && mx >= panelX + panelW - 12 && mx < panelX + panelW - 4) {
            draggingScrollbar = true;
            dragListTo(my);
            return true;
        }
        int rowX = contentX();
        if (mx < rowX || mx >= rowX + rowW()) return false;
        double rel = my - lTop + listScroll;
        int idx = (int) Math.floor(rel / ROW_STRIDE);
        if (rel - idx * (double) ROW_STRIDE >= ROW_H || idx < 0 || idx >= playerScores.size()) return false;
        String objective = playerScores.get(idx).owner;
        setPlayerMode(false);
        selectObjective(objective);
        return true;
    }

    private void dragSidebarTo(double my) {
        int sTop = sideTop(), sBottom = sideBottom();
        double frac = Math.max(0.0, Math.min(1.0, (my - sTop) / Math.max(1.0, sBottom - sTop)));
        targetSbSidebarScroll = sbSidebarScroll = frac * maxSideScroll();
    }

    private void dragListTo(double my) {
        int lTop = listTop(), lBottom = listBottom();
        double frac = Math.max(0.0, Math.min(1.0, (my - lTop) / Math.max(1.0, lBottom - lTop)));
        targetListScroll = listScroll = frac * maxListScroll();
    }

    private void clearTextFieldFocusIfOutside(double mx, double my) {
        UiTextField[] fields = {
            scoreSearchField, objectiveSearchField,
            sbNameField, sbCriterionField, sbDisplayField, sbAliasField,
            areaX1Field, areaZ1Field, areaX2Field, areaZ2Field,
            areaSeedXField, areaSeedYField, areaSeedZField
        };
        for (UiTextField tf : fields) {
            if (tf == null || !tf.isFocused()) continue;
            int bx = tf.boxX();
            int by = tf.boxY();
            int bw = tf.getWidth() + 12;
            if (mx < bx || mx >= bx + bw || my < by || my >= by + 20) {
                tf.setFocused(false);
                if (getFocused() == tf) setFocused(null);
            }
        }
    }

    @Override
    public boolean keyPressed(KeyEvent event428) {
        int keyCode = event428.key(), scanCode = event428.keycode(), modifiers = event428.modifiers();
        if (popupItems != null && keyCode == InputConstants.KEY_ESCAPE) {
            popupItems = null;
            return true;
        }
        if (editingScoreOwner != null && inlineScoreField != null && inlineScoreField.isFocused()) {
            if (keyCode == InputConstants.KEY_RETURN || keyCode == InputConstants.KEY_NUMPADENTER) {
                commitInlineScoreEdit();
                return true;
            }
            if (keyCode == InputConstants.KEY_ESCAPE) {
                clearInlineScoreEdit();
                return true;
            }
        }
        if (sbPanelMode != SbPanelMode.VIEW && keyCode == InputConstants.KEY_ESCAPE) {
            sbPanelMode = SbPanelMode.VIEW;
            init();
            return true;
        }
        return super.keyPressed(event428);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event428) {
        double mx = event428.x(), my = event428.y(); int button = MouseButtons428.classic(event428);
        draggingScrollbar = false;
        draggingSbSidebarScrollbar = false;
        draggingCriterionScrollbar = false;
        return super.mouseReleased(event428);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event428, double dx, double dy) {
        double mx = event428.x(), my = event428.y(); int button = MouseButtons428.classic(event428);
        if (draggingCriterionScrollbar && sbCriterionField != null) {
            List<String> suggestions = criterionSuggestions();
            int visible = Math.min(8, suggestions.size());
            int maxScroll = Math.max(0, suggestions.size() - visible);
            int y = sbCriterionField.boxY() + 19;
            int h = visible * 14 + 2;
            double frac = Math.max(0.0, Math.min(1.0, (my - (y + 2)) / Math.max(1.0, h - 4)));
            criterionSugScroll = (int) Math.round(frac * maxScroll);
            return true;
        }
        if (draggingSbSidebarScrollbar) {
            dragSidebarTo(my);
            return true;
        }
        if (draggingScrollbar) {
            dragListTo(my);
            return true;
        }
        return super.mouseDragged(event428, dx, dy);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double hAmt, double vAmt) {
        if (popupItems != null) return true;
        if (sbPanelMode != SbPanelMode.VIEW && sbCriterionField != null && sbCriterionField.isFocused()) {
            List<String> suggestions = criterionSuggestions();
            if (!suggestions.isEmpty()) {
                int visible = Math.min(8, suggestions.size());
                int x = sbCriterionField.boxX();
                int y = sbCriterionField.boxY() + 19;
                int w = sbCriterionField.getWidth() + 12;
                int h = visible * 14 + 2;
                if (mx >= x && mx < x + w && my >= y && my < y + h) {
                    int maxScroll = Math.max(0, suggestions.size() - visible);
                    criterionSugScroll = Math.max(0, Math.min(maxScroll, criterionSugScroll - (int) Math.signum(vAmt) * 2));
                    return true;
                }
            }
        }
        if (mx >= panelX + 2 && mx < panelX + SIDEBAR_W && my >= sideTop() && my < sideBottom()) {
            targetSbSidebarScroll = Math.max(0, Math.min(maxSideScroll(), targetSbSidebarScroll - vAmt * 22.0));
            return true;
        }
        if (sbPanelMode == SbPanelMode.VIEW && mx >= panelX + SIDEBAR_W && my >= listTop() && my < listBottom()) {
            targetListScroll = Math.max(0.0, Math.min(maxListScroll(), targetListScroll - vAmt * 26.0));
            return true;
        }
        return super.mouseScrolled(mx, my, hAmt, vAmt);
    }

    @Override
    public void removed() {
        if (minecraft != null && minecraft.getConnection() != null) {
            ClientPlayNetworking.send(new StatsRegistryActionPayload("close_screen", "", ""));
        }
        super.removed();
    }

    // ------------------------------------------------------------------ código reutilizado del original

    public void replaceScoreboardDetail(String objectiveName, String json) {
        if (StatsNetworking.PLAYERS_KEY.equals(objectiveName)) {
            scorePlayers = parseEntries(json);
            playersLoaded = true;
            requestPlayerDetailIfNeeded();
            return;
        }
        if (objectiveName != null && objectiveName.startsWith(StatsNetworking.PLAYER_KEY_PREFIX)) {
            String name = objectiveName.substring(StatsNetworking.PLAYER_KEY_PREFIX.length());
            if (name.equalsIgnoreCase(selectedPlayer)) {
                selectedPlayer = name;
                loadedPlayer = name;
                playerScores = parseEntries(json);
            }
            return;
        }
        this.loadedObjectiveName = objectiveName;
        try {
            List<ScoreboardEntrySnapshot> list = GSON.fromJson(json, SCORE_ENTRY_LIST_TYPE);
            this.selectedObjectiveEntries = list != null ? list : List.of();
        } catch (Exception ignored) {
            this.selectedObjectiveEntries = List.of();
        }
    }

    private static List<ScoreboardEntrySnapshot> parseEntries(String json) {
        try {
            List<ScoreboardEntrySnapshot> list = GSON.fromJson(json, SCORE_ENTRY_LIST_TYPE);
            return list != null ? list : List.of();
        } catch (Exception ignored) {
            return List.of();
        }
    }

    private void requestSelectedObjectiveDetail() {
        if (selectedObjectiveName == null || selectedObjectiveName.isEmpty()) {
            loadedObjectiveName = null;
            selectedObjectiveEntries = List.of();
            return;
        }
        ClientPlayNetworking.send(new StatsRegistryActionPayload("select_objective", "", selectedObjectiveName));
    }

    public void acceptAreaContourPreview(AreaContourPreviewPayload payload) {
        if (payload == null) return;
        this.statusMessage = payload.message();
        this.statusError = !payload.ok();
        if (payload.ok()) {
            this.formAreaDimension = payload.dimension();
            this.formAreaPreviewCols = payload.columnCount();
            this.formAreaPreviewSize = payload.previewSize();
            this.formAreaPreviewGrid = payload.previewGrid();
            this.formAreaBlockId = payload.blockId();
        }
    }

    private ScoreboardObjectiveSnapshot selectedObjectiveSnapshot() {
        if (selectedObjectiveName == null) return null;
        for (ScoreboardObjectiveSnapshot obj : scoreboards) {
            if (selectedObjectiveName.equals(obj.name)) {
                return obj;
            }
        }
        return null;
    }

    private List<ScoreboardEntrySnapshot> filteredScoreEntries(ScoreboardObjectiveSnapshot obj) {
        if (obj == null || !obj.name.equals(loadedObjectiveName) || selectedObjectiveEntries == null) return List.of();
        String q = scoreSearchField != null ? scoreSearchField.getValue().trim().toLowerCase(Locale.ROOT) : "";
        List<ScoreboardEntrySnapshot> out = new ArrayList<>();
        for (ScoreboardEntrySnapshot e : selectedObjectiveEntries) {
            boolean matchFilter = switch (activeScoreFilter) {
                case ALL -> isIncludedInScoreboard(obj, e);
                case HUMAN -> "HUMAN".equals(e.badge);
                case BOT -> "BOT".equals(e.badge);
                case BOTH -> "AMBOS".equals(e.badge);
                case UNKNOWN -> "UNKNOWN".equals(e.badge);
            };
            if (!matchFilter) continue;
            if (!q.isEmpty() && (e.owner == null || !e.owner.toLowerCase(Locale.ROOT).contains(q))) {
                continue;
            }
            out.add(e);
        }
        Comparator<ScoreboardEntrySnapshot> comp = switch (activeScoreSort) {
            case SCORE_DESC -> Comparator.comparingInt((ScoreboardEntrySnapshot e) -> e.score).reversed()
                .thenComparing(e -> e.owner, String.CASE_INSENSITIVE_ORDER);
            case SCORE_ASC -> Comparator.comparingInt((ScoreboardEntrySnapshot e) -> e.score)
                .thenComparing(e -> e.owner, String.CASE_INSENSITIVE_ORDER);
            case NAME -> Comparator.comparing((ScoreboardEntrySnapshot e) -> e.owner, String.CASE_INSENSITIVE_ORDER);
            case TYPE -> Comparator.comparingInt((ScoreboardEntrySnapshot e) -> switch (e.badge) {
                case "HUMAN" -> 0;
                case "AMBOS" -> 1;
                case "BOT" -> 2;
                default -> 3;
            }).thenComparing(Comparator.comparingInt((ScoreboardEntrySnapshot e) -> e.score).reversed());
        };
        out.sort(comp);
        return out;
    }

    private static boolean isIncludedInScoreboard(ScoreboardObjectiveSnapshot obj, ScoreboardEntrySnapshot e) {
        if (obj == null || e == null) return true;
        return switch (e.badge) {
            case "HUMAN" -> obj.totalHumans;
            case "BOT" -> obj.totalBots;
            case "AMBOS" -> obj.totalHumans || obj.totalBots;
            default -> obj.totalUnknown;
        };
    }

    private int countScoreFilter(ScoreboardObjectiveSnapshot obj, ScoreFilter filter) {
        if (obj == null) return 0;
        if (!obj.name.equals(loadedObjectiveName)) {
            return filter == ScoreFilter.ALL ? obj.entryCount : 0;
        }
        int count = 0;
        for (ScoreboardEntrySnapshot e : selectedObjectiveEntries) {
            boolean match = switch (filter) {
                case ALL -> isIncludedInScoreboard(obj, e);
                case HUMAN -> "HUMAN".equals(e.badge);
                case BOT -> "BOT".equals(e.badge);
                case BOTH -> "AMBOS".equals(e.badge);
                case UNKNOWN -> "UNKNOWN".equals(e.badge);
            };
            if (match) count++;
        }
        return count;
    }

    private List<ScoreboardObjectiveSnapshot> filteredObjectives() {
        String q = objectiveSearchField != null ? objectiveSearchField.getValue().trim().toLowerCase(Locale.ROOT) : "";
        List<ScoreboardObjectiveSnapshot> out = new ArrayList<>();
        for (ScoreboardObjectiveSnapshot obj : scoreboards) {
            if (obj == null || obj.name == null) continue;
            if (!showGeneratedObjectives && GeneratedObjectives.isGenerated(obj.name)) {
                continue;
            }
            if (!q.isEmpty() && !obj.name.toLowerCase(Locale.ROOT).contains(q)) {
                continue;
            }
            out.add(obj);
        }
        return out;
    }

    private void openCreateObjectiveForm() {
        sbPanelMode = SbPanelMode.CREATE;
        editingObjectiveName = "";
        editingObjectiveCriterion = "dummy";
        formFillFromStats = false;
        formSlots.clear();
        formTotalEnabled = false;
        formTotalHumans = true;
        formTotalBots = false;
        formTotalUnknown = false;
        formAreaMode = "NONE";
        formAreaDimension = "minecraft:overworld";
        formAreaPreviewCols = 0;
        formAreaPreviewSize = 0;
        formAreaPreviewGrid = "";
        formAreaBlockId = "";
        init();
        if (sbNameField != null) sbNameField.setValue("");
        if (sbCriterionField != null) sbCriterionField.setValue("");
        if (sbDisplayField != null) sbDisplayField.setValue("");
        if (sbAliasField != null) sbAliasField.setValue("");
    }

    private void openEditObjectiveForm(ScoreboardObjectiveSnapshot obj) {
        sbPanelMode = SbPanelMode.EDIT;
        editingObjectiveName = obj.name;
        editingObjectiveCriterion = obj.criterion != null ? obj.criterion : "dummy";
        formFillFromStats = false;
        formSlots.clear();
        if (obj.slots != null) {
            formSlots.addAll(obj.slots);
        }
        formTotalEnabled = obj.totalEnabled;
        formTotalHumans = obj.totalHumans;
        formTotalBots = obj.totalBots;
        formTotalUnknown = obj.totalUnknown;
        formAreaMode = obj.areaMode != null ? obj.areaMode : "NONE";
        formAreaDimension = obj.areaDimension != null && !obj.areaDimension.isEmpty() ? obj.areaDimension : "minecraft:overworld";
        formAreaPreviewCols = obj.areaColumnCount;
        formAreaPreviewSize = obj.areaPreviewSize;
        formAreaPreviewGrid = obj.areaPreviewGrid != null ? obj.areaPreviewGrid : "";
        formAreaBlockId = obj.areaBlockId != null ? obj.areaBlockId : "";
        init();
        if (sbNameField != null) {
            sbNameField.setValue(obj.name != null ? obj.name : "");
        }
        if (sbCriterionField != null) {
            String crit = obj.criterion != null ? obj.criterion : "";
            sbCriterionField.setValue("dummy".equalsIgnoreCase(crit) ? "" : crit);
        }
        if (sbDisplayField != null) {
            sbDisplayField.setValue(obj.displayNameMarkup != null && !obj.displayNameMarkup.isEmpty()
                ? obj.displayNameMarkup
                : (obj.displayName != null ? obj.displayName : obj.name));
        }
        if (sbAliasField != null) {
            sbAliasField.setValue(obj.chatAlias != null ? obj.chatAlias : "");
        }
        if (areaX1Field != null) areaX1Field.setValue(String.valueOf(obj.areaX1));
        if (areaZ1Field != null) areaZ1Field.setValue(String.valueOf(obj.areaZ1));
        if (areaX2Field != null) areaX2Field.setValue(String.valueOf(obj.areaX2));
        if (areaZ2Field != null) areaZ2Field.setValue(String.valueOf(obj.areaZ2));
    }

    private static int parseIntOrZero(UiTextField field) {
        if (field == null) return 0;
        try {
            return Integer.parseInt(field.getValue().trim());
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }

    private String validateObjectiveId(String raw) {
        String id = raw == null ? "" : raw.trim();
        if (id.isEmpty()) {
            return "El ID interno no puede estar vacío.";
        }
        if (id.contains(" ")) {
            return "El ID interno no puede tener espacios.";
        }
        boolean isSameExisting = sbPanelMode == SbPanelMode.EDIT
            && editingObjectiveName != null
            && editingObjectiveName.equalsIgnoreCase(id);
        if (!isSameExisting && GeneratedObjectives.isGenerated(id)) {
            return "El prefijo '" + GeneratedObjectives.PREFIX + "' está reservado.";
        }
        if (!isSameExisting && LegacyObjectiveConversion.isLegacy(id)) {
            return LegacyObjectiveConversion.RESERVED_MESSAGE;
        }
        if (scoreboards != null) {
            for (ScoreboardObjectiveSnapshot obj : scoreboards) {
                if (obj == null || obj.name == null) continue;
                if (sbPanelMode == SbPanelMode.EDIT && editingObjectiveName != null && obj.name.equals(editingObjectiveName)) {
                    continue;
                }
                if (obj.name.equalsIgnoreCase(id)) {
                    return "Ya existe una scoreboard con ID '" + obj.name + "'.";
                }
            }
        }
        return null;
    }

    private void submitScoreboardForm() {
        if (sbPanelMode == SbPanelMode.CREATE) {
            String name = sbNameField != null ? sbNameField.getValue().trim() : "";
            String idErr = validateObjectiveId(name);
            if (idErr != null) {
                statusMessage = idErr;
                statusError = true;
                return;
            }
            if ("CUSTOM".equals(formAreaMode) && formAreaPreviewCols <= 0) {
                statusMessage = "Escanea un contorno válido antes de crear el área Custom.";
                statusError = true;
                return;
            }
            CreateObjectiveRequest req = new CreateObjectiveRequest();
            req.name = name;
            req.criterion = sbCriterionField != null ? sbCriterionField.getValue().trim() : "dummy";
            req.displayName = sbDisplayField != null ? sbDisplayField.getValue().trim() : "";
            req.fillFromStats = formFillFromStats;
            req.slots = new ArrayList<>(formSlots);
            req.chatAlias = sbAliasField != null ? sbAliasField.getValue().trim() : "";
            req.totalEnabled = formTotalEnabled;
            req.totalHumans = formTotalHumans;
            req.totalBots = formTotalBots;
            req.totalUnknown = formTotalUnknown;
            req.areaMode = formAreaMode;
            req.areaDimension = formAreaDimension;
            req.areaX1 = parseIntOrZero(areaX1Field);
            req.areaZ1 = parseIntOrZero(areaZ1Field);
            req.areaX2 = parseIntOrZero(areaX2Field);
            req.areaZ2 = parseIntOrZero(areaZ2Field);
            selectedObjectiveName = name;
            loadedObjectiveName = null;
            sbPanelMode = SbPanelMode.VIEW;
            statusMessage = "Creando scoreboard '" + name + "'…";
            statusError = false;
            ClientPlayNetworking.send(new StatsRegistryActionPayload("create_objective", "", GSON.toJson(req)));
            init();
        } else if (sbPanelMode == SbPanelMode.EDIT) {
            String nextName = sbNameField != null ? sbNameField.getValue().trim() : "";
            String idErr = validateObjectiveId(nextName);
            if (idErr != null) {
                statusMessage = idErr;
                statusError = true;
                return;
            }
            if ("CUSTOM".equals(formAreaMode) && formAreaPreviewCols <= 0) {
                statusMessage = "Escanea un contorno válido antes de guardar el área Custom.";
                statusError = true;
                return;
            }
            EditObjectiveRequest req = new EditObjectiveRequest();
            req.originalName = editingObjectiveName;
            req.name = nextName;
            req.criterion = sbCriterionField != null ? sbCriterionField.getValue().trim() : "";
            req.displayName = sbDisplayField != null ? sbDisplayField.getValue().trim() : "";
            req.slots = new ArrayList<>(formSlots);
            req.chatAlias = sbAliasField != null ? sbAliasField.getValue().trim() : "";
            req.totalEnabled = formTotalEnabled;
            req.totalHumans = formTotalHumans;
            req.totalBots = formTotalBots;
            req.totalUnknown = formTotalUnknown;
            req.areaMode = formAreaMode;
            req.areaDimension = formAreaDimension;
            req.areaX1 = parseIntOrZero(areaX1Field);
            req.areaZ1 = parseIntOrZero(areaZ1Field);
            req.areaX2 = parseIntOrZero(areaX2Field);
            req.areaZ2 = parseIntOrZero(areaZ2Field);
            selectedObjectiveName = nextName;
            loadedObjectiveName = null;
            sbPanelMode = SbPanelMode.VIEW;
            statusMessage = "Guardando '" + nextName + "'…";
            statusError = false;
            ClientPlayNetworking.send(new StatsRegistryActionPayload("edit_objective", "", GSON.toJson(req)));
            init();
        }
    }

    private long computeObjectiveTotal(ScoreboardObjectiveSnapshot obj) {
        if (obj == null || !obj.totalEnabled || selectedObjectiveEntries == null) {
            return 0L;
        }
        long sum = 0L;
        for (ScoreboardEntrySnapshot e : selectedObjectiveEntries) {
            if (isIncludedInScoreboard(obj, e)) {
                sum += e.score;
            }
        }
        return sum;
    }

    private boolean hasTotalRow(ScoreboardObjectiveSnapshot selected) {
        return selected != null && selected.totalEnabled && selected.name.equals(loadedObjectiveName);
    }

    private static final String[][] CRITERION_PRESETS = {
        {"clear", ""},
        {"dig_all", "carpet428:dig_all"},
        {"placed_blocks", "carpet428:placed_blocks"},
        {"mined", "minecraft.mined:minecraft."},
        {"used", "minecraft.used:minecraft."},
        {"crafted", "minecraft.crafted:minecraft."},
        {"killed", "minecraft.killed:minecraft."},
        {"custom", "minecraft.custom:minecraft."}
    };

    private static final String[] SLOT_OPTIONS = {
        "SIDEBAR",
        "LIST",
        "BELOW_NAME"
    };

    private int formDisplayLabelY(int contentTop) {
        return contentTop + 111;
    }

    private static final String[][] AREA_MODES = {
        {"NONE", "Ninguna"},
        {"RECTANGLE", "Rectángulo"},
        {"CUSTOM", "Custom"}
    };

    private static final String[][] AREA_DIMENSIONS = {
        {"minecraft:overworld", "Overworld"},
        {"minecraft:the_nether", "Nether"},
        {"minecraft:the_end", "End"}
    };

    private void renderScoreboardForm(GuiGraphicsExtractor c, int mx, int my) {
        int contentTop = panelY + 44;
        int contentX = panelX + SIDEBAR_W + 10;
        int contentW = panelW - SIDEBAR_W - 22;

        String header = sbPanelMode == SbPanelMode.CREATE
            ? "Crear nueva scoreboard"
            : ("Editando: " + editingObjectiveName);
        c.text(font, header, contentX, contentTop + 8, Theme428.TEXT_PRIMARY);

        String idLabel = "ID interno (sin espacios)";
        c.text(font, idLabel, contentX, contentTop + 24, Theme428.TEXT_SECONDARY, false);
        String currentIdText = sbNameField != null ? sbNameField.getValue() : "";
        String idErr = validateObjectiveId(currentIdText);
        if (sbSaveButton != null) {
            sbSaveButton.setVisible((idErr == null));
        }
        int idStatusX = contentX + font.width(idLabel) + 6;
        int idStatusAvail = contentX + contentW - idStatusX;
        if (idErr != null && idStatusAvail > 24) {
            c.text(font, Theme428.ellipsize(font, "\u00B7 " + idErr, idStatusAvail),
                idStatusX, contentTop + 24, 0xFFFF6B6B, false);
            if (sbNameField != null) {
                int fx = sbNameField.getX(), fy = sbNameField.getY(), fw = sbNameField.getWidth(), fh = sbNameField.getHeight();
                c.fill(fx, fy, fx + fw, fy + 1, 0xFFFF6B6B);
                c.fill(fx, fy + fh - 1, fx + fw, fy + fh, 0xFFFF6B6B);
                c.fill(fx, fy, fx + 1, fy + fh, 0xFFFF6B6B);
                c.fill(fx + fw - 1, fy, fx + fw, fy + fh, 0xFFFF6B6B);
            }
        } else if (idStatusAvail > 24) {
            String trimmedId = currentIdText.trim();
            boolean showAvailable = sbPanelMode == SbPanelMode.CREATE
                || (editingObjectiveName != null && !trimmedId.equals(editingObjectiveName));
            if (showAvailable) {
                c.text(font, "\u00B7 Disponible", idStatusX, contentTop + 24, 0xFF4BA378, false);
            }
        }
        c.text(font, "Criterio", contentX, contentTop + 58, Theme428.TEXT_SECONDARY, false);

        int pillY = contentTop + 90;
        int px = contentX;
        for (String[] preset : CRITERION_PRESETS) {
            int pw = font.width(preset[0]) + 10;
            boolean over = mx >= px && mx < px + pw && my >= pillY && my < pillY + 15;
            Theme428.drawCard(c, px, pillY, pw, 15,
                over ? Theme428.CARD_HOVER : Theme428.CARD_ALT_BG,
                over ? Theme428.BORDER_BRIGHT : Theme428.BORDER_SUBTLE);
            c.text(font, preset[0], px + 5, pillY + 4, Theme428.TEXT_SECONDARY, false);
            px += pw + 4;
        }
        String curCrit = sbCriterionField != null ? sbCriterionField.getValue().trim() : "";
        if (curCrit.isEmpty() || "dummy".equalsIgnoreCase(curCrit)) {
            String hint = "Vacío = dummy  \u00B7  o elige dig_all/placed_blocks/mined/used/...";
            int hx = px + 4;
            int avail = contentX + contentW - hx;
            if (avail > 50) {
                c.text(font, Theme428.ellipsize(font, hint, avail), hx, pillY + 4, Theme428.TEXT_MUTED, false);
            }
        }

        int dispLabelY = formDisplayLabelY(contentTop);
        c.text(font, "Título visible (soporta \\gold, \\aqua, \\bold, \\reset...)", contentX, dispLabelY, Theme428.TEXT_SECONDARY, false);
        String dispRaw = sbDisplayField != null ? sbDisplayField.getValue() : "";
        String previewSrc = dispRaw.isBlank()
            ? (sbPanelMode == SbPanelMode.CREATE ? (sbNameField != null ? sbNameField.getValue() : "") : editingObjectiveName)
            : dispRaw;
        Component preview = MotdMarkup.parse(previewSrc);
        c.text(font, "Vista previa: ", contentX, dispLabelY + 33, Theme428.TEXT_MUTED, false);
        c.text(font, preview, contentX + font.width("Vista previa: "), dispLabelY + 33, Theme428.TEXT_PRIMARY);

        int aliasLabelY = dispLabelY + 49;
        c.text(font, "Atajo chat (!!)", contentX, aliasLabelY, Theme428.TEXT_SECONDARY, false);
        int slotX = contentX + 162;
        c.text(font, "Slot en pantalla", slotX, aliasLabelY, Theme428.TEXT_SECONDARY, false);
        int slotPillY = aliasLabelY + 11;
        int sx = slotX;
        for (String opt : SLOT_OPTIONS) {
            boolean on = formSlots.contains(opt);
            sx += drawTogglePill(c, sx, slotPillY, opt, on, Theme428.ACCENT_GOLD, mx, my) + 4;
        }

        int totalLabelY = aliasLabelY + 37;
        int includeX = contentX + 108;
        c.text(font, "Cálculo de Total", contentX, totalLabelY, Theme428.TEXT_SECONDARY, false);
        c.text(font, "Incluir en scoreboard", includeX, totalLabelY, Theme428.TEXT_SECONDARY, false);
        int ty = totalLabelY + 11;
        drawTogglePill(c, contentX, ty, "Total: " + (formTotalEnabled ? "ON" : "OFF"), formTotalEnabled, 0xFF7AD694, mx, my);
        int tx = includeX;
        tx += drawTogglePill(c, tx, ty, "Humans", formTotalHumans, 0xFF9DF0B4, mx, my) + 4;
        tx += drawTogglePill(c, tx, ty, "Bots", formTotalBots, 0xFF9CD0FF, mx, my) + 4;
        drawTogglePill(c, tx, ty, "Unknown", formTotalUnknown, Theme428.ACCENT_GOLD, mx, my);

        // Area scoreboard section
        int areaHeaderY = contentTop + 233;
        c.text(font, "Scoreboard de área", contentX, areaHeaderY + 3, Theme428.TEXT_SECONDARY, false);
        int amx = contentX + font.width("Scoreboard de área") + 8;
        for (String[] modeOpt : AREA_MODES) {
            int mw = font.width(modeOpt[1]) + 10;
            boolean sel = modeOpt[0].equals(formAreaMode);
            boolean over = mx >= amx && mx < amx + mw && my >= areaHeaderY && my < areaHeaderY + 16;
            Theme428.drawCard(c, amx, areaHeaderY, mw, 16,
                sel ? Theme428.CARD_SELECTED : (over ? Theme428.CARD_HOVER : Theme428.CARD_ALT_BG),
                sel ? Theme428.ACCENT_GOLD : Theme428.BORDER_SUBTLE);
            c.text(font, modeOpt[1], amx + 5, areaHeaderY + 4, sel ? Theme428.TEXT_PRIMARY : Theme428.TEXT_SECONDARY, false);
            amx += mw + 4;
        }

        if ("RECTANGLE".equals(formAreaMode)) {
            int dimY = contentTop + 254;
            int dx = contentX;
            c.text(font, "Dim:", dx, dimY + 4, Theme428.TEXT_MUTED, false);
            dx += font.width("Dim:") + 6;
            for (String[] dimOpt : AREA_DIMENSIONS) {
                int dw = font.width(dimOpt[1]) + 10;
                boolean sel = dimOpt[0].equals(formAreaDimension);
                boolean over = mx >= dx && mx < dx + dw && my >= dimY && my < dimY + 16;
                Theme428.drawCard(c, dx, dimY, dw, 16,
                    sel ? Theme428.CARD_SELECTED : (over ? Theme428.CARD_HOVER : Theme428.CARD_ALT_BG),
                    sel ? Theme428.ACCENT_GOLD : Theme428.BORDER_SUBTLE);
                c.text(font, dimOpt[1], dx + 5, dimY + 4, sel ? Theme428.TEXT_PRIMARY : Theme428.TEXT_SECONDARY, false);
                dx += dw + 4;
            }

            int rectY = contentTop + 278;
            c.text(font, "X1", contentX, rectY + 5, Theme428.TEXT_MUTED, false);
            c.text(font, "Z1", contentX + 74, rectY + 5, Theme428.TEXT_MUTED, false);
            drawSmallActionButton(c, contentX + 150, rectY + 1, 36, 16, "Pos1", mx, my);

            int x2Start = contentX + 196;
            c.text(font, "X2", x2Start, rectY + 5, Theme428.TEXT_MUTED, false);
            c.text(font, "Z2", x2Start + 74, rectY + 5, Theme428.TEXT_MUTED, false);
            drawSmallActionButton(c, x2Start + 150, rectY + 1, 36, 16, "Pos2", mx, my);
        } else if ("CUSTOM".equals(formAreaMode)) {
            int seedY = contentTop + 254;
            c.text(font, "X", contentX, seedY + 5, Theme428.TEXT_MUTED, false);
            c.text(font, "Y", contentX + 72, seedY + 5, Theme428.TEXT_MUTED, false);
            c.text(font, "Z", contentX + 134, seedY + 5, Theme428.TEXT_MUTED, false);

            int btnRowY = contentTop + 278;
            int bx = contentX;
            bx += drawSmallActionButton(c, bx, btnRowY, 82, 17, "Bloque mirado", mx, my) + 4;
            bx += drawSmallActionButton(c, bx, btnRowY, 80, 17, "Bajo mis pies", mx, my) + 4;
            drawSmallActionButton(c, bx, btnRowY, 102, 17, "Escanear contorno", mx, my);

            int infoY = contentTop + 302;
            if (formAreaPreviewCols > 0) {
                String dimShort = shortDimName(formAreaDimension);
                String info = formAreaPreviewCols + " cols \u00B7 " + dimShort
                    + (formAreaBlockId.isEmpty() ? "" : (" \u00B7 " + formAreaBlockId.replace("minecraft:", "")));
                c.text(font, Theme428.ellipsize(font, info, contentW - 84), contentX, infoY, 0xFF9DF0B4, false);
            } else {
                c.text(font, "Sin contorno escaneado", contentX, infoY, Theme428.TEXT_MUTED, false);
            }

            // 2D mini preview on the right
            int boxSize = 72;
            int boxX = contentX + contentW - boxSize;
            int boxY = contentTop + 254;
            Theme428.drawCard(c, boxX, boxY, boxSize, boxSize, 0xFF0A0A0D, Theme428.BORDER_BRIGHT);
            if (formAreaPreviewSize > 0 && formAreaPreviewGrid != null && formAreaPreviewGrid.length() == formAreaPreviewSize * formAreaPreviewSize) {
                int inner = boxSize - 4;
                for (int gy = 0; gy < formAreaPreviewSize; gy++) {
                    int y0 = boxY + 2 + (gy * inner) / formAreaPreviewSize;
                    int y1 = boxY + 2 + ((gy + 1) * inner) / formAreaPreviewSize;
                    for (int gx = 0; gx < formAreaPreviewSize; gx++) {
                        char ch = formAreaPreviewGrid.charAt(gy * formAreaPreviewSize + gx);
                        if (ch == '.') continue;
                        int x0 = boxX + 2 + (gx * inner) / formAreaPreviewSize;
                        int x1 = boxX + 2 + ((gx + 1) * inner) / formAreaPreviewSize;
                        int col = (ch == '#') ? Theme428.BRAND : 0xFF4BA378;
                        c.fill(x0, y0, Math.max(x0 + 1, x1), Math.max(y0 + 1, y1), col);
                    }
                }
            } else {
                c.centeredText(font, "2D", boxX + boxSize / 2, boxY + boxSize / 2 - 4, Theme428.TEXT_MUTED);
            }
        }

        if (sbPanelMode == SbPanelMode.CREATE) {
            int btnY = panelY + panelH - 64;
            boolean isStat = curCrit.contains(":");
            String box = (formFillFromStats && isStat) ? "[x] " : "[ ] ";
            String lbl = box + "Poblar con stats previas";
            int fw = font.width(lbl) + 14;
            boolean over = isStat && mx >= contentX && mx < contentX + fw && my >= btnY && my < btnY + 20;
            int bg = !isStat ? 0xFF121216 : (formFillFromStats ? 0xFF1A281E : (over ? Theme428.CARD_HOVER : Theme428.CARD_ALT_BG));
            int border = !isStat ? Theme428.BORDER_SUBTLE : (formFillFromStats ? 0xFF7AD694 : Theme428.BORDER_BRIGHT);
            int fg = !isStat ? Theme428.TEXT_MUTED : (formFillFromStats ? 0xFF9DF0B4 : Theme428.TEXT_PRIMARY);
            Theme428.drawCard(c, contentX, btnY, fw, 20, bg, border);
            c.text(font, lbl, contentX + 7, btnY + 6, fg);
        }
    }

    private int drawSmallActionButton(GuiGraphicsExtractor c, int x, int y, int w, int h, String label, int mx, int my) {
        boolean over = mx >= x && mx < x + w && my >= y && my < y + h;
        Theme428.drawCard(c, x, y, w, h, over ? 0xFF2B2B36 : 0xFF1A1A22,
            over ? Theme428.TEXT_PRIMARY : Theme428.BORDER_BRIGHT);
        c.text(font, label, x + (w - font.width(label)) / 2, y + (h - 8) / 2,
            over ? Theme428.TEXT_PRIMARY : Theme428.TEXT_SECONDARY);
        return w;
    }

    private static String shortDimName(String dim) {
        if ("minecraft:the_nether".equals(dim)) return "Nether";
        if ("minecraft:the_end".equals(dim)) return "End";
        return "Overworld";
    }

    private int drawTogglePill(GuiGraphicsExtractor c, int x, int y, String label, boolean on, int accent, int mx, int my) {
        int w = font.width(label) + 14;
        int h = 18;
        boolean over = mx >= x && mx < x + w && my >= y && my < y + h;
        int bg = on ? Theme428.lerpColor(0xFF18181E, accent, 0.20f) : (over ? Theme428.CARD_HOVER : Theme428.CARD_ALT_BG);
        int border = on ? accent : Theme428.BORDER_SUBTLE;
        int fg = on ? Theme428.TEXT_PRIMARY : Theme428.TEXT_MUTED;
        Theme428.drawCard(c, x, y, w, h, bg, border);
        c.text(font, label, x + 7, y + 5, fg);
        return w;
    }

    private boolean handleScoreboardFormClick(double mx, double my) {
        int contentTop = panelY + 44;
        int contentX = panelX + SIDEBAR_W + 10;
        int contentW = panelW - SIDEBAR_W - 22;

        int pillY = contentTop + 90;
        if (my >= pillY && my < pillY + 15) {
            int px = contentX;
            for (String[] preset : CRITERION_PRESETS) {
                int pw = font.width(preset[0]) + 10;
                if (mx >= px && mx < px + pw) {
                    if (sbCriterionField != null) {
                        if (sbNameField != null) sbNameField.setFocused(false);
                        sbCriterionField.setValue(preset[1]);
                        sbCriterionField.moveCursorToEnd(false);
                        boolean keepFocus = preset[1].endsWith(".");
                        sbCriterionField.setFocused(keepFocus);
                        if (!keepFocus && getFocused() == sbCriterionField) {
                            setFocused(null);
                        }
                    }
                    return true;
                }
                px += pw + 4;
            }
        }

        if (sbPanelMode == SbPanelMode.CREATE) {
            int btnY = panelY + panelH - 64;
            String curCrit = sbCriterionField != null ? sbCriterionField.getValue().trim() : "";
            if (curCrit.contains(":") && my >= btnY && my < btnY + 20) {
                String box = formFillFromStats ? "[x] " : "[ ] ";
                int fw = font.width(box + "Poblar con stats previas") + 14;
                if (mx >= contentX && mx < contentX + fw) {
                    formFillFromStats = !formFillFromStats;
                    return true;
                }
            }
        }

        int dispLabelY = formDisplayLabelY(contentTop);
        int aliasLabelY = dispLabelY + 49;
        int slotX = contentX + 162;
        int slotPillY = aliasLabelY + 11;
        if (my >= slotPillY && my < slotPillY + 18) {
            int sx = slotX;
            for (String opt : SLOT_OPTIONS) {
                int sw = font.width(opt) + 14;
                if (mx >= sx && mx < sx + sw) {
                    if (!formSlots.remove(opt)) {
                        formSlots.add(opt);
                    }
                    return true;
                }
                sx += sw + 4;
            }
        }

        int totalLabelY = aliasLabelY + 37;
        int ty = totalLabelY + 11;
        if (my >= ty && my < ty + 18) {
            int wTot = font.width("Total: " + (formTotalEnabled ? "ON" : "OFF")) + 14;
            if (mx >= contentX && mx < contentX + wTot) {
                formTotalEnabled = !formTotalEnabled;
                return true;
            }
            int tx = contentX + 108;
            int wHum = font.width("Humans") + 14;
            if (mx >= tx && mx < tx + wHum) {
                formTotalHumans = !formTotalHumans;
                return true;
            }
            tx += wHum + 4;
            int wBot = font.width("Bots") + 14;
            if (mx >= tx && mx < tx + wBot) {
                formTotalBots = !formTotalBots;
                return true;
            }
            tx += wBot + 4;
            int wUnk = font.width("Unknown") + 14;
            if (mx >= tx && mx < tx + wUnk) {
                formTotalUnknown = !formTotalUnknown;
                return true;
            }
        }

        int areaHeaderY = contentTop + 233;
        if (my >= areaHeaderY && my < areaHeaderY + 16) {
            int amx = contentX + font.width("Scoreboard de área") + 8;
            for (String[] modeOpt : AREA_MODES) {
                int mw = font.width(modeOpt[1]) + 10;
                if (mx >= amx && mx < amx + mw) {
                    if (!modeOpt[0].equals(formAreaMode)) {
                        formAreaMode = modeOpt[0];
                        if ("RECTANGLE".equals(formAreaMode) && minecraft != null && minecraft.player != null) {
                            formAreaDimension = minecraft.player.level().dimension().identifier().toString();
                        }
                        init();
                    }
                    return true;
                }
                amx += mw + 4;
            }
        }

        if ("RECTANGLE".equals(formAreaMode)) {
            int dimY = contentTop + 254;
            if (my >= dimY && my < dimY + 16) {
                int dx = contentX + font.width("Dim:") + 6;
                for (String[] dimOpt : AREA_DIMENSIONS) {
                    int dw = font.width(dimOpt[1]) + 10;
                    if (mx >= dx && mx < dx + dw) {
                        formAreaDimension = dimOpt[0];
                        return true;
                    }
                    dx += dw + 4;
                }
            }
            int rectY = contentTop + 278;
            if (my >= rectY + 1 && my < rectY + 17 && minecraft != null && minecraft.player != null) {
                if (mx >= contentX + 150 && mx < contentX + 186) {
                    if (areaX1Field != null) areaX1Field.setValue(String.valueOf(minecraft.player.getBlockX()));
                    if (areaZ1Field != null) areaZ1Field.setValue(String.valueOf(minecraft.player.getBlockZ()));
                    formAreaDimension = minecraft.player.level().dimension().identifier().toString();
                    return true;
                }
                int x2Start = contentX + 196;
                if (mx >= x2Start + 150 && mx < x2Start + 186) {
                    if (areaX2Field != null) areaX2Field.setValue(String.valueOf(minecraft.player.getBlockX()));
                    if (areaZ2Field != null) areaZ2Field.setValue(String.valueOf(minecraft.player.getBlockZ()));
                    formAreaDimension = minecraft.player.level().dimension().identifier().toString();
                    return true;
                }
            }
        } else if ("CUSTOM".equals(formAreaMode)) {
            int btnRowY = contentTop + 278;
            if (my >= btnRowY && my < btnRowY + 17) {
                int bx = contentX;
                if (mx >= bx && mx < bx + 82) {
                    if (minecraft != null && minecraft.hitResult instanceof BlockHitResult hit
                        && minecraft.hitResult.getType() == HitResult.Type.BLOCK) {
                        BlockPos pos = hit.getBlockPos();
                        if (areaSeedXField != null) areaSeedXField.setValue(String.valueOf(pos.getX()));
                        if (areaSeedYField != null) areaSeedYField.setValue(String.valueOf(pos.getY()));
                        if (areaSeedZField != null) areaSeedZField.setValue(String.valueOf(pos.getZ()));
                        statusMessage = "Bloque mirado: " + pos.getX() + ", " + pos.getY() + ", " + pos.getZ();
                        statusError = false;
                    } else {
                        statusMessage = "No estás mirando ningún bloque.";
                        statusError = true;
                    }
                    return true;
                }
                bx += 86;
                if (mx >= bx && mx < bx + 80) {
                    if (minecraft != null && minecraft.player != null) {
                        BlockPos pos = minecraft.player.blockPosition().below();
                        if (areaSeedXField != null) areaSeedXField.setValue(String.valueOf(pos.getX()));
                        if (areaSeedYField != null) areaSeedYField.setValue(String.valueOf(pos.getY()));
                        if (areaSeedZField != null) areaSeedZField.setValue(String.valueOf(pos.getZ()));
                        statusMessage = "Bajo tus pies: " + pos.getX() + ", " + pos.getY() + ", " + pos.getZ();
                        statusError = false;
                    }
                    return true;
                }
                bx += 84;
                if (mx >= bx && mx < bx + 102) {
                    if (areaSeedXField == null || areaSeedYField == null || areaSeedZField == null
                        || areaSeedXField.getValue().trim().isEmpty()
                        || areaSeedYField.getValue().trim().isEmpty()
                        || areaSeedZField.getValue().trim().isEmpty()) {
                        statusMessage = "Indica X, Y, Z de un bloque del contorno.";
                        statusError = true;
                        return true;
                    }
                    try {
                        ScanContourRequest scanReq = new ScanContourRequest();
                        scanReq.x = Integer.parseInt(areaSeedXField.getValue().trim());
                        scanReq.y = Integer.parseInt(areaSeedYField.getValue().trim());
                        scanReq.z = Integer.parseInt(areaSeedZField.getValue().trim());
                        statusMessage = "Escaneando contorno…";
                        statusError = false;
                        ClientPlayNetworking.send(new StatsRegistryActionPayload("scan_area_contour", "", GSON.toJson(scanReq)));
                    } catch (NumberFormatException ex) {
                        statusMessage = "Coordenadas X, Y, Z inválidas.";
                        statusError = true;
                    }
                    return true;
                }
            }
        }
        return false;
    }

    private List<String> criterionSuggestions() {
        if (sbCriterionField == null) return List.of();
        String raw = sbCriterionField.getValue().trim().toLowerCase(Locale.ROOT);
        if (raw.isEmpty()) return List.of();

        List<String> out = new ArrayList<>();
        if (raw.startsWith("minecraft.mined:")) {
            String q = raw.substring("minecraft.mined:".length()).replace("minecraft.", "");
            for (var id : BuiltInRegistries.BLOCK.keySet()) {
                String path = id.getPath();
                if (q.isEmpty() || path.contains(q)) {
                    out.add("minecraft.mined:minecraft." + path);
                }
            }
        } else if (raw.startsWith("minecraft.used:") || raw.startsWith("minecraft.crafted:")
            || raw.startsWith("minecraft.broken:") || raw.startsWith("minecraft.picked_up:")
            || raw.startsWith("minecraft.dropped:")) {
            int colon = raw.indexOf(':');
            String prefix = raw.substring(0, colon + 1);
            String q = raw.substring(colon + 1).replace("minecraft.", "");
            for (var id : BuiltInRegistries.ITEM.keySet()) {
                String path = id.getPath();
                if (q.isEmpty() || path.contains(q)) {
                    out.add(prefix + "minecraft." + path);
                }
            }
        } else if (raw.startsWith("minecraft.killed:") || raw.startsWith("minecraft.killed_by:")) {
            int colon = raw.indexOf(':');
            String prefix = raw.substring(0, colon + 1);
            String q = raw.substring(colon + 1).replace("minecraft.", "");
            for (var id : BuiltInRegistries.ENTITY_TYPE.keySet()) {
                String path = id.getPath();
                if (q.isEmpty() || path.contains(q)) {
                    out.add(prefix + "minecraft." + path);
                }
            }
        } else if (raw.startsWith("minecraft.custom:")) {
            String q = raw.substring("minecraft.custom:".length()).replace("minecraft.", "");
            for (var id : BuiltInRegistries.CUSTOM_STAT.keySet()) {
                String path = id.getPath();
                if (q.isEmpty() || path.contains(q)) {
                    out.add("minecraft.custom:minecraft." + path);
                }
            }
        } else {
            String[] basics = {
                "carpet428:dig_all", "carpet428:placed_blocks",
                "dummy", "trigger", "health", "deathCount", "playerKillCount",
                "totalKillCount", "armor", "food", "air", "xp", "level",
                "minecraft.mined:minecraft.", "minecraft.used:minecraft.",
                "minecraft.crafted:minecraft.", "minecraft.killed:minecraft.",
                "minecraft.custom:minecraft."
            };
            for (String b : basics) {
                if (b.toLowerCase(Locale.ROOT).contains(raw) && !b.equalsIgnoreCase(raw)) {
                    out.add(b);
                }
            }
        }
        out.sort(String.CASE_INSENSITIVE_ORDER);
        if (out.size() == 1 && out.get(0).equalsIgnoreCase(raw)) {
            return List.of();
        }
        return out;
    }

    private void renderCriterionSuggestions(GuiGraphicsExtractor c, int mx, int my) {
        List<String> suggestions = criterionSuggestions();
        if (suggestions.isEmpty() || sbCriterionField == null) return;
        int visible = Math.min(8, suggestions.size());
        int maxScroll = Math.max(0, suggestions.size() - visible);
        criterionSugScroll = Math.max(0, Math.min(maxScroll, criterionSugScroll));

        int x = sbCriterionField.boxX();
        int y = sbCriterionField.boxY() + 19;
        int w = sbCriterionField.getWidth() + 12;
        int rowH = 14;
        int h = visible * rowH + 2;
        c.fill(x, y, x + w, y + h, 0xFF0B0B0F);
        c.outline(x, y, w, h, Theme428.BORDER_BRIGHT);

        int textMaxW = maxScroll > 0 ? (w - 16) : (w - 10);
        int rowRight = maxScroll > 0 ? (x + w - 9) : (x + w - 1);
        for (int i = 0; i < visible; i++) {
            int idx = criterionSugScroll + i;
            int ry = y + 1 + i * rowH;
            boolean over = mx >= x + 1 && mx < rowRight && my >= ry && my < ry + rowH;
            if (over) {
                c.fill(x + 1, ry, rowRight, ry + rowH, Theme428.CARD_HOVER);
            }
            String shown = Theme428.ellipsize(font, suggestions.get(idx), textMaxW);
            c.text(font, shown, x + 5, ry + 3, over ? Theme428.TEXT_PRIMARY : Theme428.TEXT_SECONDARY, false);
        }
        if (maxScroll > 0) {
            Theme428.drawScrollbar(c, x + w - 6, y + 2, y + h - 2, suggestions.size(), visible, criterionSugScroll, draggingCriterionScrollbar);
        }
    }

    private boolean handleCriterionSuggestionClick(double mx, double my) {
        if (sbCriterionField == null || !sbCriterionField.isFocused()) return false;
        List<String> suggestions = criterionSuggestions();
        if (suggestions.isEmpty()) return false;
        int visible = Math.min(8, suggestions.size());
        int maxScroll = Math.max(0, suggestions.size() - visible);
        criterionSugScroll = Math.max(0, Math.min(maxScroll, criterionSugScroll));

        int x = sbCriterionField.boxX();
        int y = sbCriterionField.boxY() + 19;
        int w = sbCriterionField.getWidth() + 12;
        int rowH = 14;
        int h = visible * rowH + 2;
        if (mx < x || mx >= x + w || my < y || my >= y + h) return false;

        if (maxScroll > 0 && mx >= x + w - 9) {
            draggingCriterionScrollbar = true;
            double frac = Math.max(0.0, Math.min(1.0, (my - (y + 2)) / Math.max(1.0, h - 4)));
            criterionSugScroll = (int) Math.round(frac * maxScroll);
            return true;
        }

        int idx = criterionSugScroll + (int) ((my - y - 1) / rowH);
        if (idx >= 0 && idx < suggestions.size()) {
            sbCriterionField.setValue(suggestions.get(idx));
            sbCriterionField.moveCursorToEnd(false);
            sbCriterionField.setFocused(false);
            if (getFocused() == sbCriterionField) {
                setFocused(null);
            }
            criterionSugScroll = 0;
            return true;
        }
        return false;
    }


    private void startInlineScoreEdit(String owner, int currentScore) {
        editingScoreOwner = owner;
        if (inlineScoreField != null) {
            inlineScoreField.setValue(String.valueOf(currentScore));
            inlineScoreField.setVisible(true);
            setFocused(inlineScoreField);
            inlineScoreField.setFocused(true);
            inlineScoreField.moveCursorToEnd(false);
        }
    }

    private void clearInlineScoreEdit() {
        editingScoreOwner = null;
        if (inlineScoreField != null) {
            inlineScoreField.setVisible(false);
            inlineScoreField.setFocused(false);
        }
    }

    private void commitInlineScoreEdit() {
        if (editingScoreOwner == null || inlineScoreField == null) return;
        ScoreboardObjectiveSnapshot selected = selectedObjectiveSnapshot();
        if (selected == null) {
            clearInlineScoreEdit();
            return;
        }
        String raw = inlineScoreField.getValue().trim().replace(",", "");
        int nextScore;
        try {
            nextScore = Integer.parseInt(raw);
        } catch (NumberFormatException ex) {
            statusMessage = "Número inválido: " + inlineScoreField.getValue();
            statusError = true;
            return;
        }
        SetScoreRequest req = new SetScoreRequest();
        req.objective = selected.name;
        req.owner = editingScoreOwner;
        req.score = nextScore;
        statusMessage = "Actualizando score de " + editingScoreOwner + "…";
        statusError = false;
        clearInlineScoreEdit();
        ClientPlayNetworking.send(new StatsRegistryActionPayload("set_score", "", GSON.toJson(req)));
    }
}
