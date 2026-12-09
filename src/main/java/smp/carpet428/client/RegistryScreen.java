package smp.carpet428.client;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import java.lang.reflect.Type;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.entity.EntityType;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.item.SpawnEggItem;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import org.lwjgl.glfw.GLFW;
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
import smp.carpet428.network.StatsNetworking.ItemSlotSnapshot;
import smp.carpet428.network.StatsNetworking.AccountSideSnapshot;
import smp.carpet428.network.StatsNetworking.MigrationCheckResult;
import smp.carpet428.network.StatsNetworking.NameLookupResult;
import smp.carpet428.network.StatsNetworking.NameLookupSide;
import smp.carpet428.network.StatsNetworking.PlayerDetailSnapshot;
import smp.carpet428.network.StatsNetworking.PlayerStatSnapshot;
import smp.carpet428.network.StatsNetworking.RegistryEntrySnapshot;
import smp.carpet428.network.StatsNetworking.ScanContourRequest;
import smp.carpet428.network.StatsNetworking.ScoreboardEntrySnapshot;
import smp.carpet428.network.StatsNetworking.ScoreboardObjectiveSnapshot;
import smp.carpet428.network.StatsNetworking.SetScoreRequest;
import smp.carpet428.network.StatsNetworking.StatsSnapshot;
import smp.carpet428.network.StatsNetworking.UnexpectedFileSnapshot;
import smp.carpet428.network.StatsRegistryActionPayload;

public final class RegistryScreen extends UiScreen {
    private static final Gson GSON = new Gson();
    private static final DateTimeFormatter UNEXPECTED_TIME_FMT =
        DateTimeFormatter.ofPattern("dd/MM HH:mm").withZone(ZoneId.systemDefault());
    private static final int TAB_BAR_H = 0;
    private static final int SIDEBAR_W = 156;
    private static final int SIDEBAR_ROW_H = 18;
    private static final int CARD_H = 20;
    private static final int CARD_GAP = 2;
    private static final int ROW_STRIDE = CARD_H + CARD_GAP;
    private static final int UNEXPECTED_ROW_H = 40;
    private enum Tab {
        REGISTRY,
        UNEXPECTED,
        LOOKUP,
        GUIDE
    }

    private enum Filter {
        ALL("Todos"),
        HUMAN("Humanos"),
        BOT("Bots"),
        UNKNOWN("Sin clasificar"),
        ONLINE("Online"),
        OFFLINE("Offline"),
        NAMED("Con nombre"),
        UNNAMED("Sin nombre"),
        ANOMALY("Anomalías");

        final String label;

        Filter(String label) {
            this.label = label;
        }
    }

    private enum SortMode {
        NAME("Nombre"),
        UNNAMED_FIRST("Sin nombre"),
        TYPE("Tipo"),
        ORIGIN("Online/Offline"),
        ANOMALY("Anomalías"),
        ENDER_INV("Ender + Inv"),
        MINED("Minados"),
        CRAFTED("Crafteados"),
        PLAY_TIME("Horas jugadas");

        final String label;

        SortMode(String label) {
            this.label = label;
        }

        SortMode next() {
            SortMode[] vals = values();
            return vals[(ordinal() + 1) % vals.length];
        }
    }

    private List<RegistryEntrySnapshot> entries = List.of();
    private final Map<String, RegistryEntrySnapshot> entriesByUuid = new HashMap<>();
    private final List<String> displayOrder = new ArrayList<>();
    private boolean recomputeOrderOnNextSnapshot = true;
    private List<String> unexpectedFiles = List.of();
    private final Map<String, UnexpectedFileSnapshot> unexpectedDetailsByPath = new HashMap<>();
    private String armedPromotePath;
    private long armedPromoteUntilMs;
    private String inspectingPlayerUuid;
    private PlayerDetailSnapshot inspectingPlayerDetail;
    private String playerDetailSubtab = "STATS";
    private String playerStatCategory = "custom";
    private double playerDetailScroll, targetPlayerDetailScroll;
    private Map<Integer, ItemStack> inspectingInvStacks = new HashMap<>();
    private Map<Integer, ItemStack> inspectingEnderStacks = new HashMap<>();
    private UiTextField playerStatSearchField;
    private UiButton tpLastPosButton;
    private long armedTpLastPosUntilMs;
    private String migrateMode = "PREMIUM";
    private UiTextField migrateNameField;
    private String migrateTargetNameInput = "";
    private MigrationCheckResult migrationCheck;
    private boolean migrationChecking;
    private UiTextField lookupQueryField;
    private String lookupQueryInput = "";
    private boolean lookupQueryInFlight;
    private NameLookupResult lookupQueryResult;
    private String armedLookupDeleteUuid;
    private long armedLookupDeleteUntilMs;
    private String migrateDataChoice = "KEEP_A";
    private String migrateStatsChoice = "MERGE";
    private String migrateAdvChoice = "MERGE";
    private boolean lookupRunning;
    private int lookupDone;
    private int lookupTotal;
    private int lookupResolved;
    private Tab activeTab = Tab.REGISTRY;
    private Filter activeFilter = Filter.ALL;
    private SortMode activeSort = SortMode.NAME;

    private String statusMessage = "";
    private boolean statusError;

    private double listScroll, targetListScroll;
    private boolean draggingScrollbar;

    private UiTextField searchField;
    private UiButton sortButton;
    private UiButton lookupAllButton;
    private UiButton rescanButton;
    private UiButton healAnomaliesButton;
    private UiButton deleteAllButton;
    private String hoveredUnexpectedDelete;
    private String hoveredRowDeleteUuid;
    private String hoveredRowHealUuid;
    private String hoveredRowUuidTip;
    private String armedDeleteUuid;
    private long armedDeleteUntilMs;
    private long armedDeleteAllUntilMs;
    private UiButton archivosButton;
    private UiButton guideButton;
    private boolean healConfirmOpen;

    private static final int DANGER = 0xFFE56B6B;
    private static final int AMBER = 0xFFE8C07A;
    private static final int COL_TIME_W = 54;
    private static final int COL_NUM_W = 60;
    private static final int COL_TYPE_W = 78;
    private static final int COL_DEL_W = 18;
    private static final Filter[][] SIDEBAR_GROUPS = {
        {Filter.ALL, Filter.HUMAN, Filter.BOT, Filter.UNKNOWN},
        {Filter.ONLINE, Filter.OFFLINE},
        {Filter.ANOMALY, Filter.UNNAMED, Filter.NAMED}
    };
    private static final String[] SIDEBAR_GROUP_LABELS = {"Tipo", "Cuenta", "Revisar"};

    /** Botón de la cabecera que abre una vista; si ya está abierta, vuelve al registro. */
    private UiButton viewButton(int x, int w, String label, Tab tab) {
        boolean active = activeTab == tab;
        UiButton b = active
            ? UiButton.primary(x, panelY + 12, w, 20, label, btn -> switchView(Tab.REGISTRY))
            : UiButton.secondary(x, panelY + 12, w, 20, label, btn -> switchView(tab));
        addDrawableChild(b);
        return b;
    }

    private void switchView(Tab tab) {
        if (activeTab == tab) return;
        activeTab = tab;
        listScroll = targetListScroll = 0;
        healConfirmOpen = false;
        init();
    }

    /** Y de la fila de un filtro en la barra lateral agrupada. */
    private int sidebarRowY(Filter f) {
        int y = panelY + 44 + 8;
        for (int g = 0; g < SIDEBAR_GROUPS.length; g++) {
            y += 13;
            for (Filter it : SIDEBAR_GROUPS[g]) {
                if (it == f) return y;
                y += SIDEBAR_ROW_H;
            }
            y += 6;
        }
        return -1000;
    }

    private static String abbreviate(long v) {
        if (v < 0L) return "—";
        if (v < 10_000L) return String.valueOf(v);
        if (v < 1_000_000L) return String.format(Locale.US, "%.1f k", v / 1000.0);
        return String.format(Locale.US, "%.1f M", v / 1_000_000.0);
    }

    private static String typeLabel(String type) {
        return switch (type) {
            case "HUMAN" -> "HUMANO";
            case "BOT" -> "BOT";
            default -> "SIN CLASIF.";
        };
    }

    private static String anomalyChip(RegistryEntrySnapshot item) {
        List<String> missing = new ArrayList<>(3);
        if (!item.playerdata) missing.add("data");
        if (!item.stats) missing.add("stats");
        if (!item.advancements) missing.add("logros");
        if (missing.isEmpty()) return "anomalía";
        if (missing.size() == 3) return "sin archivos";
        return "falta " + String.join(", ", missing);
    }

    /** true si la próxima respuesta de Stats/Registro del servidor debe abrir esta pantalla (y no Stats). */
    public static boolean openNext;

    public static boolean consumeOpenNext() {
        boolean v = openNext;
        openNext = false;
        return v;
    }

    private String lastJson = "{}";

    public RegistryScreen(String json) {
        super(Text.literal("Registro"));
        applySnapshot(json);
    }

    private void openStats() {
        if (client == null) return;
        client.setScreen(new StatsScreen(lastJson));
        ClientPlayNetworking.send(new ScreenOpenRequestPayload("stats"));
    }

    public void replaceData(String json, String status, boolean error) {
        applySnapshot(json);
        if (status != null && !status.isEmpty()) {
            this.statusMessage = status;
            this.statusError = error;
        }
        if (lookupQueryResult != null) {
            syncLookupSideWithRegistry(lookupQueryResult.online);
            syncLookupSideWithRegistry(lookupQueryResult.offline);
            if (activeTab == Tab.LOOKUP) {
                init();
            }
        }
    }

    private void applySnapshot(String json) {
        try {
            StatsSnapshot snap = GSON.fromJson(json, StatsSnapshot.class);
            if (snap != null) {
                this.lastJson = json;
                this.entries = snap.entries != null ? snap.entries : List.of();
                this.unexpectedFiles = snap.unexpectedFiles != null ? snap.unexpectedFiles : List.of();
                this.unexpectedDetailsByPath.clear();
                if (snap.unexpectedDetails != null) {
                    for (UnexpectedFileSnapshot detail : snap.unexpectedDetails) {
                        if (detail != null && detail.path != null) {
                            this.unexpectedDetailsByPath.put(detail.path, detail);
                        }
                    }
                }
                this.lookupRunning = snap.lookupRunning;
                this.lookupDone = snap.lookupDone;
                this.lookupTotal = snap.lookupTotal;
                this.lookupResolved = snap.lookupResolved;
                this.entriesByUuid.clear();
                for (RegistryEntrySnapshot e : this.entries) {
                    if (e.uuid != null) {
                        this.entriesByUuid.put(e.uuid, e);
                    }
                }
                if (recomputeOrderOnNextSnapshot || displayOrder.isEmpty()) {
                    recomputeDisplayOrder();
                    recomputeOrderOnNextSnapshot = false;
                } else {
                    for (RegistryEntrySnapshot e : this.entries) {
                        if (e.uuid != null && !displayOrder.contains(e.uuid)) {
                            displayOrder.add(e.uuid);
                        }
                    }
                }
                return;
            }
        } catch (Exception ignored) {
        }
        this.entries = List.of();
        this.entriesByUuid.clear();
        this.displayOrder.clear();
        this.unexpectedFiles = List.of();
        this.unexpectedDetailsByPath.clear();
    }

    private void recomputeDisplayOrder() {
        Comparator<RegistryEntrySnapshot> byNameOrUuid = Comparator
            .comparing((RegistryEntrySnapshot e) -> e.name == null || e.name.isEmpty())
            .thenComparing(e -> (e.name == null || e.name.isEmpty()) ? e.uuid : e.name, String.CASE_INSENSITIVE_ORDER);
        Comparator<RegistryEntrySnapshot> byUnnamedFirst = Comparator
            .comparing((RegistryEntrySnapshot e) -> e.name != null && !e.name.isEmpty())
            .thenComparing(e -> (e.name == null || e.name.isEmpty()) ? e.uuid : e.name, String.CASE_INSENSITIVE_ORDER);
        Comparator<RegistryEntrySnapshot> comparator = switch (activeSort) {
            case NAME -> byNameOrUuid;
            case UNNAMED_FIRST -> byUnnamedFirst;
            case TYPE -> Comparator.comparingInt((RegistryEntrySnapshot e) -> switch (e.type) {
                case "HUMAN" -> 0;
                case "BOT" -> 1;
                default -> 2;
            }).thenComparing(byNameOrUuid);
            case ORIGIN -> Comparator.comparingInt((RegistryEntrySnapshot e) -> switch (e.uuidVersion) {
                case 4 -> 0;
                case 3 -> 1;
                default -> 2;
            }).thenComparing(byNameOrUuid);
            case ANOMALY -> Comparator.comparing((RegistryEntrySnapshot e) -> !e.anomaly).thenComparing(byNameOrUuid);
            case ENDER_INV -> byDescMetric(e -> (e.enderSlots < 0 && e.invSlots < 0)
                ? -1L
                : (Math.max(0, e.enderSlots) + Math.max(0, e.invSlots)), byNameOrUuid);
            case MINED -> byDescMetric(e -> e.mined, byNameOrUuid);
            case CRAFTED -> byDescMetric(e -> e.crafted, byNameOrUuid);
            case PLAY_TIME -> byDescMetric(e -> e.playTimeTicks, byNameOrUuid);
        };
        List<RegistryEntrySnapshot> sorted = new ArrayList<>(entries);
        sorted.sort(comparator);
        displayOrder.clear();
        for (RegistryEntrySnapshot e : sorted) {
            if (e.uuid != null) {
                displayOrder.add(e.uuid);
            }
        }
    }

    private static Comparator<RegistryEntrySnapshot> byDescMetric(
        java.util.function.ToLongFunction<RegistryEntrySnapshot> getter,
        Comparator<RegistryEntrySnapshot> tieBreaker
    ) {
        return Comparator
            .comparing((RegistryEntrySnapshot e) -> getter.applyAsLong(e) < 0L)
            .thenComparing(Comparator.comparingLong(getter).reversed())
            .thenComparing(tieBreaker);
    }

    @Override
    protected void init() {
        String prevQuery = searchField != null ? searchField.getText() : "";
        clearChildren();
        computePanel(Math.min(780, (int) (width * 0.88)), Math.min(470, (int) (height * 0.85)));

        int contentTop = panelY + 44 + TAB_BAR_H;
        searchField = null;
        sortButton = null;
        lookupAllButton = null;
        rescanButton = null;
        healAnomaliesButton = null;
        deleteAllButton = null;
        playerStatSearchField = null;

        // Cabecera: [?] [Consulta] [Archivos (n)] [Stats]  ×
        int hx = panelX + panelW - 34;
        int statsW = textRenderer.getWidth("Stats") + 20;
        hx -= statsW;
        addDrawableChild(UiButton.secondary(hx, panelY + 12, statsW, 20, "Stats", b -> openStats()));
        int filesW = textRenderer.getWidth("Archivos (9999)") + 16;
        hx -= filesW + 4;
        archivosButton = viewButton(hx, filesW, "Archivos (" + unexpectedFiles.size() + ")", Tab.UNEXPECTED);
        archivosButton.visible = !unexpectedFiles.isEmpty() || activeTab == Tab.UNEXPECTED;
        int lookW = textRenderer.getWidth("Consulta") + 20;
        hx -= lookW + 4;
        viewButton(hx, lookW, "Consulta", Tab.LOOKUP);
        hx -= 20 + 4;
        guideButton = viewButton(hx, 20, "?", Tab.GUIDE);

        if (activeTab == Tab.REGISTRY) {
            int contentX = panelX + SIDEBAR_W + 10;
            int contentW = panelW - SIDEBAR_W - 22;
            if (inspectingPlayerUuid != null) {
                addDrawableChild(UiButton.secondary(contentX, contentTop + 6, 62, 18, "\u2190 Volver", b -> closePlayerDetail()));
                addDrawableChild(
                    "STATS".equals(playerDetailSubtab)
                        ? UiButton.primary(contentX + 66, contentTop + 6, 78, 18, "Estadísticas", b -> {})
                        : UiButton.secondary(contentX + 66, contentTop + 6, 78, 18, "Estadísticas", b -> {
                            playerDetailSubtab = "STATS";
                            playerDetailScroll = targetPlayerDetailScroll = 0;
                            init();
                        })
                );
                addDrawableChild(
                    "INVENTORY".equals(playerDetailSubtab)
                        ? UiButton.primary(contentX + 148, contentTop + 6, 106, 18, "Inventario / Ender", b -> {})
                        : UiButton.secondary(contentX + 148, contentTop + 6, 106, 18, "Inventario / Ender", b -> {
                            playerDetailSubtab = "INVENTORY";
                            playerDetailScroll = targetPlayerDetailScroll = 0;
                            init();
                        })
                );
                addDrawableChild(
                    "MIGRATE".equals(playerDetailSubtab)
                        ? UiButton.primary(contentX + 258, contentTop + 6, 54, 18, "Migrar", b -> {})
                        : UiButton.secondary(contentX + 258, contentTop + 6, 54, 18, "Migrar", b -> {
                            playerDetailSubtab = "MIGRATE";
                            playerDetailScroll = targetPlayerDetailScroll = 0;
                            if (migrateTargetNameInput.isEmpty() && inspectingPlayerDetail != null && inspectingPlayerDetail.name != null) {
                                migrateTargetNameInput = inspectingPlayerDetail.name;
                            }
                            init();
                        })
                );
                boolean tpArmed = System.currentTimeMillis() < armedTpLastPosUntilMs;
                tpLastPosButton = tpArmed
                    ? UiButton.danger(contentX + contentW - 210, contentTop + 6, 98, 18, "Confirmar TP", b -> handleTpLastPosClick())
                    : UiButton.secondary(contentX + contentW - 210, contentTop + 6, 98, 18, "TP última pos.", b -> handleTpLastPosClick());
                tpLastPosButton.visible = inspectingPlayerDetail != null && inspectingPlayerDetail.hasLastPos;
                addDrawableChild(tpLastPosButton);
                addDrawableChild(UiButton.primary(contentX + contentW - 108, contentTop + 6, 108, 18, "Abrir editor inv.", b -> {
                    statusMessage = "Abriendo editor de inventario…";
                    statusError = false;
                    ClientPlayNetworking.send(new StatsRegistryActionPayload("open_player_inventory", inspectingPlayerUuid, ""));
                }));
                if ("STATS".equals(playerDetailSubtab)) {
                    playerStatSearchField = new UiTextField(textRenderer, contentX, contentTop + 28, contentW, 18, "Buscar estadística…");
                    playerStatSearchField.setMaxLength(64);
                    playerStatSearchField.setChangedListener(s -> {
                        targetPlayerDetailScroll = 0;
                        playerDetailScroll = 0;
                    });
                    addDrawableChild(playerStatSearchField);
                } else if ("MIGRATE".equals(playerDetailSubtab)) {
                    initMigrateSubtabWidgets(contentX, contentW, contentTop);
                }
            } else {
                int sortW = 132;
                int searchW = Math.max(100, contentW - sortW - 6);
                searchField = new UiTextField(textRenderer, contentX, contentTop + 8, searchW, 20, "Buscar nombre o UUID…");
                searchField.setMaxLength(80);
                searchField.setText(prevQuery);
                searchField.setChangedListener(s -> {
                    targetListScroll = 0;
                    listScroll = 0;
                });
                addDrawableChild(searchField);

                sortButton = UiButton.secondary(contentX + searchW + 6, contentTop + 8, sortW, 20, "Orden: " + activeSort.label, b -> {
                    activeSort = activeSort.next();
                    b.setLabel("Orden: " + activeSort.label);
                    recomputeDisplayOrder();
                    targetListScroll = 0;
                    listScroll = 0;
                });
                addDrawableChild(sortButton);
            }

            // Pie: [Re-escanear] [Consultar online] [Subsanar N…]
            int fby = panelY + panelH - 28;
            int healW = textRenderer.getWidth("Subsanar 9999…") + 16;
            int lookAllW = textRenderer.getWidth("Consultar online") + 20;
            int rescanW = textRenderer.getWidth("Re-escanear") + 20;
            int fbx = panelX + panelW - 12 - healW;
            int lookAllX = fbx - 4 - lookAllW;
            int rescanX = lookAllX - 4 - rescanW;
            lookupAllButton = UiButton.secondary(lookAllX, fby, lookAllW, 20,
                lookupRunning ? "Cancelar" : "Consultar online", b -> {
                    if (lookupRunning) {
                        ClientPlayNetworking.send(new StatsRegistryActionPayload("cancel_lookup_all", "", ""));
                    } else {
                        ClientPlayNetworking.send(new StatsRegistryActionPayload("lookup_all_online", "", ""));
                    }
                });
            addDrawableChild(lookupAllButton);

            rescanButton = UiButton.secondary(rescanX, fby, rescanW, 20, "Re-escanear", b -> {
                statusMessage = "Re-escaneando archivos…";
                statusError = false;
                armedDeleteUuid = null;
                recomputeOrderOnNextSnapshot = true;
                ClientPlayNetworking.send(new StatsRegistryActionPayload("rescan", "", ""));
            });
            addDrawableChild(rescanButton);

            int anomalies = countFor(Filter.ANOMALY);
            healAnomaliesButton = UiButton.primary(fbx, fby, healW, 20, "Subsanar " + anomalies + "…", b -> {
                if (countFor(Filter.ANOMALY) <= 0) return;
                healConfirmOpen = true;
            });
            healAnomaliesButton.visible = anomalies > 0;
            addDrawableChild(healAnomaliesButton);
        } else if (activeTab == Tab.UNEXPECTED) {
            deleteAllButton = UiButton.danger(panelX + panelW - 216, contentTop + 8, 98, 20, "Borrar todo", b -> {
                if (unexpectedFiles.isEmpty()) return;
                long now = System.currentTimeMillis();
                if (now > armedDeleteAllUntilMs) {
                    armedDeleteAllUntilMs = now + 4000L;
                    statusMessage = "Pulsa de nuevo para borrar los " + unexpectedFiles.size() + " archivos raros.";
                    statusError = true;
                    return;
                }
                armedDeleteAllUntilMs = 0L;
                statusMessage = "Borrando todos los archivos raros…";
                statusError = false;
                ClientPlayNetworking.send(new StatsRegistryActionPayload("delete_all_unexpected", "", ""));
            });
            deleteAllButton.visible = !unexpectedFiles.isEmpty();
            addDrawableChild(deleteAllButton);

            rescanButton = UiButton.secondary(panelX + panelW - 114, contentTop + 8, 102, 20, "Re-escanear", b -> {
                statusMessage = "Re-escaneando archivos…";
                statusError = false;
                ClientPlayNetworking.send(new StatsRegistryActionPayload("rescan", "", ""));
            });
            addDrawableChild(rescanButton);
        } else if (activeTab == Tab.LOOKUP) {
            initLookupTabWidgets(contentTop);
        }
    }

    private List<RegistryEntrySnapshot> filteredEntries() {
        String q = searchField != null ? searchField.getText().trim().toLowerCase(Locale.ROOT) : "";
        List<RegistryEntrySnapshot> out = new ArrayList<>();
        for (String uuid : displayOrder) {
            RegistryEntrySnapshot e = entriesByUuid.get(uuid);
            if (e == null || !matchesFilter(e)) continue;
            if (!q.isEmpty()) {
                String n = e.name != null ? e.name.toLowerCase(Locale.ROOT) : "";
                String u = e.uuid != null ? e.uuid.toLowerCase(Locale.ROOT) : "";
                if (!n.contains(q) && !u.contains(q)) continue;
            }
            out.add(e);
        }
        return out;
    }

    private boolean matchesFilter(RegistryEntrySnapshot e) {
        return switch (activeFilter) {
            case ALL -> true;
            case HUMAN -> "HUMAN".equals(e.type);
            case BOT -> "BOT".equals(e.type);
            case UNKNOWN -> "UNKNOWN".equals(e.type);
            case ONLINE -> e.uuidVersion == 4;
            case OFFLINE -> e.uuidVersion == 3;
            case NAMED -> e.name != null && !e.name.isEmpty();
            case UNNAMED -> e.name == null || e.name.isEmpty();
            case ANOMALY -> e.anomaly;
        };
    }

    private int countFor(Filter f) {
        int count = 0;
        for (RegistryEntrySnapshot e : entries) {
            switch (f) {
                case ALL -> count++;
                case HUMAN -> { if ("HUMAN".equals(e.type)) count++; }
                case BOT -> { if ("BOT".equals(e.type)) count++; }
                case UNKNOWN -> { if ("UNKNOWN".equals(e.type)) count++; }
                case ONLINE -> { if (e.uuidVersion == 4) count++; }
                case OFFLINE -> { if (e.uuidVersion == 3) count++; }
                case NAMED -> { if (e.name != null && !e.name.isEmpty()) count++; }
                case UNNAMED -> { if (e.name == null || e.name.isEmpty()) count++; }
                case ANOMALY -> { if (e.anomaly) count++; }
            }
        }
        return count;
    }

    private int countUnnamedOnline() {
        int count = 0;
        for (RegistryEntrySnapshot e : entries) {
            if (e.uuidVersion == 4 && (e.name == null || e.name.isEmpty())) {
                count++;
            }
        }
        return count;
    }

    private int tabBarY() {
        return panelY + 44;
    }

    private int listTop() {
        return switch (activeTab) {
            case GUIDE -> tabBarY() + TAB_BAR_H + 8;
            case REGISTRY -> tabBarY() + TAB_BAR_H + (inspectingPlayerUuid == null ? 50 : 34);
            default -> tabBarY() + TAB_BAR_H + 34;
        };
    }

    private int listBottom() {
        return panelY + panelH - 42;
    }

    private int maxListScrollPx(int count, int stride) {
        int viewH = Math.max(1, listBottom() - listTop());
        int totalH = Math.max(0, count * stride - (stride == ROW_STRIDE ? CARD_GAP : 0));
        return Math.max(0, totalH - viewH);
    }

    @Override
    public void render(DrawContext c, int mx, int my, float delta) {
        hoveredUnexpectedDelete = null;
        hoveredRowDeleteUuid = null;
        hoveredRowHealUuid = null;
        hoveredRowUuidTip = null;
        if (armedDeleteUuid != null && System.currentTimeMillis() > armedDeleteUntilMs) {
            armedDeleteUuid = null;
        }
        if (armedLookupDeleteUuid != null && System.currentTimeMillis() > armedLookupDeleteUntilMs) {
            armedLookupDeleteUuid = null;
            if (activeTab == Tab.LOOKUP) {
                init();
            }
        }
        int realMx = mx, realMy = my;
        if (healConfirmOpen) {
            mx = -10000;
            my = -10000;
        }
        renderBackground(c, mx, my, delta);

        long anomalyCount = entries.stream().filter(e -> e.anomaly).count();
        String title = switch (activeTab) {
            case REGISTRY -> "Registro";
            case UNEXPECTED -> "Registro · Archivos raros";
            case LOOKUP -> "Registro · Consulta";
            case GUIDE -> "Registro · Guía";
        };
        drawWindowFrame(c, title, "");
        int subX = Menu428Screen.isMenuChild(this) ? panelX + 10 + textRenderer.getWidth("← Menú") + 14 + 10 : panelX + 14;
        int subY = panelY + 25;
        String subA = entries.size() + " UUIDs";
        c.drawText(textRenderer, subA, subX, subY, Theme428.TEXT_SECONDARY, false);
        subX += textRenderer.getWidth(subA);
        if (anomalyCount > 0) {
            String sep = "  ·  ";
            c.drawText(textRenderer, sep, subX, subY, Theme428.TEXT_MUTED, false);
            subX += textRenderer.getWidth(sep);
            String subB = anomalyCount + (anomalyCount == 1 ? " anomalía" : " anomalías");
            c.drawText(textRenderer, subB, subX, subY, DANGER, false);
            subX += textRenderer.getWidth(subB);
        }
        if (activeTab != Tab.REGISTRY) {
            String back = "  ·  Esc o el botón activo para volver";
            c.drawText(textRenderer, back, subX, subY, Theme428.TEXT_MUTED, false);
        }
        drawCloseButton(c, mx, my);

        if (archivosButton != null) {
            archivosButton.setLabel("Archivos (" + unexpectedFiles.size() + ")");
            archivosButton.visible = !unexpectedFiles.isEmpty() || activeTab == Tab.UNEXPECTED;
        }

        if (activeTab == Tab.GUIDE) {
            renderGuideTab(c, delta);
        } else if (activeTab == Tab.REGISTRY) {
            renderRegistryTab(c, mx, my, delta);
        } else if (activeTab == Tab.LOOKUP) {
            renderLookupTab(c, mx, my);
        } else {
            renderUnexpectedTab(c, mx, my, delta);
        }

        // Pie
        int footerY = panelY + panelH - 36;
        Theme428.drawFooter(c, panelX, footerY, panelW, panelY + panelH);
        int textRight = panelX + panelW - 12;
        if (activeTab == Tab.REGISTRY && rescanButton != null) {
            textRight = rescanButton.getX() - 10;
        }
        int textMaxW = Math.max(60, textRight - (panelX + 14));
        if (lookupRunning && lookupTotal > 0) {
            float ratio = (float) lookupDone / Math.max(1, lookupTotal);
            int pct = Math.round(ratio * 100f);
            String progTxt = "Mojang: " + lookupDone + "/" + lookupTotal + " (" + pct + "%) · " + lookupResolved + " ok";
            c.drawText(textRenderer, Theme428.ellipsize(textRenderer, progTxt, textMaxW), panelX + 14, footerY + 9, Theme428.TEXT_PRIMARY, false);
            Theme428.drawProgressBar(c, panelX + 14, footerY + 22, Math.min(textMaxW, 220), 5, ratio, Theme428.ACCENT_GOLD);
        } else if (!statusMessage.isEmpty()) {
            int col = statusError ? DANGER : Theme428.TEXT_SECONDARY;
            c.drawText(textRenderer, Theme428.ellipsize(textRenderer, statusMessage, textMaxW), panelX + 14, footerY + 14, col, false);
        } else {
            String hint = switch (activeTab) {
                case GUIDE -> "Guía rápida de administración del registro";
                case REGISTRY -> inspectingPlayerUuid != null
                    ? "Esc o ← Volver para regresar a la lista"
                    : "Clic en una fila para ver el detalle · clic en el tipo para cambiarlo";
                case UNEXPECTED -> "Archivos fuera de formato <uuid>.dat / <uuid>.json";
                case LOOKUP -> "Busca un nick para ver su UUID Online (v4) y Offline (v3)";
            };
            c.drawText(textRenderer, Theme428.ellipsize(textRenderer, hint, textMaxW), panelX + 14, footerY + 14, Theme428.TEXT_MUTED, false);
        }

        if (lookupAllButton != null) {
            if (lookupRunning) {
                lookupAllButton.setLabel("Cancelar");
                lookupAllButton.setVariant(UiButton.Variant.DANGER);
                lookupAllButton.visible = true;
            } else {
                lookupAllButton.setLabel("Consultar online");
                lookupAllButton.setVariant(UiButton.Variant.SECONDARY);
                lookupAllButton.visible = countUnnamedOnline() > 0;
            }
        }
        if (healAnomaliesButton != null) {
            int n = countFor(Filter.ANOMALY);
            healAnomaliesButton.visible = n > 0;
            healAnomaliesButton.setLabel("Subsanar " + n + "…");
        }
        if (deleteAllButton != null) {
            deleteAllButton.visible = !unexpectedFiles.isEmpty();
            deleteAllButton.setLabel(System.currentTimeMillis() < armedDeleteAllUntilMs ? "¿Confirmar?" : "Borrar todo");
        }

        super.render(c, mx, my, delta);
        if (searchField != null) {
            searchField.renderBox(c, searchField.boxX(), searchField.boxY(), searchField.getWidth() + 12, 20, mx, my, delta);
        }
        if (playerStatSearchField != null) {
            playerStatSearchField.renderBox(c, playerStatSearchField.boxX(), playerStatSearchField.boxY(), playerStatSearchField.getWidth() + 12, 18, mx, my, delta);
        }

        if (healConfirmOpen) {
            renderHealConfirm(c, realMx, realMy);
            return;
        }

        if (isCloseButtonHit(mx, my)) {
            c.drawTooltip(textRenderer, Text.literal("Cerrar"), mx, my);
        } else if (guideButton != null && guideButton.isHovered()) {
            c.drawTooltip(textRenderer, Text.literal("Guía"), mx, my);
        } else if (sortButton != null && sortButton.isHovered()) {
            c.drawTooltip(textRenderer, Text.literal("Cambiar orden"), mx, my);
        } else if (lookupAllButton != null && lookupAllButton.visible && lookupAllButton.isHovered()) {
            String tip = lookupRunning
                ? "Cancelar consulta masiva en curso"
                : ("Consultar en Mojang los " + countUnnamedOnline() + " UUIDs online sin nombre");
            c.drawTooltip(textRenderer, Text.literal(tip), mx, my);
        } else if (deleteAllButton != null && deleteAllButton.visible && deleteAllButton.isHovered()) {
            c.drawTooltip(textRenderer, Text.literal("Borra todos los archivos raros (pide confirmación)"), mx, my);
        } else if (activeTab == Tab.REGISTRY && hoveredRowHealUuid != null) {
            List<Text> tip = List.of(
                Text.literal("Clic para subsanar esta UUID:"),
                Text.literal("• Restaura .dat_old si falta .dat"),
                Text.literal("• Crea stats y advancements vacíos si existe .dat"),
                Text.literal("• No inventa inventarios ni .dat desde cero"),
                Text.literal("• No aplica si el jugador o bot está conectado")
            );
            c.drawTooltip(textRenderer, tip, mx, my);
        } else if (activeTab == Tab.REGISTRY && hoveredRowDeleteUuid != null) {
            String tip = hoveredRowDeleteUuid.equals(armedDeleteUuid)
                ? "Clic de nuevo para BORRAR la entrada y sus archivos"
                : "Borrar entrada y archivos (pide confirmación)";
            c.drawTooltip(textRenderer, Text.literal(tip), mx, my);
        } else if (activeTab == Tab.REGISTRY && hoveredRowUuidTip != null) {
            c.drawTooltip(textRenderer, Text.literal(hoveredRowUuidTip).formatted(Formatting.GRAY), mx, my);
        } else if (activeTab == Tab.UNEXPECTED && hoveredUnexpectedDelete != null) {
            c.drawTooltip(textRenderer, Text.literal("Borrar " + hoveredUnexpectedDelete), mx, my);
        }
    }

    private int[] healConfirmBox() {
        int w = Math.min(340, panelW - 40);
        List<RegistryEntrySnapshot> list = anomalyEntries();
        int shown = Math.min(8, list.size());
        int h = 30 + 4 * 11 + 8 + shown * 11 + (list.size() > shown ? 11 : 0) + 34;
        int x = panelX + (panelW - w) / 2;
        int y = panelY + (panelH - h) / 2;
        return new int[]{x, y, w, h};
    }

    private List<RegistryEntrySnapshot> anomalyEntries() {
        List<RegistryEntrySnapshot> out = new ArrayList<>();
        for (RegistryEntrySnapshot e : entries) {
            if (e.anomaly) out.add(e);
        }
        return out;
    }

    private void renderHealConfirm(DrawContext c, int mx, int my) {
        c.createNewRootLayer();
        c.fill(panelX, panelY, panelX + panelW, panelY + panelH, 0x88000000);
        int[] b = healConfirmBox();
        int x = b[0], y = b[1], w = b[2], h = b[3];
        Theme428.drawCard(c, x, y, w, h, Theme428.HEADER_BG, Theme428.BORDER_BRIGHT);
        List<RegistryEntrySnapshot> list = anomalyEntries();
        c.drawTextWithShadow(textRenderer, "Subsanar " + list.size() + (list.size() == 1 ? " anomalía" : " anomalías"), x + 10, y + 10, Theme428.TEXT_PRIMARY);
        int ty = y + 26;
        String[] rules = {
            "• Restaura .dat_old si falta .dat",
            "• Crea stats y advancements vacíos si existe .dat",
            "• No inventa inventarios ni .dat desde cero",
            "• Omite jugadores o bots conectados"
        };
        for (String r : rules) {
            c.drawText(textRenderer, r, x + 10, ty, Theme428.TEXT_SECONDARY, false);
            ty += 11;
        }
        ty += 6;
        int shown = Math.min(8, list.size());
        for (int i = 0; i < shown; i++) {
            RegistryEntrySnapshot e = list.get(i);
            String who = (e.name != null && !e.name.isEmpty()) ? e.name : e.uuid.substring(0, Math.min(8, e.uuid.length())) + "…";
            String chip = anomalyChip(e);
            int chipW = textRenderer.getWidth(chip);
            c.drawText(textRenderer, Theme428.ellipsize(textRenderer, who, w - 30 - chipW), x + 14, ty, Theme428.TEXT_PRIMARY, false);
            c.drawText(textRenderer, chip, x + w - 12 - chipW, ty, DANGER, false);
            ty += 11;
        }
        if (list.size() > shown) {
            c.drawText(textRenderer, "… y " + (list.size() - shown) + " más", x + 14, ty, Theme428.TEXT_MUTED, false);
        }
        drawPopupButton(c, x + w - 10 - 84, y + h - 28, 84, "Subsanar", true, mx, my);
        drawPopupButton(c, x + w - 10 - 84 - 6 - 72, y + h - 28, 72, "Cancelar", false, mx, my);
    }

    private void drawPopupButton(DrawContext c, int x, int y, int w, String label, boolean primary, int mx, int my) {
        boolean hover = mx >= x && mx < x + w && my >= y && my < y + 20;
        int bg = primary ? (hover ? 0xFFFFFFFF : 0xFFE6E6E6) : (hover ? Theme428.CARD_HOVER : Theme428.CARD_BG);
        int fg = primary ? 0xFF111111 : Theme428.TEXT_PRIMARY;
        Theme428.drawCard(c, x, y, w, 20, bg, primary ? 0xFFFFFFFF : Theme428.BORDER_BRIGHT);
        c.drawText(textRenderer, label, x + (w - textRenderer.getWidth(label)) / 2, y + 6, fg, false);
    }

    /** Clic con el diálogo de subsanar abierto; siempre consume el clic. */
    private boolean clickHealConfirm(double mx, double my) {
        int[] b = healConfirmBox();
        int x = b[0], y = b[1], w = b[2], h = b[3];
        int by = y + h - 28;
        if (my >= by && my < by + 20) {
            int okX = x + w - 10 - 84;
            if (mx >= okX && mx < okX + 84) {
                healConfirmOpen = false;
                statusMessage = "Subsanando anomalías…";
                statusError = false;
                armedDeleteUuid = null;
                ClientPlayNetworking.send(new StatsRegistryActionPayload("heal_anomalies", "", ""));
                return true;
            }
            int cancelX = okX - 6 - 72;
            if (mx >= cancelX && mx < cancelX + 72) {
                healConfirmOpen = false;
                return true;
            }
        }
        if (mx < x || mx >= x + w || my < y || my >= y + h) {
            healConfirmOpen = false;
        }
        return true;
    }

    private void renderRegistryTab(DrawContext c, int mx, int my, float delta) {
        int topY = tabBarY() + TAB_BAR_H;
        int footerY = panelY + panelH - 36;

        // Barra lateral agrupada
        c.fill(panelX + 1, topY, panelX + SIDEBAR_W, footerY, Theme428.SIDEBAR_BG);
        c.fill(panelX + SIDEBAR_W, topY, panelX + SIDEBAR_W + 1, footerY, Theme428.BORDER_SUBTLE);
        for (int g = 0; g < SIDEBAR_GROUPS.length; g++) {
            int gy = sidebarRowY(SIDEBAR_GROUPS[g][0]) - 11;
            c.drawText(textRenderer, SIDEBAR_GROUP_LABELS[g].toUpperCase(Locale.ROOT), panelX + 10, gy, Theme428.TEXT_MUTED, false);
            for (Filter f : SIDEBAR_GROUPS[g]) {
                int ry = sidebarRowY(f);
                boolean sel = f == activeFilter;
                boolean hover = mx >= panelX + 4 && mx < panelX + SIDEBAR_W - 4 && my >= ry && my < ry + SIDEBAR_ROW_H - 2;
                if (sel) {
                    c.fill(panelX + 4, ry, panelX + SIDEBAR_W - 4, ry + SIDEBAR_ROW_H - 2, Theme428.CARD_SELECTED);
                    c.fill(panelX + 4, ry, panelX + 6, ry + SIDEBAR_ROW_H - 2, f == Filter.ANOMALY ? DANGER : Theme428.ACCENT_GOLD);
                } else if (hover) {
                    c.fill(panelX + 4, ry, panelX + SIDEBAR_W - 4, ry + SIDEBAR_ROW_H - 2, Theme428.CARD_HOVER);
                }
                int cnt = countFor(f);
                boolean alert = f == Filter.ANOMALY && cnt > 0;
                String countStr = String.valueOf(cnt);
                int countW = textRenderer.getWidth(countStr);
                int labelCol = alert ? DANGER : (sel ? Theme428.TEXT_PRIMARY : Theme428.TEXT_SECONDARY);
                c.drawText(textRenderer, f.label, panelX + 12, ry + 5, labelCol, false);
                c.drawText(textRenderer, countStr, panelX + SIDEBAR_W - 10 - countW, ry + 5, alert ? DANGER : Theme428.TEXT_MUTED, false);
            }
        }

        if (inspectingPlayerUuid != null) {
            renderPlayerDetail(c, mx, my, delta);
            if (tpLastPosButton != null && tpLastPosButton.visible && tpLastPosButton.isHovered() && inspectingPlayerDetail != null && inspectingPlayerDetail.hasLastPos) {
                List<Text> tip = new ArrayList<>();
                tip.add(Text.literal("Última posición registrada").formatted(Formatting.AQUA));
                tip.add(Text.literal(String.format(Locale.ROOT, "%s · %.1f, %.1f, %.1f",
                    inspectingPlayerDetail.lastDimension,
                    inspectingPlayerDetail.lastX,
                    inspectingPlayerDetail.lastY,
                    inspectingPlayerDetail.lastZ)).formatted(Formatting.GRAY));
                if (client != null && client.player != null && !client.player.isCreative() && !client.player.isSpectator()) {
                    tip.add(Text.literal("Estás en Survival: pedirá confirmación.").formatted(Formatting.YELLOW));
                }
                c.drawTooltip(textRenderer, tip, mx, my);
            }
            return;
        }

        List<RegistryEntrySnapshot> shown = filteredEntries();
        int lTop = listTop();
        int lBottom = listBottom();
        int viewH = Math.max(1, lBottom - lTop);
        int maxL = maxListScrollPx(shown.size(), ROW_STRIDE);
        targetListScroll = Math.max(0, Math.min(targetListScroll, maxL));
        listScroll += (targetListScroll - listScroll) * Math.min(1.0, delta * 0.45 + 0.25);
        listScroll = Math.max(0, Math.min(listScroll, maxL));

        int cardX = panelX + SIDEBAR_W + 10;
        int cardW = panelW - SIDEBAR_W - 26;
        RowCols cols = rowCols(cardX, cardW);

        // Cabecera de columnas
        int hy = lTop - 12;
        int hc = Theme428.TEXT_MUTED;
        c.drawText(textRenderer, "JUGADOR", cols.nameX, hy, hc, false);
        drawRight(c, "TIEMPO", cols.timeR, hy, hc);
        drawRight(c, "MINADOS", cols.minedR, hy, hc);
        drawRight(c, "CRAFTEOS", cols.craftR, hy, hc);
        c.drawText(textRenderer, "TIPO", cols.typeX + 6, hy, hc, false);
        c.fill(cardX, lTop - 3, cardX + cardW, lTop - 2, Theme428.BORDER_SUBTLE);

        if (shown.isEmpty()) {
            c.drawCenteredTextWithShadow(textRenderer, "Sin registros para este filtro.", cardX + cardW / 2, lTop + viewH / 2 - 4, Theme428.TEXT_SECONDARY);
            return;
        }

        c.enableScissor(panelX + SIDEBAR_W + 2, lTop, panelX + panelW - 8, lBottom);
        boolean inArea = my >= lTop && my < lBottom;
        for (int i = 0; i < shown.size(); i++) {
            int cy = lTop + i * ROW_STRIDE - (int) Math.round(listScroll);
            if (cy + CARD_H < lTop || cy > lBottom) continue;
            RegistryEntrySnapshot item = shown.get(i);
            boolean overRow = inArea && mx >= cardX && mx < cardX + cardW && my >= cy && my < cy + CARD_H;
            boolean armed = item.uuid.equals(armedDeleteUuid);

            if (item.anomaly) {
                Theme428.drawCard(c, cardX, cy, cardW, CARD_H, overRow ? Theme428.CARD_HOVER : 0xFF1A1214, Theme428.withAlpha(DANGER, 0x90));
            } else if (overRow) {
                Theme428.drawCard(c, cardX, cy, cardW, CARD_H, Theme428.CARD_HOVER, Theme428.BORDER_SUBTLE);
            } else if (i % 2 == 1) {
                c.fill(cardX, cy, cardX + cardW, cy + CARD_H, 0x0CFFFFFF);
            }
            int ty = cy + 6;

            // Cuenta: ● verde = online (v4), ○ gris = offline (v3)
            int dotCol = item.uuidVersion == 4 ? 0xFF7AD694 : (item.uuidVersion == 3 ? 0xFF6B6B78 : AMBER);
            c.drawText(textRenderer, item.uuidVersion == 3 ? "○" : "●", cols.nameX, ty, dotCol, false);

            boolean hasName = item.name != null && !item.name.isEmpty();
            PlayerFaces.draw(c, item.name, item.uuid, cols.nameX + 10, ty - 1, 10);
            int nx = cols.nameX + 24;
            int nameMax = cols.timeR - COL_TIME_W - nx;
            String chip = item.anomaly ? anomalyChip(item) : null;
            boolean showLookup = item.uuidVersion == 4 && !hasName;
            String lookLbl = "Consultar";
            int chipW = chip != null ? textRenderer.getWidth(chip) + 10 : 0;
            int lookW = showLookup ? textRenderer.getWidth(lookLbl) + 10 : 0;
            int reserved = (chip != null ? chipW + 4 : 0) + (showLookup ? lookW + 4 : 0);
            String label = hasName ? item.name : item.uuid.substring(0, Math.min(13, item.uuid.length())) + "…";
            String nameShown = Theme428.ellipsize(textRenderer, label, Math.max(30, nameMax - reserved));
            c.drawText(textRenderer, nameShown, nx, ty, hasName ? Theme428.TEXT_PRIMARY : Theme428.TEXT_MUTED, false);
            int nameW = textRenderer.getWidth(nameShown);
            if (overRow && mx >= nx && mx < nx + nameW) {
                hoveredRowUuidTip = item.uuid;
            }
            int cx = nx + nameW + 6;
            if (chip != null) {
                boolean overChip = inArea && mx >= cx && mx < cx + chipW && my >= cy + 3 && my < cy + 16;
                if (overChip) hoveredRowHealUuid = item.uuid;
                Theme428.drawBadge(c, textRenderer, cx, cy + 3, chip, overChip ? 0xFF4A1E22 : 0xFF2A1416, DANGER);
                cx += chipW + 4;
            }
            if (showLookup) {
                boolean overLook = inArea && mx >= cx && mx < cx + lookW && my >= cy + 3 && my < cy + 16;
                Theme428.drawBadge(c, textRenderer, cx, cy + 3, lookLbl, overLook ? 0xFF33333D : 0xFF1E1E24, Theme428.TEXT_PRIMARY);
            }

            String time = item.stats && item.playTimeTicks >= 0 ? formatPlayTime(item.playTimeTicks) : "—";
            drawRight(c, time, cols.timeR, ty, Theme428.TEXT_SECONDARY);
            drawRight(c, item.stats ? abbreviate(item.mined) : "—", cols.minedR, ty, Theme428.TEXT_SECONDARY);
            drawRight(c, item.stats ? abbreviate(item.crafted) : "—", cols.craftR, ty, Theme428.TEXT_SECONDARY);

            // Tipo (clic = rotar)
            boolean overType = inArea && mx >= cols.typeX && mx < cols.typeX + COL_TYPE_W && my >= cy + 2 && my < cy + 18;
            int typeFg = switch (item.type) {
                case "HUMAN" -> 0xFF9DF0B4;
                case "BOT" -> 0xFF9CD0FF;
                default -> Theme428.TEXT_SECONDARY;
            };
            int typeBorder = switch (item.type) {
                case "HUMAN" -> 0xFF4E8A60;
                case "BOT" -> 0xFF4C7AA6;
                default -> Theme428.BORDER_SUBTLE;
            };
            Theme428.drawCard(c, cols.typeX, cy + 2, COL_TYPE_W, 16, overType ? Theme428.CARD_HOVER : 0xFF15151A, overType ? Theme428.BORDER_BRIGHT : typeBorder);
            String tl = typeLabel(item.type) + " ▾";
            c.drawText(textRenderer, tl, cols.typeX + (COL_TYPE_W - textRenderer.getWidth(tl)) / 2, cy + 6, typeFg, false);

            // Borrar: solo al pasar el ratón (o armado)
            if (overRow || armed) {
                int dx = cols.delX;
                boolean overDel = inArea && mx >= dx && mx < dx + COL_DEL_W - 2 && my >= cy + 2 && my < cy + 18;
                if (overDel) hoveredRowDeleteUuid = item.uuid;
                int bg = armed ? (overDel ? 0xFF8C2A2A : 0xFF6B1E1E) : (overDel ? 0xFF3A2024 : 0x00000000);
                if (armed || overDel) {
                    Theme428.drawCard(c, dx, cy + 2, COL_DEL_W - 2, 16, bg, armed ? 0xFFFF6B6B : Theme428.withAlpha(DANGER, 0xA0));
                }
                c.drawText(textRenderer, armed ? "!" : "×", dx + (armed ? 6 : 5), cy + 6, armed ? 0xFFFFFFFF : DANGER, false);
            }
        }
        c.disableScissor();

        if (maxL > 0) {
            Theme428.drawScrollbar(c, panelX + panelW - 9, lTop, lBottom,
                shown.size() * ROW_STRIDE, viewH, listScroll, draggingScrollbar);
        }
    }

    private record RowCols(int nameX, int timeR, int minedR, int craftR, int typeX, int delX) {
    }

    private RowCols rowCols(int cardX, int cardW) {
        int delX = cardX + cardW - COL_DEL_W - 2;
        int typeX = delX - 4 - COL_TYPE_W;
        int craftR = typeX - 12;
        int minedR = craftR - COL_NUM_W;
        int timeR = minedR - COL_NUM_W;
        return new RowCols(cardX + 8, timeR, minedR, craftR, typeX, delX);
    }

    private void drawRight(DrawContext c, String s, int right, int y, int color) {
        c.drawText(textRenderer, s, right - textRenderer.getWidth(s), y, color, false);
    }

    private static String formatPlayTime(long ticks) {
        long mins = Math.max(0L, ticks) / 1200L;
        if (mins < 60L) {
            return mins + "m";
        }
        double hours = mins / 60.0;
        if (hours < 24.0) {
            return hours < 10.0
                ? String.format(Locale.US, "%.1fh", hours)
                : Math.round(hours) + "h";
        }
        double days = hours / 24.0;
        return String.format(Locale.US, "%.1fd", days);
    }

    private record GuideBadge(String text, int bg, int fg) {
    }

    private record GuideSection(String title, List<GuideBadge> badges, List<String> lines) {
    }

    private static final List<GuideSection> GUIDE_SECTIONS = List.of(
        new GuideSection(
            "1. Modelo de UUIDs en el servidor (v3 vs v4)",
            List.of(
                new GuideBadge("ONLINE v4", 0xFF1A2A22, 0xFF8BE0B2),
                new GuideBadge("OFFLINE v3", 0xFF24242D, 0xFFB8B8C8)
            ),
            List.of(
                "El servidor opera con dos tipos de UUID según el origen de la cuenta:",
                "\u2022 ONLINE (UUID v4): aquí deben vivir únicamente los usuarios con cuenta Premium de Mojang y los bots de Carpet cuyo nick coincide con una cuenta Mojang existente.",
                "\u2022 OFFLINE (UUID v3): calculada como OfflinePlayer:<nick>. Aquí quedan solo los bots de Carpet cuyos nombres no existen en Mojang y las cuentas antiguas que no tienen cuenta Premium a la cual migrarse."
            )
        ),
        new GuideSection(
            "2. Los 3 archivos por cuenta (data, stats y adv)",
            List.of(),
            List.of(
                "Minecraft guarda el progreso de cada UUID en 3 archivos independientes dentro de world/:",
                "\u2022 data (playerdata/<uuid>.dat): inventario, Ender Chest, posición, dimensión, XP y modo de juego (con respaldo automático <uuid>.dat_old).",
                "\u2022 stats (stats/<uuid>.json): bloques minados, tiempo jugado, muertes, crafteos, etc.",
                "\u2022 adv (advancements/<uuid>.json): logros y recetas desbloqueadas.",
                "Si falta alguno de los 3 en disco se marca como anomalía para que puedas subsanarlo o limpiarlo."
            )
        ),
        new GuideSection(
            "3. Migrar cuentas por nombre (Premium / No Premium)",
            List.of(
                new GuideBadge("MIGRAR", 0xFF1C2738, 0xFF8EC8FF)
            ),
            List.of(
                "Desde el detalle de cualquier jugador puedes abrir la subpestaña Migrar sin tocar UUIDs manualmente:",
                "\u2022 Eliges el modo destino (Premium v4 o No Premium v3) y escribes el nombre destino.",
                "\u2022 Comprobar: resuelve la UUID (consulta Mojang si es Premium), verifica que ambos estén desconectados y te muestra qué archivos tiene A (Origen) y B (Destino).",
                "\u2022 Sin colisión: si B está vacío, ejecutas la migración en un clic.",
                "\u2022 Con colisión: decides por separado qué hacer con data (Conservar A o B), stats (Fusionar A+B, Conservar A o B) y adv (Fusionar A+B, Conservar A o B). Para rescatar ítems de ambos inventarios, usa antes Abrir editor inv. Todo cambio crea respaldo automático en world/migrationbackup/."
            )
        ),
        new GuideSection(
            "4. Clasificación del Registro, /viewinv y TP última pos.",
            List.of(
                new GuideBadge("HUMAN", 0xFF1A281E, 0xFF9DF0B4),
                new GuideBadge("BOT", 0xFF18222C, 0xFF9CD0FF),
                new GuideBadge("UNKNOWN", 0xFF1A1A20, Theme428.TEXT_SECONDARY)
            ),
            List.of(
                "\u2022 Clasificación: HUMAN (jugador real; un bot nunca lo degrada), BOT (fake player de Carpet) y UNKNOWN (archivos previos sin clasificar).",
                "\u2022 Abrir editor inv. (/viewinv): permite inspeccionar y editar inventario, armadura, offhand, Ender Chest y gamemode incluso si la cuenta está offline.",
                "\u2022 TP última pos.: te teletransporta a la última dimensión y coordenada registrada del jugador o bot (pide confirmación si estás en Survival)."
            )
        ),
        new GuideSection(
            "5. Reglas de seguridad y Archivos raros",
            List.of(),
            List.of(
                "\u2022 Seguridad: nunca se borran, subsanan ni migran cuentas conectadas en RAM. Borrar (× al pasar el ratón por la fila, 2 clics) elimina registro y archivos en disco.",
                "\u2022 Archivos raros: lista archivos o carpetas dentro de playerdata/, stats/ o advancements/ que no siguen el formato estándar <uuid>.dat/.json."
            )
        )
    );

    private void renderGuideTab(DrawContext c, float delta) {
        int lTop = listTop();
        int lBottom = listBottom();
        int viewH = Math.max(1, lBottom - lTop);
        int cardX = panelX + 12;
        int cardW = panelW - 28;
        int wrapW = Math.max(120, cardW - 24);

        int totalH = measureGuideContentHeight(wrapW);
        int maxL = Math.max(0, totalH - viewH);
        targetListScroll = Math.max(0, Math.min(targetListScroll, maxL));
        listScroll += (targetListScroll - listScroll) * Math.min(1.0, delta * 0.45 + 0.25);
        listScroll = Math.max(0, Math.min(listScroll, maxL));

        c.enableScissor(panelX + 4, lTop, panelX + panelW - 8, lBottom);
        int curY = lTop - (int) Math.round(listScroll);
        for (GuideSection section : GUIDE_SECTIONS) {
            int cardH = measureGuideCardHeight(section, wrapW);
            if (curY + cardH >= lTop && curY <= lBottom) {
                Theme428.drawCard(c, cardX, curY, cardW, cardH, Theme428.CARD_BG, Theme428.BORDER_SUBTLE);
                c.fill(cardX + 1, curY + 1, cardX + 3, curY + cardH - 1, Theme428.ACCENT_GOLD);

                int titleX = cardX + 12;
                c.drawTextWithShadow(textRenderer, section.title, titleX, curY + 8, Theme428.TEXT_PRIMARY);
                int badgeX = titleX + textRenderer.getWidth(section.title) + 8;
                for (GuideBadge badge : section.badges) {
                    int bw = textRenderer.getWidth(badge.text) + 10;
                    if (badgeX + bw <= cardX + cardW - 8) {
                        Theme428.drawBadge(c, textRenderer, badgeX, curY + 6, badge.text, badge.bg, badge.fg);
                        badgeX += bw + 4;
                    }
                }

                int lineY = curY + 24;
                for (String para : section.lines) {
                    for (var ordered : textRenderer.wrapLines(Text.literal(para), wrapW)) {
                        c.drawText(textRenderer, ordered, cardX + 12, lineY, Theme428.TEXT_SECONDARY, false);
                        lineY += 10;
                    }
                    lineY += 4;
                }
            }
            curY += cardH + 6;
        }
        c.disableScissor();

        if (maxL > 0) {
            Theme428.drawScrollbar(c, panelX + panelW - 9, lTop, lBottom, totalH, viewH, listScroll, draggingScrollbar);
        }
    }

    private int measureGuideCardHeight(GuideSection section, int wrapW) {
        int h = 24;
        for (String para : section.lines) {
            h += textRenderer.wrapLines(Text.literal(para), wrapW).size() * 10 + 4;
        }
        return h + 6;
    }

    private int measureGuideContentHeight(int wrapW) {
        int total = 0;
        for (int i = 0; i < GUIDE_SECTIONS.size(); i++) {
            total += measureGuideCardHeight(GUIDE_SECTIONS.get(i), wrapW);
            if (i + 1 < GUIDE_SECTIONS.size()) {
                total += 6;
            }
        }
        return total;
    }

    private void clearTextFieldFocusIfOutside(double mx, double my) {
        UiTextField[] fields = {
            searchField
        };
        for (UiTextField tf : fields) {
            if (tf == null || !tf.isFocused()) continue;
            int bx = tf.boxX();
            int by = tf.boxY();
            int bw = tf.getWidth() + 12;
            int bh = 20;
            if (mx < bx || mx >= bx + bw || my < by || my >= by + bh) {
                tf.setFocused(false);
                if (getFocused() == tf) {
                    setFocused(null);
                }
            }
        }
    }

    private void renderUnexpectedTab(DrawContext c, int mx, int my, float delta) {
        int topY = tabBarY() + TAB_BAR_H;
        c.drawText(textRenderer,
            "Archivos fuera de formato esperado:",
            panelX + 14, topY + 13, Theme428.TEXT_SECONDARY, false);

        int lTop = listTop();
        int lBottom = listBottom();
        int viewH = Math.max(1, lBottom - lTop);
        int maxL = maxListScrollPx(unexpectedFiles.size(), UNEXPECTED_ROW_H);
        targetListScroll = Math.max(0, Math.min(targetListScroll, maxL));
        listScroll += (targetListScroll - listScroll) * Math.min(1.0, delta * 0.45 + 0.25);
        listScroll = Math.max(0, Math.min(listScroll, maxL));

        int cardX = panelX + 12;
        int cardW = panelW - 28;

        if (unexpectedFiles.isEmpty()) {
            c.drawCenteredTextWithShadow(textRenderer,
                "Sin archivos inesperados. Las 3 carpetas están limpias.",
                cardX + cardW / 2, lTop + viewH / 2 - 4, Theme428.TEXT_SECONDARY);
            return;
        }

        long nowMs = System.currentTimeMillis();
        if (armedPromotePath != null && nowMs > armedPromoteUntilMs) {
            armedPromotePath = null;
        }

        c.enableScissor(panelX + 4, lTop, panelX + panelW - 8, lBottom);
        for (int i = 0; i < unexpectedFiles.size(); i++) {
            int cy = lTop + i * UNEXPECTED_ROW_H - (int) Math.round(listScroll);
            if (cy + UNEXPECTED_ROW_H < lTop || cy > lBottom) continue;

            String path = unexpectedFiles.get(i);
            UnexpectedFileSnapshot detail = unexpectedDetailsByPath.get(path);
            int rowH = UNEXPECTED_ROW_H - 2;
            boolean missingOfficial = detail != null && !detail.linkedUuid.isEmpty() && !detail.hasOfficialDat;
            int borderColor = missingOfficial ? 0x90E55353 : 0x60E59B53;
            Theme428.drawCard(c, cardX, cy, cardW, rowH, Theme428.CARD_BG, borderColor);

            int delX = cardX + cardW - 20;
            int delY = cy + 3;
            String meta = formatUnexpectedMeta(detail);
            int metaW = meta.isEmpty() ? 0 : textRenderer.getWidth(meta) + 8;
            if (!meta.isEmpty()) {
                boolean badDat = detail != null && detail.path != null && detail.path.startsWith("playerdata/")
                    && detail.path.endsWith(".dat") && !detail.validNbt;
                int metaColor = (detail != null && (detail.sizeBytes == 0L || badDat))
                    ? Theme428.ACCENT_RED
                    : Theme428.TEXT_SECONDARY;
                c.drawText(textRenderer, meta, delX - metaW + 2, cy + 5, metaColor, false);
            }
            int pathMaxW = Math.max(60, delX - metaW - (cardX + 12));
            c.drawText(textRenderer, Theme428.ellipsize(textRenderer, path, pathMaxW), cardX + 8, cy + 5, 0xFFE59B53, false);

            boolean inArea = my >= lTop && my < lBottom;
            boolean overDel = inArea && mx >= delX && mx < delX + 16 && my >= delY && my < delY + 16;
            if (overDel) {
                hoveredUnexpectedDelete = path;
                c.fill(delX, delY, delX + 16, delY + 16, 0x45E55353);
                c.drawBorder(delX, delY, 16, 16, Theme428.withAlpha(Theme428.ACCENT_RED, 0x90));
            }
            c.drawTextWithShadow(textRenderer, "\u00D7", delX + 5, delY + 4, overDel ? Theme428.TEXT_PRIMARY : Theme428.TEXT_SECONDARY);

            int btnRight = cardX + cardW - 8;
            int btnY = cy + 19;
            int btnH = 14;
            if (detail != null && !detail.linkedUuid.isEmpty() && !detail.hasOfficialDat && detail.validNbt) {
                boolean armed = path.equals(armedPromotePath);
                String promLabel = armed ? "\u00BFConfirmar?" : "Hacer oficial";
                int promW = textRenderer.getWidth(promLabel) + 10;
                int promX = btnRight - promW;
                boolean overProm = inArea && mx >= promX && mx < promX + promW && my >= btnY && my < btnY + btnH;
                int fill = armed ? 0x604ADE80 : (overProm ? 0x454ADE80 : 0x254ADE80);
                int bdr = armed ? 0xFF4ADE80 : 0x904ADE80;
                c.fill(promX, btnY, promX + promW, btnY + btnH, fill);
                c.drawBorder(promX, btnY, promW, btnH, bdr);
                c.drawText(textRenderer, promLabel, promX + 5, btnY + 3, armed ? 0xFFFFFFFF : 0xFF86EFAC, false);
                btnRight = promX - 4;
            }
            if (detail != null && detail.validNbt) {
                String invLabel = "Ver inv.";
                int invW = textRenderer.getWidth(invLabel) + 10;
                int invX = btnRight - invW;
                boolean overInv = inArea && mx >= invX && mx < invX + invW && my >= btnY && my < btnY + btnH;
                c.fill(invX, btnY, invX + invW, btnY + btnH, overInv ? 0x4538BDF8 : 0x2538BDF8);
                c.drawBorder(invX, btnY, invW, btnH, 0x8038BDF8);
                c.drawText(textRenderer, invLabel, invX + 5, btnY + 3, overInv ? 0xFFFFFFFF : 0xFF7DD3FC, false);
                btnRight = invX - 6;
            }

            String crossText = buildUnexpectedCrossRef(detail);
            int crossMaxW = Math.max(40, btnRight - (cardX + 8));
            int crossColor = missingOfficial ? 0xFFFCA5A5 : Theme428.TEXT_SECONDARY;
            c.drawText(textRenderer, Theme428.ellipsize(textRenderer, crossText, crossMaxW), cardX + 8, cy + 22, crossColor, false);
        }
        c.disableScissor();

        if (maxL > 0) {
            Theme428.drawScrollbar(c, panelX + panelW - 9, lTop, lBottom,
                unexpectedFiles.size() * UNEXPECTED_ROW_H, viewH, listScroll, draggingScrollbar);
        }
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (healConfirmOpen) {
            return clickHealConfirm(mx, my);
        }
        if (button == 0 && isCloseButtonHit(mx, my)) {
            close();
            return true;
        }
        if (button == 0) {
            clearTextFieldFocusIfOutside(mx, my);
        }

        if (activeTab == Tab.REGISTRY && button == 0) {
            if (mx >= panelX + 4 && mx < panelX + SIDEBAR_W - 4) {
                for (Filter[] group : SIDEBAR_GROUPS) {
                    for (Filter f : group) {
                        int ry = sidebarRowY(f);
                        if (my >= ry && my < ry + SIDEBAR_ROW_H - 2) {
                            activeFilter = f;
                            recomputeDisplayOrder();
                            listScroll = targetListScroll = 0;
                            if (inspectingPlayerUuid != null) {
                                closePlayerDetail();
                            }
                            return true;
                        }
                    }
                }
            }

            int lTop = listTop();
            int lBottom = listBottom();
            if (inspectingPlayerUuid == null && my >= lTop && my < lBottom) {
                List<RegistryEntrySnapshot> shown = filteredEntries();
                int cardX = panelX + SIDEBAR_W + 10;
                int cardW = panelW - SIDEBAR_W - 26;
                RowCols cols = rowCols(cardX, cardW);
                for (int i = 0; i < shown.size(); i++) {
                    int cy = lTop + i * ROW_STRIDE - (int) Math.round(listScroll);
                    if (my < cy || my >= cy + CARD_H || mx < cardX || mx >= cardX + cardW) continue;
                    RegistryEntrySnapshot item = shown.get(i);

                    if (mx >= cols.delX() && mx < cols.delX() + COL_DEL_W - 2) {
                        if (item.uuid.equals(armedDeleteUuid)) {
                            armedDeleteUuid = null;
                            statusMessage = "Eliminando registro y archivos…";
                            statusError = false;
                            ClientPlayNetworking.send(new StatsRegistryActionPayload("delete_entry", item.uuid, ""));
                        } else {
                            armedDeleteUuid = item.uuid;
                            armedDeleteUntilMs = System.currentTimeMillis() + 5000L;
                            String targetLabel = (item.name != null && !item.name.isEmpty()) ? item.name : item.uuid;
                            statusMessage = "Pulsa ! otra vez para borrar a " + targetLabel + " y sus archivos";
                            statusError = true;
                        }
                        return true;
                    }
                    if (mx >= cols.typeX() && mx < cols.typeX() + COL_TYPE_W) {
                        String nextType = switch (item.type) {
                            case "UNKNOWN" -> "HUMAN";
                            case "HUMAN" -> "BOT";
                            default -> "UNKNOWN";
                        };
                        ClientPlayNetworking.send(new StatsRegistryActionPayload("set_type", item.uuid, nextType));
                        return true;
                    }

                    // Chips junto al nombre (mismo cálculo que el render)
                    boolean hasName = item.name != null && !item.name.isEmpty();
                    int nx = cols.nameX() + 24;
                    int nameMax = cols.timeR() - COL_TIME_W - nx;
                    String chip = item.anomaly ? anomalyChip(item) : null;
                    boolean showLookup = item.uuidVersion == 4 && !hasName;
                    int chipW = chip != null ? textRenderer.getWidth(chip) + 10 : 0;
                    int lookW = showLookup ? textRenderer.getWidth("Consultar") + 10 : 0;
                    int reserved = (chip != null ? chipW + 4 : 0) + (showLookup ? lookW + 4 : 0);
                    String label = hasName ? item.name : item.uuid.substring(0, Math.min(13, item.uuid.length())) + "…";
                    int cx = nx + textRenderer.getWidth(Theme428.ellipsize(textRenderer, label, Math.max(30, nameMax - reserved))) + 6;
                    if (chip != null) {
                        if (mx >= cx && mx < cx + chipW) {
                            statusMessage = "Subsanando " + (hasName ? item.name : item.uuid) + "…";
                            statusError = false;
                            ClientPlayNetworking.send(new StatsRegistryActionPayload("heal_entry", item.uuid, ""));
                            return true;
                        }
                        cx += chipW + 4;
                    }
                    if (showLookup && mx >= cx && mx < cx + lookW) {
                        statusMessage = "Consultando Mojang para " + item.uuid + "…";
                        statusError = false;
                        ClientPlayNetworking.send(new StatsRegistryActionPayload("lookup_name", item.uuid, ""));
                        return true;
                    }

                    openPlayerDetail(item);
                    return true;
                }
            }
            if (inspectingPlayerUuid != null && "STATS".equals(playerDetailSubtab)) {
                int detailTopY = tabBarY() + TAB_BAR_H;
                int contentX = panelX + SIDEBAR_W + 10;
                int chipY = detailTopY + 68;
                if (my >= chipY && my < chipY + 16) {
                    int cx = contentX;
                    for (String[] cat : PLAYER_STAT_CATEGORIES) {
                        int cw = textRenderer.getWidth(cat[1]) + 10;
                        if (mx >= cx && mx < cx + cw) {
                            playerStatCategory = cat[0];
                            playerDetailScroll = targetPlayerDetailScroll = 0;
                            return true;
                        }
                        cx += cw + 4;
                    }
                }
            }
        }

        if (activeTab == Tab.UNEXPECTED && button == 0) {
            int lTop = listTop();
            int lBottom = listBottom();
            if (my >= lTop && my < lBottom) {
                int cardX = panelX + 12;
                int cardW = panelW - 28;
                int delX = cardX + cardW - 20;
                long nowMs = System.currentTimeMillis();
                for (int i = 0; i < unexpectedFiles.size(); i++) {
                    int cy = lTop + i * UNEXPECTED_ROW_H - (int) Math.round(listScroll);
                    if (cy + UNEXPECTED_ROW_H < lTop || cy > lBottom) continue;
                    String path = unexpectedFiles.get(i);
                    UnexpectedFileSnapshot detail = unexpectedDetailsByPath.get(path);
                    int delY = cy + 3;
                    if (mx >= delX && mx < delX + 16 && my >= delY && my < delY + 16) {
                        statusMessage = "Borrando " + path + "…";
                        statusError = false;
                        ClientPlayNetworking.send(new StatsRegistryActionPayload("delete_unexpected", "", path));
                        return true;
                    }
                    int btnRight = cardX + cardW - 8;
                    int btnY = cy + 19;
                    int btnH = 14;
                    if (detail != null && !detail.linkedUuid.isEmpty() && !detail.hasOfficialDat && detail.validNbt) {
                        boolean armed = path.equals(armedPromotePath) && nowMs <= armedPromoteUntilMs;
                        String promLabel = armed ? "\u00BFConfirmar?" : "Hacer oficial";
                        int promW = textRenderer.getWidth(promLabel) + 10;
                        int promX = btnRight - promW;
                        if (mx >= promX && mx < promX + promW && my >= btnY && my < btnY + btnH) {
                            if (armed) {
                                armedPromotePath = null;
                                statusMessage = "Convirtiendo en .dat oficial…";
                                statusError = false;
                                ClientPlayNetworking.send(new StatsRegistryActionPayload("promote_unexpected", "", path));
                            } else {
                                armedPromotePath = path;
                                armedPromoteUntilMs = nowMs + 4000L;
                                statusMessage = "Haz clic de nuevo en \u00BFConfirmar? para promover este archivo a .dat oficial.";
                                statusError = false;
                            }
                            return true;
                        }
                        btnRight = promX - 4;
                    }
                    if (detail != null && detail.validNbt) {
                        String invLabel = "Ver inv.";
                        int invW = textRenderer.getWidth(invLabel) + 10;
                        int invX = btnRight - invW;
                        if (mx >= invX && mx < invX + invW && my >= btnY && my < btnY + btnH) {
                            statusMessage = "Abriendo inventario de " + path + "…";
                            statusError = false;
                            ClientPlayNetworking.send(new StatsRegistryActionPayload("open_unexpected_inventory", "", path));
                            return true;
                        }
                    }
                }
            }
        }

        if (button == 0 && mx >= panelX + panelW - 14 && mx <= panelX + panelW - 4 && my >= listTop() && my < listBottom()) {
            draggingScrollbar = true;
            if (activeTab == Tab.REGISTRY && inspectingPlayerUuid != null) {
                int dTop = tabBarY() + TAB_BAR_H + ("STATS".equals(playerDetailSubtab) ? 90 : 50);
                int dBottom = listBottom();
                double frac = Math.max(0.0, Math.min(1.0, (my - dTop) / Math.max(1.0, dBottom - dTop)));
                targetPlayerDetailScroll = playerDetailScroll = frac * maxPlayerDetailScrollPx();
            }
            return true;
        }

        return super.mouseClicked(mx, my, button);
    }

    private String formatUnexpectedMeta(UnexpectedFileSnapshot detail) {
        if (detail == null) return "";
        String date = detail.lastModifiedMs > 0L
            ? UNEXPECTED_TIME_FMT.format(Instant.ofEpochMilli(detail.lastModifiedMs))
            : "";
        String size;
        if (detail.sizeBytes < 0L) {
            size = "carpeta";
        } else if (detail.sizeBytes == 0L) {
            size = "0 B (vac\u00edo)";
        } else if (detail.sizeBytes < 1024L) {
            size = detail.sizeBytes + " B";
        } else {
            size = String.format(Locale.ROOT, "%.1f KB", detail.sizeBytes / 1024.0);
        }
        boolean corruptDat = detail.sizeBytes > 0L && !detail.validNbt
            && detail.path != null && detail.path.startsWith("playerdata/") && detail.path.endsWith(".dat");
        if (corruptDat) {
            size += " (NBT corrupto)";
        }
        return date.isEmpty() ? size : (date + " \u00B7 " + size);
    }

    private String buildUnexpectedCrossRef(UnexpectedFileSnapshot detail) {
        if (detail == null || detail.linkedUuid == null || detail.linkedUuid.isEmpty()) {
            return "Sin UUID reconocida";
        }
        String owner;
        if (detail.linkedName != null && !detail.linkedName.isEmpty()) {
            String role = "BOT".equals(detail.linkedType) ? "Bot" : ("HUMAN".equals(detail.linkedType) ? "Jugador" : "Registro");
            owner = role + ": " + detail.linkedName;
        } else {
            owner = "UUID " + detail.linkedUuid.substring(0, 8) + " (no registrada)";
        }
        String datState;
        if (detail.hasOfficialDat) {
            datState = "\u2713 Tiene .dat";
        } else if (detail.hasOfficialDatOld) {
            datState = "\u26A0 Sin .dat (+ .dat_old)";
        } else {
            datState = "\u26A0 Sin .dat oficial";
        }
        String countStr = detail.sameUuidCount > 1 ? (" \u00B7 x" + detail.sameUuidCount + " temps") : "";
        return owner + " \u00B7 " + datState + countStr;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            if (healConfirmOpen) {
                healConfirmOpen = false;
                return true;
            }
            if (activeTab != Tab.REGISTRY) {
                switchView(Tab.REGISTRY);
                return true;
            }
            if (inspectingPlayerUuid != null) {
                closePlayerDetail();
                return true;
            }
        }
        if (activeTab == Tab.LOOKUP && lookupQueryField != null && lookupQueryField.isFocused()) {
            if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                triggerNameLookup();
                return true;
            }
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        draggingScrollbar = false;
        return super.mouseReleased(mx, my, button);
    }

    private int maxActiveScrollPx() {
        int lTop = listTop();
        int lBottom = listBottom();
        int viewH = Math.max(1, lBottom - lTop);
        if (activeTab == Tab.GUIDE) {
            int wrapW = Math.max(120, (panelW - 28) - 24);
            return Math.max(0, measureGuideContentHeight(wrapW) - viewH);
        }
        int count = activeTab == Tab.REGISTRY ? filteredEntries().size() : unexpectedFiles.size();
        int stride = activeTab == Tab.REGISTRY ? ROW_STRIDE : UNEXPECTED_ROW_H;
        return maxListScrollPx(count, stride);
    }

    static final String[][] PLAYER_STAT_CATEGORIES = {
        {"custom", "General"},
        {"mined", "Minados"},
        {"used", "Usados"},
        {"crafted", "Crafteados"},
        {"broken", "Rotos"},
        {"picked_up", "Recogidos"},
        {"dropped", "Soltados"},
        {"killed", "Mobs"},
        {"killed_by", "Muertes"}
    };

    public void acceptPlayerDetail(String uuid, String json) {
        if ("__name_lookup__".equals(uuid)) {
            try {
                NameLookupResult res = GSON.fromJson(json, NameLookupResult.class);
                this.lookupQueryResult = res;
                this.lookupQueryInFlight = false;
                if (res != null) {
                    syncLookupSideWithRegistry(res.online);
                    syncLookupSideWithRegistry(res.offline);
                }
                if (activeTab == Tab.LOOKUP) {
                    init();
                }
            } catch (Exception ignored) {
                this.lookupQueryInFlight = false;
            }
            return;
        }
        if (uuid != null && uuid.startsWith("__migrate_check__:")) {
            String targetUuid = uuid.substring("__migrate_check__:".length());
            if (!targetUuid.equals(inspectingPlayerUuid)) return;
            try {
                MigrationCheckResult res = GSON.fromJson(json, MigrationCheckResult.class);
                this.migrationCheck = res;
                this.migrationChecking = false;
                if (res != null && res.ok && res.source != null && res.target != null) {
                    this.migrateDataChoice = res.source.hasData ? "KEEP_A" : "KEEP_B";
                    this.migrateStatsChoice = (res.source.hasStats && res.target.hasStats)
                        ? "MERGE"
                        : (res.source.hasStats ? "KEEP_A" : "KEEP_B");
                    this.migrateAdvChoice = (res.source.hasAdv && res.target.hasAdv)
                        ? "MERGE"
                        : (res.source.hasAdv ? "KEEP_A" : "KEEP_B");
                }
                init();
            } catch (Exception ignored) {
                this.migrationChecking = false;
            }
            return;
        }
        if (uuid == null || !uuid.equals(inspectingPlayerUuid)) {
            return;
        }
        try {
            PlayerDetailSnapshot snap = GSON.fromJson(json, PlayerDetailSnapshot.class);
            inspectingPlayerDetail = snap;
            inspectingInvStacks.clear();
            inspectingEnderStacks.clear();
            if (snap != null) {
                if (snap.inventory != null) {
                    for (ItemSlotSnapshot s : snap.inventory) {
                        inspectingInvStacks.put(s.slot, buildClientStack(s));
                    }
                }
                if (snap.enderChest != null) {
                    for (ItemSlotSnapshot s : snap.enderChest) {
                        inspectingEnderStacks.put(s.slot, buildClientStack(s));
                    }
                }
            }
            if (tpLastPosButton != null) {
                tpLastPosButton.visible = snap != null && snap.hasLastPos;
            }
        } catch (Exception ignored) {
        }
    }

    private void handleTpLastPosClick() {
        if (inspectingPlayerUuid == null || inspectingPlayerDetail == null || !inspectingPlayerDetail.hasLastPos) {
            return;
        }
        boolean inSurvival = client != null && client.player != null
            && !client.player.isCreative() && !client.player.isSpectator();
        if (inSurvival && System.currentTimeMillis() > armedTpLastPosUntilMs) {
            armedTpLastPosUntilMs = System.currentTimeMillis() + 5000L;
            statusMessage = "Estás en Survival: clic de nuevo en 'Confirmar TP' para teletransportarte.";
            statusError = true;
            init();
            return;
        }
        armedTpLastPosUntilMs = 0L;
        ClientPlayNetworking.send(new StatsRegistryActionPayload("tp_player_last_pos", inspectingPlayerUuid, ""));
        close();
    }

    private static ItemStack buildClientStack(ItemSlotSnapshot s) {
        if (s == null || s.itemId == null) return ItemStack.EMPTY;
        Identifier id = Identifier.tryParse(s.itemId);
        if (id == null || !Registries.ITEM.containsId(id)) return ItemStack.EMPTY;
        Item item = Registries.ITEM.get(id);
        ItemStack stack = new ItemStack(item, Math.max(1, s.count));
        if (s.maxDamage > 0 && s.damage > 0) {
            stack.setDamage(s.damage);
        }
        return stack;
    }

    private void openPlayerDetail(RegistryEntrySnapshot item) {
        if (item == null || item.uuid == null) return;
        inspectingPlayerUuid = item.uuid;
        inspectingPlayerDetail = null;
        armedTpLastPosUntilMs = 0L;
        migrationCheck = null;
        migrationChecking = false;
        migrateTargetNameInput = item.name != null ? item.name : "";
        inspectingInvStacks.clear();
        inspectingEnderStacks.clear();
        playerDetailSubtab = "STATS";
        playerDetailScroll = targetPlayerDetailScroll = 0;
        ClientPlayNetworking.send(new StatsRegistryActionPayload("request_player_detail", item.uuid, ""));
        init();
    }

    private void closePlayerDetail() {
        inspectingPlayerUuid = null;
        inspectingPlayerDetail = null;
        armedTpLastPosUntilMs = 0L;
        tpLastPosButton = null;
        migrationCheck = null;
        migrationChecking = false;
        migrateNameField = null;
        migrateTargetNameInput = "";
        inspectingInvStacks.clear();
        inspectingEnderStacks.clear();
        playerDetailScroll = targetPlayerDetailScroll = 0;
        init();
    }

    private List<PlayerStatSnapshot> filteredPlayerStats() {
        if (inspectingPlayerDetail == null || inspectingPlayerDetail.stats == null) {
            return List.of();
        }
        String q = playerStatSearchField != null ? playerStatSearchField.getText().trim().toLowerCase(Locale.ROOT) : "";
        List<PlayerStatSnapshot> out = new ArrayList<>();
        for (PlayerStatSnapshot s : inspectingPlayerDetail.stats) {
            if (!playerStatCategory.equals(s.category)) continue;
            if (!q.isEmpty()) {
                String label = resolveStatDisplayName(s.category, s.key).toLowerCase(Locale.ROOT);
                if (!label.contains(q) && !s.key.toLowerCase(Locale.ROOT).contains(q)) {
                    continue;
                }
            }
            out.add(s);
        }
        return out;
    }

    private int maxPlayerDetailScrollPx() {
        int topY = tabBarY() + TAB_BAR_H;
        int lBottom = listBottom();
        if ("STATS".equals(playerDetailSubtab)) {
            int lTop = topY + 90;
            int viewH = Math.max(1, lBottom - lTop);
            int totalH = filteredPlayerStats().size() * 22;
            return Math.max(0, totalH - viewH);
        }
        int lTop = topY + 52;
        int viewH = Math.max(1, lBottom - lTop);
        int contentH = 250;
        return Math.max(0, contentH - viewH);
    }

    private void renderPlayerDetail(DrawContext c, int mx, int my, float delta) {
        int topY = tabBarY() + TAB_BAR_H;
        int contentX = panelX + SIDEBAR_W + 10;
        int contentW = panelW - SIDEBAR_W - 22;
        int lBottom = listBottom();

        if (inspectingPlayerDetail == null) {
            c.drawCenteredTextWithShadow(textRenderer, "Cargando datos de " + inspectingPlayerUuid + "…",
                contentX + contentW / 2, topY + 120, Theme428.TEXT_SECONDARY);
            return;
        }

        String title = (inspectingPlayerDetail.name != null && !inspectingPlayerDetail.name.isEmpty())
            ? inspectingPlayerDetail.name
            : inspectingPlayerDetail.uuid;
        String headerInfo = title + "  \u00B7  " + inspectingPlayerDetail.type
            + (inspectingPlayerDetail.online ? "  \u00B7  ONLINE" : "  \u00B7  OFFLINE");
        int headerY = topY + ("STATS".equals(playerDetailSubtab) ? 52 : 32);
        c.drawTextWithShadow(textRenderer, Theme428.ellipsize(textRenderer, headerInfo, contentW),
            contentX, headerY, Theme428.TEXT_PRIMARY);

        if ("STATS".equals(playerDetailSubtab)) {
            int chipY = topY + 68;
            int cx = contentX;
            for (String[] cat : PLAYER_STAT_CATEGORIES) {
                int cw = textRenderer.getWidth(cat[1]) + 10;
                boolean sel = cat[0].equals(playerStatCategory);
                boolean over = mx >= cx && mx < cx + cw && my >= chipY && my < chipY + 16;
                Theme428.drawCard(c, cx, chipY, cw, 16,
                    sel ? Theme428.CARD_SELECTED : (over ? Theme428.CARD_HOVER : Theme428.CARD_ALT_BG),
                    sel ? Theme428.ACCENT_GOLD : Theme428.BORDER_SUBTLE);
                c.drawText(textRenderer, cat[1], cx + 5, chipY + 4, sel ? Theme428.TEXT_PRIMARY : Theme428.TEXT_SECONDARY, false);
                cx += cw + 4;
            }

            int lTop = topY + 90;
            int viewH = Math.max(1, lBottom - lTop);
            List<PlayerStatSnapshot> shown = filteredPlayerStats();
            int maxL = Math.max(0, shown.size() * 22 - viewH);
            targetPlayerDetailScroll = Math.max(0, Math.min(targetPlayerDetailScroll, maxL));
            playerDetailScroll += (targetPlayerDetailScroll - playerDetailScroll) * Math.min(1.0, delta * 0.45 + 0.25);
            playerDetailScroll = Math.max(0, Math.min(playerDetailScroll, maxL));

            if (shown.isEmpty()) {
                c.drawCenteredTextWithShadow(textRenderer,
                    inspectingPlayerDetail.hasStats ? "Sin registros en esta categoría." : "Sin archivo stats/*.json.",
                    contentX + contentW / 2, lTop + viewH / 2 - 4, Theme428.TEXT_SECONDARY);
                return;
            }

            c.enableScissor(panelX + SIDEBAR_W + 2, lTop, panelX + panelW - 8, lBottom);
            for (int i = 0; i < shown.size(); i++) {
                int ry = lTop + i * 22 - (int) Math.round(playerDetailScroll);
                if (ry + 20 < lTop || ry > lBottom) continue;
                PlayerStatSnapshot st = shown.get(i);
                Theme428.drawCard(c, contentX, ry, contentW - 6, 20,
                    (i % 2 == 0) ? Theme428.CARD_BG : Theme428.CARD_ALT_BG,
                    Theme428.BORDER_SUBTLE);
                String valStr = formatStatValue(st.category, st.key, st.value);
                int vw = textRenderer.getWidth(valStr);
                int vx = contentX + contentW - 14 - vw;
                c.drawTextWithShadow(textRenderer, valStr, vx, ry + 6, Theme428.ACCENT_GOLD);

                ItemStack icon = resolveStatIconStack(st.category, st.key);
                int labelX = contentX + 8;
                if (!icon.isEmpty()) {
                    c.drawItem(icon, contentX + 5, ry + 2);
                    labelX = contentX + 26;
                }
                String label = resolveStatDisplayName(st.category, st.key);
                c.drawText(textRenderer, Theme428.ellipsize(textRenderer, label, Math.max(40, vx - labelX - 8)),
                    labelX, ry + 6, Theme428.TEXT_PRIMARY, false);
            }
            c.disableScissor();
            if (maxL > 0) {
                Theme428.drawScrollbar(c, panelX + panelW - 9, lTop, lBottom,
                    shown.size() * 22, viewH, playerDetailScroll, false);
            }
        } else if ("MIGRATE".equals(playerDetailSubtab)) {
            renderMigrateSubtab(c, contentX, topY + 76, contentW, lBottom);
        } else {
            renderPlayerDetailInventory(c, mx, my, delta, contentX, topY + 50, contentW, lBottom);
        }
    }

    private void initMigrateSubtabWidgets(int contentX, int contentW, int contentTop) {
        int rowY = contentTop + 48;
        int premW = 92;
        int noPremW = 104;
        int checkW = 80;
        addDrawableChild(
            "PREMIUM".equals(migrateMode)
                ? UiButton.primary(contentX, rowY, premW, 18, "Premium (v4)", b -> {})
                : UiButton.secondary(contentX, rowY, premW, 18, "Premium (v4)", b -> {
                    migrateMode = "PREMIUM";
                    migrationCheck = null;
                    init();
                })
        );
        addDrawableChild(
            "NON_PREMIUM".equals(migrateMode)
                ? UiButton.primary(contentX + premW + 4, rowY, noPremW, 18, "No Premium (v3)", b -> {})
                : UiButton.secondary(contentX + premW + 4, rowY, noPremW, 18, "No Premium (v3)", b -> {
                    migrateMode = "NON_PREMIUM";
                    migrationCheck = null;
                    init();
                })
        );
        int fieldX = contentX + premW + noPremW + 10;
        int fieldW = Math.max(80, contentW - (premW + noPremW + 10 + checkW + 6));
        migrateNameField = new UiTextField(textRenderer, fieldX, rowY, fieldW, 18, "Nombre destino…");
        migrateNameField.setMaxLength(16);
        migrateNameField.setText(migrateTargetNameInput);
        migrateNameField.setChangedListener(s -> migrateTargetNameInput = s);
        addDrawableChild(migrateNameField);

        UiButton checkBtn = UiButton.primary(contentX + contentW - checkW, rowY, checkW, 18,
            migrationChecking ? "…" : "Comprobar", b -> triggerMigrationCheck());
        checkBtn.visible = !migrationChecking;
        addDrawableChild(checkBtn);

        if (migrationCheck == null || !migrationCheck.ok || migrationCheck.source == null || migrationCheck.target == null) {
            return;
        }
        AccountSideSnapshot src = migrationCheck.source;
        AccountSideSnapshot dst = migrationCheck.target;
        if (!migrationCheck.hasCollision) {
            int execY = contentTop + 178;
            addDrawableChild(UiButton.primary(contentX, execY, 150, 20, "Ejecutar migración", b -> executeMigration()));
            return;
        }

        int optStartY = contentTop + 188;
        int optX = contentX + 128;

        // 1. Playerdata (data)
        UiButton dataA = "KEEP_A".equals(migrateDataChoice)
            ? UiButton.primary(optX, optStartY, 92, 16, "Conservar A", b -> {})
            : UiButton.secondary(optX, optStartY, 92, 16, "Conservar A", b -> { migrateDataChoice = "KEEP_A"; init(); });
        dataA.visible = src.hasData;
        addDrawableChild(dataA);

        UiButton dataB = "KEEP_B".equals(migrateDataChoice)
            ? UiButton.primary(optX + 96, optStartY, 92, 16, "Conservar B", b -> {})
            : UiButton.secondary(optX + 96, optStartY, 92, 16, "Conservar B", b -> { migrateDataChoice = "KEEP_B"; init(); });
        dataB.visible = dst.hasData;
        addDrawableChild(dataB);

        // 2. Stats (stats)
        int statsY = optStartY + 22;
        UiButton statsM = "MERGE".equals(migrateStatsChoice)
            ? UiButton.primary(optX, statsY, 96, 16, "Fusionar (A+B)", b -> {})
            : UiButton.secondary(optX, statsY, 96, 16, "Fusionar (A+B)", b -> { migrateStatsChoice = "MERGE"; init(); });
        statsM.visible = src.hasStats && dst.hasStats;
        addDrawableChild(statsM);

        UiButton statsA = "KEEP_A".equals(migrateStatsChoice)
            ? UiButton.primary(optX + 100, statsY, 92, 16, "Conservar A", b -> {})
            : UiButton.secondary(optX + 100, statsY, 92, 16, "Conservar A", b -> { migrateStatsChoice = "KEEP_A"; init(); });
        statsA.visible = src.hasStats;
        addDrawableChild(statsA);

        UiButton statsB = "KEEP_B".equals(migrateStatsChoice)
            ? UiButton.primary(optX + 196, statsY, 92, 16, "Conservar B", b -> {})
            : UiButton.secondary(optX + 196, statsY, 92, 16, "Conservar B", b -> { migrateStatsChoice = "KEEP_B"; init(); });
        statsB.visible = dst.hasStats;
        addDrawableChild(statsB);

        // 3. Advancements (adv)
        int advY = optStartY + 44;
        UiButton advM = "MERGE".equals(migrateAdvChoice)
            ? UiButton.primary(optX, advY, 96, 16, "Fusionar (A+B)", b -> {})
            : UiButton.secondary(optX, advY, 96, 16, "Fusionar (A+B)", b -> { migrateAdvChoice = "MERGE"; init(); });
        advM.visible = src.hasAdv && dst.hasAdv;
        addDrawableChild(advM);

        UiButton advA = "KEEP_A".equals(migrateAdvChoice)
            ? UiButton.primary(optX + 100, advY, 92, 16, "Conservar A", b -> {})
            : UiButton.secondary(optX + 100, advY, 92, 16, "Conservar A", b -> { migrateAdvChoice = "KEEP_A"; init(); });
        advA.visible = src.hasAdv;
        addDrawableChild(advA);

        UiButton advB = "KEEP_B".equals(migrateAdvChoice)
            ? UiButton.primary(optX + 196, advY, 92, 16, "Conservar B", b -> {})
            : UiButton.secondary(optX + 196, advY, 92, 16, "Conservar B", b -> { migrateAdvChoice = "KEEP_B"; init(); });
        advB.visible = dst.hasAdv;
        addDrawableChild(advB);

        int execY = advY + 26;
        addDrawableChild(UiButton.primary(contentX, execY, 150, 20, "Ejecutar migración", b -> executeMigration()));
    }

    private void triggerMigrationCheck() {
        if (inspectingPlayerUuid == null || migrationChecking) return;
        String name = migrateNameField != null ? migrateNameField.getText().trim() : migrateTargetNameInput.trim();
        if (name.isEmpty()) {
            statusMessage = "Escribe el nombre destino antes de comprobar.";
            statusError = true;
            return;
        }
        migrationChecking = true;
        migrationCheck = null;
        com.google.gson.JsonObject req = new com.google.gson.JsonObject();
        req.addProperty("mode", migrateMode);
        req.addProperty("targetName", name);
        ClientPlayNetworking.send(new StatsRegistryActionPayload("check_migration", inspectingPlayerUuid, GSON.toJson(req)));
        init();
    }

    private void executeMigration() {
        if (inspectingPlayerUuid == null || migrationCheck == null || !migrationCheck.ok || migrationCheck.target == null) return;
        com.google.gson.JsonObject req = new com.google.gson.JsonObject();
        req.addProperty("mode", migrationCheck.mode);
        req.addProperty("targetName", migrationCheck.targetName);
        req.addProperty("targetUuid", migrationCheck.target.uuid);
        req.addProperty("dataChoice", migrateDataChoice);
        req.addProperty("statsChoice", migrateStatsChoice);
        req.addProperty("advChoice", migrateAdvChoice);
        ClientPlayNetworking.send(new StatsRegistryActionPayload("execute_migration", inspectingPlayerUuid, GSON.toJson(req)));
        closePlayerDetail();
    }

    private void renderMigrateSubtab(DrawContext c, int contentX, int y, int contentW, int lBottom) {
        if (migrationChecking) {
            c.drawTextWithShadow(textRenderer, "Comprobando cuenta destino y archivos en disco…",
                contentX, y + 8, Theme428.TEXT_SECONDARY);
            return;
        }
        if (migrationCheck == null) {
            c.drawText(textRenderer, "Elige Premium (v4) o No Premium (v3), escribe el nombre destino y pulsa Comprobar.",
                contentX, y + 8, Theme428.TEXT_SECONDARY, false);
            return;
        }
        if (!migrationCheck.ok) {
            Theme428.drawCard(c, contentX, y, contentW, 34, 0xFF28181A, 0xFFD96B6B);
            c.drawTextWithShadow(textRenderer, "No se puede migrar:", contentX + 10, y + 6, 0xFFF29A9A);
            c.drawText(textRenderer, Theme428.ellipsize(textRenderer, migrationCheck.error, contentW - 20),
                contentX + 10, y + 19, Theme428.TEXT_PRIMARY, false);
            return;
        }

        int cardGap = 8;
        int cardW = (contentW - cardGap) / 2;
        int cardH = 72;
        drawMigrateSideCard(c, contentX, y, cardW, cardH, "A \u00B7 Origen", migrationCheck.source);
        drawMigrateSideCard(c, contentX + cardW + cardGap, y, cardW, cardH, "B \u00B7 Destino", migrationCheck.target);

        int infoY = y + cardH + 8;
        if (!migrationCheck.hasCollision) {
            c.drawTextWithShadow(textRenderer, "Sin colisiones en B. Se moverán todos los archivos existentes de A hacia B.",
                contentX, infoY, 0xFF8BE0B2);
            return;
        }

        c.drawTextWithShadow(textRenderer, "Colisión detectada en B. Elige qué conservar o fusionar en cada campo:",
            contentX, infoY, 0xFFE59B53);
        int optStartY = infoY + 18;
        c.drawText(textRenderer, "Playerdata (data):", contentX, optStartY + 4, Theme428.TEXT_PRIMARY, false);
        c.drawText(textRenderer, "Estadísticas (stats):", contentX, optStartY + 26, Theme428.TEXT_PRIMARY, false);
        c.drawText(textRenderer, "Logros (adv):", contentX, optStartY + 48, Theme428.TEXT_PRIMARY, false);

        AccountSideSnapshot src = migrationCheck.source;
        AccountSideSnapshot dst = migrationCheck.target;
        if (src != null && dst != null && (src.invSlots + src.enderSlots) > 0 && (dst.invSlots + dst.enderSlots) > 0) {
            c.drawText(textRenderer, "Tip: ambos tienen ítems; si quieres rescatar de los dos, usa antes 'Abrir editor inv.'",
                contentX + 160, optStartY + 76, 0xFFE5C46B, false);
        }
    }

    private void drawLookupSideCard(DrawContext c, int x, int y, int w, int h, String heading, NameLookupSide side, boolean offlineCaseNote) {
        boolean found = side != null && side.found && side.account != null;
        boolean inRegistry = found && side.inRegistry;
        int bg = inRegistry ? 0xFF16241C : Theme428.CARD_BG;
        int border = inRegistry ? 0xFF43A06A : (found ? Theme428.BORDER_SUBTLE : 0xFF5A2A2A);
        Theme428.drawCard(c, x, y, w, h, bg, border);

        c.drawTextWithShadow(textRenderer, heading, x + 10, y + 8, Theme428.TEXT_PRIMARY);
        if (side == null) {
            return;
        }
        if (!found) {
            String err = side.error != null && !side.error.isBlank() ? side.error : "Sin resultados.";
            c.drawText(textRenderer, Theme428.ellipsize(textRenderer, err, w - 20), x + 10, y + 26, 0xFFF29A9A, false);
            return;
        }

        AccountSideSnapshot acc = side.account;
        String statusText = inRegistry ? "ENCONTRADO EN EL REGISTRO" : "No existe en el registro";
        int statusCol = inRegistry ? 0xFF8BE0B2 : Theme428.TEXT_MUTED;
        c.drawTextWithShadow(textRenderer, statusText, x + 10, y + 22, statusCol);

        c.drawText(textRenderer, Theme428.ellipsize(textRenderer, "UUID: " + acc.uuid, w - 20),
            x + 10, y + 36, Theme428.TEXT_SECONDARY, false);

        String targetAssign = (side.canonicalName != null && !side.canonicalName.isBlank())
            ? side.canonicalName
            : (lookupQueryResult != null ? lookupQueryResult.queryName : "");
        c.drawText(textRenderer, Theme428.ellipsize(textRenderer, "Nick: " + targetAssign, w - 20),
            x + 10, y + 48, Theme428.TEXT_PRIMARY, false);

        if (inRegistry) {
            RegistryEntrySnapshot reg = entriesByUuid.get(acc.uuid);
            String currentName = (reg != null && reg.name != null && !reg.name.isBlank()) ? reg.name : "(sin nick)";
            String typeTxt = reg != null && reg.type != null ? reg.type : acc.type;
            c.drawText(textRenderer, Theme428.ellipsize(textRenderer, "Actual: " + currentName + "  [" + typeTxt + "]", w - 20),
                x + 10, y + 60, Theme428.ACCENT_GOLD, false);

            int bx = x + 10;
            int by = y + 74;
            bx += drawPresenceBadge(c, bx, by, "data", acc.hasData) + 4;
            bx += drawPresenceBadge(c, bx, by, "stats", acc.hasStats) + 4;
            drawPresenceBadge(c, bx, by, "adv", acc.hasAdv);

            String extra = "Inv: " + acc.invSlots + "  ·  Ender: " + acc.enderSlots + (acc.online ? "  ·  ONLINE" : "");
            c.drawText(textRenderer, Theme428.ellipsize(textRenderer, extra, w - 20),
                x + 10, y + 92, acc.online ? 0xFF8BE0B2 : Theme428.TEXT_MUTED, false);
        } else {
            String note = offlineCaseNote
                ? "Calculada con OfflinePlayer:<nick> (sensible a mayúsculas)."
                : "La cuenta existe en Mojang, pero no tiene entrada en el registro.";
            c.drawText(textRenderer, Theme428.ellipsize(textRenderer, note, w - 20),
                x + 10, y + 64, Theme428.TEXT_MUTED, false);
        }
    }

    private void initLookupTabWidgets(int contentTop) {
        int areaX = panelX + 12;
        int areaW = panelW - 24;
        int btnW = 98;
        int fieldW = Math.max(140, areaW - btnW - 8);
        lookupQueryField = new UiTextField(textRenderer, areaX, contentTop + 8, fieldW, 20, "Escribe un nick (1-16 caracteres)…");
        lookupQueryField.setMaxLength(16);
        lookupQueryField.setText(lookupQueryInput);
        lookupQueryField.setChangedListener(s -> lookupQueryInput = s);
        addDrawableChild(lookupQueryField);

        UiButton searchBtn = UiButton.primary(areaX + areaW - btnW, contentTop + 8, btnW, 20,
            lookupQueryInFlight ? "…" : "Consultar", b -> triggerNameLookup());
        searchBtn.visible = !lookupQueryInFlight;
        addDrawableChild(searchBtn);

        if (lookupQueryInFlight || lookupQueryResult == null) {
            return;
        }

        int cardGap = 10;
        int cardW = (areaW - cardGap) / 2;
        int cardY = contentTop + 42;
        int cardH = 148;

        addLookupSideButtons(areaX, cardY, cardW, cardH, lookupQueryResult.online);
        addLookupSideButtons(areaX + cardW + cardGap, cardY, cardW, cardH, lookupQueryResult.offline);
    }

    private void addLookupSideButtons(int cardX, int cardY, int cardW, int cardH, NameLookupSide side) {
        if (side == null || !side.found || side.account == null || !side.inRegistry) {
            return;
        }
        String uuid = side.account.uuid;
        RegistryEntrySnapshot entry = entriesByUuid.get(uuid);
        String assignName = (side.canonicalName != null && !side.canonicalName.isBlank())
            ? side.canonicalName
            : (lookupQueryResult != null ? lookupQueryResult.queryName : "");
        boolean alreadySameName = entry != null && assignName.equals(entry.name);

        int btnY = cardY + cardH - 28;
        int gap = 4;
        int btnW = Math.max(52, (cardW - 20 - gap * 2) / 3);

        UiButton assignBtn = UiButton.primary(cardX + 10, btnY, btnW, 18,
            alreadySameName ? "Asignado" : "Asignar", b -> {
                if (assignName.isBlank()) return;
                statusMessage = "Asignando nombre '" + assignName + "'…";
                statusError = false;
                ClientPlayNetworking.send(new StatsRegistryActionPayload("assign_entry_name", uuid, assignName));
            });
        assignBtn.visible = !alreadySameName && !assignName.isBlank();
        addDrawableChild(assignBtn);

        boolean armed = uuid.equals(armedLookupDeleteUuid);
        UiButton deleteBtn = UiButton.danger(cardX + 10 + btnW + gap, btnY, btnW, 18,
            armed ? "¿Borrar?" : "Borrar", b -> {
                if (side.account.online) return;
                if (!uuid.equals(armedLookupDeleteUuid)) {
                    armedLookupDeleteUuid = uuid;
                    armedLookupDeleteUntilMs = System.currentTimeMillis() + 4000L;
                    init();
                    return;
                }
                armedLookupDeleteUuid = null;
                statusMessage = "Borrando entrada " + uuid + "…";
                statusError = false;
                ClientPlayNetworking.send(new StatsRegistryActionPayload("delete_entry", uuid, ""));
            });
        deleteBtn.visible = !side.account.online;
        addDrawableChild(deleteBtn);

        UiButton detailBtn = UiButton.secondary(cardX + 10 + (btnW + gap) * 2, btnY, btnW, 18,
            "Detalle", b -> {
                if (entry == null) return;
                activeTab = Tab.REGISTRY;
                openPlayerDetail(entry);
            });
        detailBtn.visible = entry != null;
        addDrawableChild(detailBtn);
    }

    private void triggerNameLookup() {
        if (lookupQueryInFlight) return;
        String name = lookupQueryField != null ? lookupQueryField.getText().trim() : lookupQueryInput.trim();
        if (name.isEmpty() || name.length() > 16) {
            statusMessage = "Ingresa un nombre válido (1-16 caracteres).";
            statusError = true;
            return;
        }
        lookupQueryInput = name;
        lookupQueryInFlight = true;
        armedLookupDeleteUuid = null;
        statusMessage = "Consultando UUID Online y Offline para '" + name + "'…";
        statusError = false;
        ClientPlayNetworking.send(new StatsRegistryActionPayload("lookup_name_uuids", "", name));
        init();
    }

    private void syncLookupSideWithRegistry(NameLookupSide side) {
        if (side == null || side.account == null || side.account.uuid == null) return;
        side.inRegistry = entriesByUuid.containsKey(side.account.uuid);
    }

    private void renderLookupTab(DrawContext c, int mx, int my) {
        int areaX = panelX + 12;
        int areaW = panelW - 24;
        int contentTop = tabBarY() + TAB_BAR_H;
        int cardY = contentTop + 42;

        if (lookupQueryInFlight) {
            c.drawTextWithShadow(textRenderer, "Consultando Mojang (v4) y calculando Offline (v3)…",
                areaX, cardY + 6, Theme428.TEXT_SECONDARY);
            return;
        }
        if (lookupQueryResult == null) {
            c.drawText(textRenderer, "Escribe un nick y pulsa Consultar para comprobar si su UUID Online (v4) u Offline (v3) está en el registro.",
                areaX, cardY + 6, Theme428.TEXT_SECONDARY, false);
            c.drawText(textRenderer, "Nota: Offline (v3) distingue mayúsculas y minúsculas (OfflinePlayer:<nick>).",
                areaX, cardY + 20, Theme428.TEXT_MUTED, false);
            return;
        }

        int cardGap = 10;
        int cardW = (areaW - cardGap) / 2;
        int cardH = 148;
        drawLookupSideCard(c, areaX, cardY, cardW, cardH, "Online \u00B7 Mojang (v4)", lookupQueryResult.online, false);
        drawLookupSideCard(c, areaX + cardW + cardGap, cardY, cardW, cardH, "Offline \u00B7 No Premium (v3)", lookupQueryResult.offline, true);
    }

    private void drawMigrateSideCard(DrawContext c, int x, int y, int w, int h, String heading, AccountSideSnapshot side) {
        if (side == null) return;
        Theme428.drawCard(c, x, y, w, h, Theme428.CARD_BG, Theme428.BORDER_SUBTLE);
        String ver = side.uuidVersion == 4 ? "v4" : (side.uuidVersion == 3 ? "v3" : "v?");
        String title = heading + " · " + (side.name != null && !side.name.isEmpty() ? side.name : "(sin nick)") + " [" + ver + "]";
        c.drawTextWithShadow(textRenderer, Theme428.ellipsize(textRenderer, title, w - 16),
            x + 8, y + 6, Theme428.TEXT_PRIMARY);
        c.drawText(textRenderer, Theme428.ellipsize(textRenderer, side.uuid, w - 16),
            x + 8, y + 18, Theme428.TEXT_MUTED, false);

        int bx = x + 8;
        int by = y + 31;
        bx += drawPresenceBadge(c, bx, by, "data", side.hasData) + 4;
        bx += drawPresenceBadge(c, bx, by, "stats", side.hasStats) + 4;
        drawPresenceBadge(c, bx, by, "adv", side.hasAdv);

        String statsLine = String.format(Locale.US, "Inv:%d Ender:%d · Min:%d · Adv:%d",
            side.invSlots, side.enderSlots, side.mined, side.advDoneCount);
        c.drawText(textRenderer, Theme428.ellipsize(textRenderer, statsLine, w - 16),
            x + 8, y + 52, Theme428.TEXT_SECONDARY, false);
    }

    private int drawPresenceBadge(DrawContext c, int x, int y, String label, boolean present) {
        String txt = label + (present ? ": Sí" : ": No");
        int bg = present ? 0xFF1A2A22 : 0xFF1E1E24;
        int fg = present ? 0xFF8BE0B2 : Theme428.TEXT_MUTED;
        Theme428.drawBadge(c, textRenderer, x, y, txt, bg, fg);
        return textRenderer.getWidth(txt) + 10;
    }

    private void renderPlayerDetailInventory(
        DrawContext c, int mx, int my, float delta, int contentX, int lTop, int contentW, int lBottom
    ) {
        if (!inspectingPlayerDetail.hasPlayerdata) {
            c.drawCenteredTextWithShadow(textRenderer, "Sin archivo playerdata (.dat).",
                contentX + contentW / 2, lTop + 80, Theme428.TEXT_SECONDARY);
            return;
        }
        int viewH = Math.max(1, lBottom - lTop);
        int maxL = maxPlayerDetailScrollPx();
        targetPlayerDetailScroll = Math.max(0, Math.min(targetPlayerDetailScroll, maxL));
        playerDetailScroll += (targetPlayerDetailScroll - playerDetailScroll) * Math.min(1.0, delta * 0.45 + 0.25);
        playerDetailScroll = Math.max(0, Math.min(playerDetailScroll, maxL));

        ItemSlotSnapshot hoveredSnap = null;
        int baseY = lTop - (int) Math.round(playerDetailScroll);
        c.enableScissor(panelX + SIDEBAR_W + 2, lTop, panelX + panelW - 8, lBottom);

        // Armor + Offhand row
        c.drawText(textRenderer, "Equipo (Casco · Pechera · Pantalón · Botas · Offhand)", contentX, baseY + 2, Theme428.TEXT_SECONDARY, false);
        int[] eqSlots = {39, 38, 37, 36, 40};
        for (int i = 0; i < eqSlots.length; i++) {
            int sx = contentX + i * 20;
            int sy = baseY + 13;
            ItemSlotSnapshot found = drawSlotBox(c, sx, sy, eqSlots[i], inspectingInvStacks, inspectingPlayerDetail.inventory, mx, my, lTop, lBottom);
            if (found != null) hoveredSnap = found;
        }

        // Main inventory (9x3) + Hotbar (9x1)
        int invY = baseY + 38;
        c.drawText(textRenderer, "Inventario", contentX, invY, Theme428.TEXT_SECONDARY, false);
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                int slot = 9 + row * 9 + col;
                ItemSlotSnapshot found = drawSlotBox(c, contentX + col * 20, invY + 11 + row * 20, slot,
                    inspectingInvStacks, inspectingPlayerDetail.inventory, mx, my, lTop, lBottom);
                if (found != null) hoveredSnap = found;
            }
        }
        for (int col = 0; col < 9; col++) {
            ItemSlotSnapshot found = drawSlotBox(c, contentX + col * 20, invY + 75, col,
                inspectingInvStacks, inspectingPlayerDetail.inventory, mx, my, lTop, lBottom);
            if (found != null) hoveredSnap = found;
        }

        // Ender Chest (9x3) - to the right if wide enough, else below
        int enderX = (contentW >= 380) ? (contentX + 196) : contentX;
        int enderY = (contentW >= 380) ? invY : (invY + 102);
        c.drawText(textRenderer, "Ender Chest", enderX, enderY, Theme428.TEXT_SECONDARY, false);
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                int slot = row * 9 + col;
                ItemSlotSnapshot found = drawSlotBox(c, enderX + col * 20, enderY + 11 + row * 20, slot,
                    inspectingEnderStacks, inspectingPlayerDetail.enderChest, mx, my, lTop, lBottom);
                if (found != null) hoveredSnap = found;
            }
        }

        c.disableScissor();
        if (hoveredSnap != null && hoveredSnap.tooltip != null && !hoveredSnap.tooltip.isEmpty()) {
            List<Text> tipLines = new ArrayList<>(hoveredSnap.tooltip.size());
            for (String line : hoveredSnap.tooltip) {
                tipLines.add(Text.literal(line));
            }
            c.drawTooltip(textRenderer, tipLines, mx, my);
        }
    }

    private ItemSlotSnapshot drawSlotBox(
        DrawContext c, int sx, int sy, int slot,
        Map<Integer, ItemStack> stacks, List<ItemSlotSnapshot> snapshots,
        int mx, int my, int lTop, int lBottom
    ) {
        Theme428.drawCard(c, sx, sy, 18, 18, 0xFF121218, 0xFF2D2D38);
        ItemStack stack = stacks.getOrDefault(slot, ItemStack.EMPTY);
        if (!stack.isEmpty()) {
            c.drawItem(stack, sx + 1, sy + 1);
            c.drawStackOverlay(textRenderer, stack, sx + 1, sy + 1);
            if (mx >= sx && mx < sx + 18 && my >= sy && my < sy + 18 && my >= lTop && my < lBottom) {
                if (snapshots != null) {
                    for (ItemSlotSnapshot snap : snapshots) {
                        if (snap.slot == slot) return snap;
                    }
                }
            }
        }
        return null;
    }

    static ItemStack resolveStatIconStack(String category, String rawKey) {
        Identifier id = Identifier.tryParse(rawKey);
        if (id == null) return ItemStack.EMPTY;
        if ("mined".equals(category) && Registries.BLOCK.containsId(id)) {
            Item asItem = Registries.BLOCK.get(id).asItem();
            return asItem != Items.AIR ? new ItemStack(asItem) : ItemStack.EMPTY;
        }
        if (("used".equals(category) || "crafted".equals(category) || "broken".equals(category)
            || "picked_up".equals(category) || "dropped".equals(category)) && Registries.ITEM.containsId(id)) {
            Item item = Registries.ITEM.get(id);
            return item != Items.AIR ? new ItemStack(item) : ItemStack.EMPTY;
        }
        if (("killed".equals(category) || "killed_by".equals(category)) && Registries.ENTITY_TYPE.containsId(id)) {
            EntityType<?> et = Registries.ENTITY_TYPE.get(id);
            SpawnEggItem egg = SpawnEggItem.forEntity(et);
            if (egg != null) return new ItemStack(egg);
            if (et == EntityType.PLAYER) return new ItemStack(Items.PLAYER_HEAD);
            if (et == EntityType.ENDER_DRAGON) return new ItemStack(Items.DRAGON_HEAD);
            if (et == EntityType.WITHER) return new ItemStack(Items.WITHER_SKELETON_SKULL);
            return new ItemStack(Items.IRON_SWORD);
        }
        return ItemStack.EMPTY;
    }

    static String resolveStatDisplayName(String category, String rawKey) {
        Identifier id = Identifier.tryParse(rawKey);
        if (id != null) {
            if ("mined".equals(category) && Registries.BLOCK.containsId(id)) {
                return Registries.BLOCK.get(id).getName().getString();
            }
            if (("used".equals(category) || "crafted".equals(category) || "broken".equals(category)
                || "picked_up".equals(category) || "dropped".equals(category)) && Registries.ITEM.containsId(id)) {
                return Registries.ITEM.get(id).getName().getString();
            }
            if (("killed".equals(category) || "killed_by".equals(category)) && Registries.ENTITY_TYPE.containsId(id)) {
                return Registries.ENTITY_TYPE.get(id).getName().getString();
            }
            if ("custom".equals(category)) {
                String transKey = "stat." + id.getNamespace() + "." + id.getPath();
                String translated = Text.translatable(transKey).getString();
                if (!translated.equals(transKey)) {
                    return translated;
                }
            }
        }
        return rawKey != null ? rawKey : "";
    }

    static String formatStatValue(String category, String rawKey, int value) {
        if ("custom".equals(category) && rawKey != null) {
            String path = rawKey.contains(":") ? rawKey.substring(rawKey.indexOf(':') + 1) : rawKey;
            if ("play_time".equals(path) || "total_world_time".equals(path) || "time_since_death".equals(path)
                || "time_since_rest".equals(path) || "sneak_time".equals(path)) {
                long secs = Math.max(0L, value) / 20L;
                if (secs < 60L) return secs + "s";
                long mins = secs / 60L;
                if (mins < 60L) return mins + "m " + (secs % 60L) + "s";
                long hours = mins / 60L;
                if (hours < 24L) return hours + "h " + (mins % 60L) + "m";
                long days = hours / 24L;
                return days + "d " + (hours % 24L) + "h";
            }
            if (path.endsWith("_one_cm")) {
                double meters = value / 100.0;
                if (meters >= 1000.0) {
                    return String.format(Locale.US, "%.2f km", meters / 1000.0);
                }
                if (meters >= 1.0) {
                    return String.format(Locale.US, "%.1f m", meters);
                }
                return value + " cm";
            }
            if (path.startsWith("damage_")) {
                return String.format(Locale.US, "%.1f \u2764", value / 20.0);
            }
        }
        return String.format(Locale.US, "%,d", value);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (draggingScrollbar) {
            if (activeTab == Tab.REGISTRY && inspectingPlayerUuid != null) {
                int lTop = tabBarY() + TAB_BAR_H + ("STATS".equals(playerDetailSubtab) ? 90 : 50);
                int lBottom = listBottom();
                int maxL = maxPlayerDetailScrollPx();
                double frac = Math.max(0.0, Math.min(1.0, (my - lTop) / Math.max(1.0, lBottom - lTop)));
                targetPlayerDetailScroll = playerDetailScroll = frac * maxL;
                return true;
            }
            int lTop = listTop();
            int lBottom = listBottom();
            int maxL = maxActiveScrollPx();
            double frac = Math.max(0.0, Math.min(1.0, (my - lTop) / Math.max(1.0, lBottom - lTop)));
            targetListScroll = listScroll = frac * maxL;
            return true;
        }
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double hAmt, double vAmt) {
        if (activeTab == Tab.REGISTRY && inspectingPlayerUuid != null) {
            int lTop = tabBarY() + TAB_BAR_H + ("STATS".equals(playerDetailSubtab) ? 90 : 50);
            int lBottom = listBottom();
            if (my >= lTop && my < lBottom && mx >= panelX + SIDEBAR_W) {
                int maxDetail = maxPlayerDetailScrollPx();
                targetPlayerDetailScroll = Math.max(0.0, Math.min(maxDetail, targetPlayerDetailScroll - vAmt * 24.0));
                return true;
            }
        }
        if (my >= listTop() && my < listBottom()) {
            int maxL = maxActiveScrollPx();
            targetListScroll = Math.max(0.0, Math.min(maxL, targetListScroll - vAmt * 26.0));
            return true;
        }
        return super.mouseScrolled(mx, my, hAmt, vAmt);
    }

    @Override
    public void removed() {
        if (client != null && client.getNetworkHandler() != null) {
            ClientPlayNetworking.send(new StatsRegistryActionPayload("close_screen", "", ""));
        }
        super.removed();
    }
}
