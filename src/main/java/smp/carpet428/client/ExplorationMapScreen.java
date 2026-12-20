package smp.carpet428.client;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;

import java.util.*;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import com.mojang.blaze3d.platform.InputConstants;
import smp.carpet428.client.ui.Theme428;
import smp.carpet428.client.ui.UiButton;
import smp.carpet428.client.ui.UiScreen;
import smp.carpet428.client.ui.UiTextField;
import smp.carpet428.network.*;

/**
 * Mapa del servidor, un píxel por bloque. Las texturas son temporales y se liberan al cerrar.
 * Mapa a la izquierda con capas, zoom y ajustes flotantes; a la derecha un panel plegable con
 * buscador, lista de zonas y acciones de la zona seleccionada.
 */
final class ExplorationMapScreen extends UiScreen {
    private static final int HEADER_H = 44;
    private static final int FOOTER_H = 18;
    private static final int SIDE_W = 172;
    private static final int ROW_H = 20;
    private static final int SEL_H = 64;
    private static final int POP_W = 176;
    private static final int POP_H = 88;
    private static final String[] DIMS = {"minecraft:overworld", "minecraft:the_nether", "minecraft:the_end"};
    private static final String[] DIM_NAMES = {"Overworld", "Nether", "End"};

    private List<ExplorationMapOpenPayload.Area> areas;
    private final MapTileLayer layer = new MapTileLayer();
    /** El último mapa abierto, para soltarlo si se cambia de servidor con él en pantalla. */
    private static ExplorationMapScreen last;
    private String dimension;
    /** Zoom mínimo: un píxel son 32 bloques (nivel de tesela más alejado). */
    private static final double MIN_ZOOM = 1.0 / (1 << smp.carpet428.exploration.MapTiles.MAX_LEVEL);
    private double centerX, centerZ, zoom = 1;
    private int maxRequests;
    private float mspt;
    private long lastStatusRequest;
    private int lastStatusCell = Integer.MIN_VALUE;
    /** Demás jugadores de la dimensión según el servidor (vacío si la regla mapShowAllPlayers está apagada). */
    private List<ExplorationMapStatusPayload.Player> serverPlayers = List.of();
    private String serverPlayersDimension = "";
    /** Último bioma que dio el servidor y para qué bloque. */
    /** Biomas que ha mandado el servidor, por cuadrado de 64×64: "dimensión x z" → id por celda de 4×4. */
    private static final Map<String, List<String>> BIOME_AREAS = new LinkedHashMap<>(256, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, List<String>> e) { return size() > 4096; }
    };
    /** Conexión a la que pertenecen los biomas guardados: al cambiar de mundo o servidor se tiran. */
    private static Object biomeConnection;
    /** El último bioma mostrado, para no dejar el hueco vacío mientras llega el siguiente. */
    private String lastBiome = "";

    private boolean dragging, selecting, formOpen;
    private boolean showChunkGrid, showRegionGrid, showLabels = true, showWaypoints = true, stateRequested;
    private boolean sideOpen = true, settingsOpen, deleteArmed, clearArmed;
    private double lastX, lastY, pressX, pressY;
    private int selStartChunkX, selStartChunkZ, selEndChunkX, selEndChunkZ;
    private String selectedName;
    private double listScroll;

    private int mapL, mapT, mapR, mapB;
    private int sideX, sideY, sideB;
    private int popX, popY;
    private int formX, formY, formW, formH;

    private final UiButton[] dimTabs = new UiButton[3];
    private UiButton chunkGridButton, regionGridButton, labelsButton, waypointsButton, roofButton, sideToggle;
    /** En el Nether, pintar el techo de bedrock (si no, se ve el suelo de debajo). Activado de inicio; se recuerda entre aperturas. */
    private static boolean netherRoof = true;
    /** Perímetros y almacenes encima del mapa; los botones se recuerdan entre aperturas. */
    private static boolean showPerimeters = true, showStorages = true;
    private static List<MapOverlaysPayload.Overlay> overlays = List.of();
    private static final int PERIMETER_COLOR = 0xFF4FD1A5;
    private static final int STORAGE_COLOR = 0xFFB98CF5;
    private UiButton perimetersButton, storagesButton;
    private final UiButton[] snapButtons = new UiButton[3];
    /** Borde inferior de la barra de botones de arriba (puede ocupar dos filas si el mapa es estrecho). */
    private int toolbarBottom;
    /** Precisión de la selección con clic derecho; se recuerda entre aperturas. */
    enum Snap {
        BLOCK(1, "bloques"), CHUNK(16, "chunks"), REGION(512, "regiones");
        final int size;
        final String label;
        Snap(int size, String label) { this.size = size; this.label = label; }
        Snap next() { return values()[(ordinal() + 1) % values().length]; }
    }
    private static Snap snapMode = Snap.BLOCK;
    private UiButton zoomOutButton, zoomLabelButton, zoomInButton, meButton, settingsButton;
    private UiButton maxReqButton, reloadButton, clearAllButton;
    private UiButton goButton, editButton, deleteButton;
    private UiButton submitButton, cancelButton;
    private UiTextField nameField, searchField;
    private ExplorationMapOpenPayload.Area editingArea;

    /** Qué se crea con el área marcada con clic derecho. */
    enum Kind { WAYPOINT, ZONE, PERIMETER, STORAGE }
    private static final int PROJECT_ROW_H = 14;
    private static final int PROJECT_ROWS = 5;
    /** Tipo del formulario abierto; null con el formulario abierto es el menú para elegir qué crear. */
    private Kind formKind = Kind.ZONE;
    /** Selección en bloques; las de chunk (selStartChunkX…) se sacan de aquí para las zonas. */
    private int selStartX, selStartZ, selEndX, selEndZ;
    private UiTextField yMinField, yMaxField, wpYField;
    /** Zona ya creada sobre la que se ha hecho clic derecho sin arrastrar: el menú ofrece editarla. */
    private ExplorationMapOpenPayload.Area clickedArea;
    /** Nombre de un waypoint que ya existe y que se moverá si se confirma otra vez. */
    private String moveArmed;
    private UiButton waypointChoice, zoneChoice, perimeterChoice, storageChoice;
    private String storageProject;
    private double projectScroll;
    private String formError = "";
    private long awaitingSince;
    private String toast = "";
    private long toastUntil;

    // Modo selector: el mapa abierto desde Perímetros o desde un proyecto para marcar un área y volver.
    private static Kind pendingKind;
    private static String pendingTarget;
    private static net.minecraft.client.gui.screens.Screen pendingReturn;
    private static String pendingRefresh;
    private static long pendingAt;
    private Kind pickKind;
    private String pickTarget;
    private net.minecraft.client.gui.screens.Screen returnScreen;
    private String returnRefresh;

    ExplorationMapScreen(ExplorationMapOpenPayload data) {
        super(Component.literal("Mapa de exploración"));
        last = this;
        dimension = data.dimension();
        centerX = data.centerChunkX() * 16.0;
        centerZ = data.centerChunkZ() * 16.0;
        maxRequests = data.maxRequests();
        mspt = data.mspt();
        areas = data.areas();
        // Las áreas de encima llegan justo después de abrir; las de una apertura anterior (u otro servidor) no valen.
        overlays = List.of();
        if (pendingKind != null && System.currentTimeMillis() - pendingAt < 15_000) {
            pickKind = pendingKind;
            pickTarget = pendingTarget;
            returnScreen = pendingReturn;
            returnRefresh = pendingRefresh;
        }
        pendingKind = null;
        pendingTarget = null;
        pendingReturn = null;
        pendingRefresh = null;
    }

    /**
     * Abre el mapa para marcar un área de ese tipo y volver a la pantalla de origen al terminar.
     * Devuelve false si el mapa no está disponible en este servidor (regla explorationManager apagada).
     */
    static boolean openPicker(Kind kind, String target, net.minecraft.client.gui.screens.Screen from, String refreshScreen) {
        if (!DockOverlay428.state().exploration || !ClientPlayNetworking.canSend(MapSelectionPayload.ID)) return false;
        pendingKind = kind;
        pendingTarget = target;
        pendingReturn = from;
        pendingRefresh = refreshScreen;
        pendingAt = System.currentTimeMillis();
        ClientPlayNetworking.send(new ScreenOpenRequestPayload("exploration"));
        return true;
    }

    /** Se acabó la conexión: el mapa abierto y lo que se iba a marcar en él eran de ese servidor. */
    static void forgetConnection() {
        if (last != null) last.layer.close();
        last = null;
        overlays = List.of();
        pendingKind = null;
        pendingTarget = null;
        pendingReturn = null;
        pendingRefresh = null;
    }

    /** Al guardar, el servidor manda la lista de zonas otra vez; el mapa y las texturas se quedan como están. */
    void replaceData(ExplorationMapOpenPayload data) {
        areas = data.areas();
        maxRequests = data.maxRequests();
        mspt = data.mspt();
        if (selected() == null) selectedName = null;
        if (maxReqButton != null) maxReqButton.setLabel("Peticiones: " + maxRequests);
    }

    void acceptRegions(ExplorationMapRegionsPayload p) { layer.acceptRegions(p); }

    void clientTileSaved(smp.carpet428.exploration.IdentidadServidor.Mapa mapa, String cacheDim, int level, int x, int z, smp.carpet428.exploration.MapPainter.Columns cols) { layer.clientTileSaved(mapa, cacheDim, level, x, z, cols); }

    void acceptStatus(String requestedDimension, ExplorationMapStatusPayload p) {
        mspt = p.mspt();
        if (p.hasPlayers()) {
            serverPlayers = p.players();
            serverPlayersDimension = requestedDimension;
        }
        if (p.biomes().size() == ExplorationMapStatusPayload.CELLS * ExplorationMapStatusPayload.CELLS)
            BIOME_AREAS.put(areaKey(requestedDimension, p.x(), p.z()), p.biomes());
    }

    /** Dimensión de la última petición de estado, para saber a qué se refiere la respuesta. */
    private static String statusDimension = "";
    static String statusDimension() { return statusDimension; }

    // ---------------------------------------------------------------- layout

    private void computeLayout() {
        panelX = 10;
        panelY = 8;
        panelW = Math.max(360, width - 20);
        panelH = Math.max(240, height - 16);
        mapL = panelX + 8;
        mapT = panelY + HEADER_H + 6;
        mapB = panelY + panelH - FOOTER_H - 4;
        mapR = panelX + panelW - 8 - (sideOpen ? SIDE_W + 6 : 0);
        sideX = mapR + 6;
        sideY = mapT;
        sideB = mapB;
        popX = mapR - 6 - POP_W;
        popY = mapB - 6 - 16 - 4 - POP_H;
        formW = Math.min(264, panelW - 24);
        formH = formHeight();
        formX = (width - formW) / 2;
        formY = (height - formH) / 2;
    }

    @Override
    protected void init() {
        // Al cambiar el tamaño de la ventana se recrean los controles: se conserva lo escrito.
        String oldSearch = searchField != null ? searchField.getValue() : "";
        String oldName = nameField != null ? nameField.getValue() : "";
        clearWidgets();
        computeLayout();

        for (int i = 0; i < 3; i++) {
            String dim = DIMS[i];
            dimTabs[i] = UiButton.secondary(0, 0, 64, 20, DIM_NAMES[i], b -> dimension(dim));
            addRenderableWidget(dimTabs[i]);
        }

        chunkGridButton = UiButton.secondary(0, 0, 50, 16, "Chunks", b -> showChunkGrid = !showChunkGrid);
        chunkGridButton.setTooltip(Tooltip.create(Component.literal("Cuadrícula de chunks (16×16)")));
        regionGridButton = UiButton.secondary(0, 0, 60, 16, "Regiones", b -> showRegionGrid = !showRegionGrid);
        regionGridButton.setTooltip(Tooltip.create(Component.literal("Cuadrícula de regiones (.mca, 512×512)")));
        labelsButton = UiButton.secondary(0, 0, 60, 16, "Etiquetas", b -> showLabels = !showLabels);
        labelsButton.setTooltip(Tooltip.create(Component.literal("Nombres de las zonas. Las que se pisan se ocultan; pasa el ratón o acerca el zoom para verlas")));
        waypointsButton = UiButton.secondary(0, 0, 64, 16, "Waypoints", b -> showWaypoints = !showWaypoints);
        waypointsButton.setTooltip(Tooltip.create(Component.literal("Waypoints de esta dimensión. Clic en uno para ir (creativo o espectador)")));
        sideToggle = UiButton.secondary(0, 0, 58, 16, "", b -> sideOpen = !sideOpen);
        addRenderableWidget(chunkGridButton);
        addRenderableWidget(regionGridButton);
        addRenderableWidget(labelsButton);
        addRenderableWidget(waypointsButton);
        perimetersButton = UiButton.secondary(0, 0, 70, 16, "Perímetros", b -> showPerimeters = !showPerimeters);
        perimetersButton.setTooltip(Tooltip.create(Component.literal("Perímetros de la pestaña Perímetros, en verde")));
        storagesButton = UiButton.secondary(0, 0, 66, 16, "Almacenes", b -> showStorages = !showStorages);
        storagesButton.setTooltip(Tooltip.create(Component.literal("Almacenes de los proyectos, en morado")));
        addRenderableWidget(perimetersButton);
        addRenderableWidget(storagesButton);
        for (Snap mode : Snap.values()) {
            String label = mode.label.substring(0, 1).toUpperCase(Locale.ROOT) + mode.label.substring(1);
            UiButton btn = UiButton.secondary(0, 0, font.width(label) + 12, 16, label, b -> setSnap(mode));
            String unit = switch (mode) {
                case BLOCK -> "bloque a bloque";
                case CHUNK -> "por chunks enteros (16×16)";
                case REGION -> "por regiones enteras (512×512)";
            };
            btn.setTooltip(Tooltip.create(Component.literal("Marcar el área " + unit + ". Tecla G para cambiar")));
            snapButtons[mode.ordinal()] = btn;
            addRenderableWidget(btn);
        }
        roofButton = UiButton.secondary(0, 0, 44, 16, "Techo", b -> netherRoof = !netherRoof);
        roofButton.setTooltip(Tooltip.create(Component.literal("Ver el techo de bedrock del Nether, o el suelo de debajo")));
        addRenderableWidget(roofButton);
        if (!stateRequested) {
            stateRequested = true;
            Menu428Screen.requestState();
        }
        addRenderableWidget(sideToggle);

        zoomOutButton = UiButton.secondary(0, 0, 16, 16, "−", b -> zoomBy(-2));
        zoomLabelButton = UiButton.secondary(0, 0, 44, 16, "", b -> zoomTo(1));
        zoomLabelButton.setTooltip(Tooltip.create(Component.literal("Volver a 1×")));
        zoomInButton = UiButton.secondary(0, 0, 16, 16, "+", b -> zoomBy(2));
        meButton = UiButton.secondary(0, 0, 42, 16, "⌖ Yo", b -> centerOnPlayer());
        meButton.setTooltip(Tooltip.create(Component.literal("Centrar en tu posición (Espacio)")));
        settingsButton = UiButton.secondary(0, 0, 18, 16, "⚙", b -> {
            settingsOpen = !settingsOpen;
            clearArmed = false;
        });
        settingsButton.setTooltip(Tooltip.create(Component.literal("Ajustes avanzados")));
        addRenderableWidget(zoomOutButton);
        addRenderableWidget(zoomLabelButton);
        addRenderableWidget(zoomInButton);
        addRenderableWidget(meButton);
        addRenderableWidget(settingsButton);

        maxReqButton = UiButton.secondary(0, 0, POP_W - 16, 18, "Peticiones: " + maxRequests, b -> {
            int[] vals = {4, 8, 16, 32, 48, 64};
            int next = 4;
            for (int v : vals) {
                if (v > maxRequests) {
                    next = v;
                    break;
                }
            }
            maxRequests = next;
            b.setLabel("Peticiones: " + maxRequests);
            ClientPlayNetworking.send(new ExplorationMapMaxRequestsPayload(maxRequests));
        });
        maxReqButton.setTooltip(Tooltip.create(Component.literal("Trozos del mapa que se piden a la vez al servidor. Más es más rápido pero carga más el servidor")));
        reloadButton = UiButton.secondary(0, 0, POP_W - 16, 18, "Recargar lo cargado", b -> reloadLoaded());
        reloadButton.setTooltip(Tooltip.create(Component.literal("Vuelve a pedir al servidor los trozos ya cargados")));
        clearAllButton = UiButton.danger(0, 0, POP_W - 16, 18, "Vaciar caché del mapa", b -> {
            if (!clearArmed) {
                clearArmed = true;
                return;
            }
            clearArmed = false;
            settingsOpen = false;
            clearCache();
        });
        clearAllButton.setTooltip(Tooltip.create(Component.literal("Borra toda la caché del mapa de esta dimensión en el servidor; se regenerará al verla")));
        addRenderableWidget(maxReqButton);
        addRenderableWidget(reloadButton);
        addRenderableWidget(clearAllButton);

        searchField = new UiTextField(font, sideX + 6, sideY + 6, SIDE_W - 12, 18, "Buscar zona…");
        searchField.setMaxLength(64);
        searchField.setValue(oldSearch);
        searchField.setResponder(s -> listScroll = 0);
        addWidget(searchField);

        goButton = UiButton.secondary(0, 0, 40, 18, "Ir", b -> {
            var a = selected();
            if (a != null) focusArea(a, true);
        });
        goButton.setTooltip(Tooltip.create(Component.literal("Centrar y ajustar el zoom a la zona")));
        editButton = UiButton.secondary(0, 0, 40, 18, "Editar", b -> {
            var a = selected();
            if (a != null) openEdit(a);
        });
        deleteButton = UiButton.danger(0, 0, 40, 18, "Borrar", b -> {
            if (!deleteArmed) {
                deleteArmed = true;
                return;
            }
            deleteSelected();
        });
        addRenderableWidget(goButton);
        addRenderableWidget(editButton);
        addRenderableWidget(deleteButton);

        nameField = new UiTextField(font, formX + 12, formY + 40, formW - 24, 19, "Nombre de la zona");
        nameField.setMaxLength(64);
        nameField.setValue(oldName);
        submitButton = UiButton.primary(formX + formW - 116, formY + formH - 28, 104, 19, editingArea == null ? "Crear zona" : "Guardar", b -> submit());
        cancelButton = UiButton.ghost(formX + formW - 28, formY + 6, 20, 18, "×", b -> closeForm());
        addWidget(nameField);
        String oldYMin = yMinField != null ? yMinField.getValue() : "";
        String oldYMax = yMaxField != null ? yMaxField.getValue() : "";
        yMinField = new UiTextField(font, 0, 0, 50, 19, "Y mín");
        yMaxField = new UiTextField(font, 0, 0, 50, 19, "Y máx");
        for (UiTextField f : new UiTextField[]{yMinField, yMaxField}) {
            f.setMaxLength(5);
            f.setFilter(v -> v.matches("-?\\d{0,4}"));
            addWidget(f);
        }
        yMinField.setValue(oldYMin);
        yMaxField.setValue(oldYMax);
        String oldWpY = wpYField != null ? wpYField.getValue() : "";
        wpYField = new UiTextField(font, 0, 0, 50, 19, "auto");
        wpYField.setMaxLength(5);
        wpYField.setFilter(v -> v.matches("-?\\d{0,4}"));
        wpYField.setValue(oldWpY);
        addWidget(wpYField);
        waypointChoice = UiButton.secondary(0, 0, 100, 20, "Waypoint", b -> openKind(Kind.WAYPOINT));
        waypointChoice.setTooltip(Tooltip.create(Component.literal("Punto con nombre que ven todos, en el sitio del clic")));
        addRenderableWidget(waypointChoice);
        zoneChoice = UiButton.secondary(0, 0, 100, 20, "Zona de exploración", b -> {
            var area = clickedArea;
            if (area == null) openKind(Kind.ZONE);
            else editClickedArea(area);
        });
        zoneChoice.setTooltip(Tooltip.create(Component.literal("Zona donde se puede generar terreno nuevo (se ajusta a chunks)")));
        perimeterChoice = UiButton.secondary(0, 0, 100, 20, "Perímetro", b -> openKind(Kind.PERIMETER));
        perimeterChoice.setTooltip(Tooltip.create(Component.literal("Área para contar y buscar bloques, con precisión de bloque")));
        storageChoice = UiButton.secondary(0, 0, 100, 20, "Almacén de proyecto", b -> openKind(Kind.STORAGE));
        storageChoice.setTooltip(Tooltip.create(Component.literal("Cofres de donde un proyecto cuenta los materiales que ya tiene")));
        addRenderableWidget(zoneChoice);
        addRenderableWidget(perimeterChoice);
        addRenderableWidget(storageChoice);
        addRenderableWidget(submitButton);
        addRenderableWidget(cancelButton);

        layoutWidgets();
    }

    /** Coloca y muestra/oculta cada control según el estado. Nada se queda gris: lo que no aplica se oculta. */
    private void layoutWidgets() {
        boolean bar = !formOpen;
        boolean op = isOp();

        int tabW = 64;
        int tx = panelX + panelW - 34 - 3 * tabW - 2 * 4;
        for (int i = 0; i < 3; i++) {
            UiButton tab = dimTabs[i];
            tab.setX(tx + i * (tabW + 4));
            tab.setY(panelY + 12);
            tab.setVisible(bar);
            tab.setVariant(DIMS[i].equals(dimension) ? UiButton.Variant.PRIMARY : UiButton.Variant.SECONDARY);
        }

        int x = mapL + 6;
        int y = mapT + 6;
        chunkGridButton.setVisible(bar);
        regionGridButton.setVisible(bar);
        labelsButton.setVisible(bar);
        waypointsButton.setVisible(bar && !mapWaypoints().isEmpty());
        roofButton.setVisible(bar && "minecraft:the_nether".equals(dimension) && DockOverlay428.state().mapFromServer());
        perimetersButton.setVisible(bar && hasOverlays(MapOverlaysPayload.PERIMETER));
        storagesButton.setVisible(bar && hasOverlays(MapOverlaysPayload.STORAGE));
        perimetersButton.setVariant(showPerimeters ? UiButton.Variant.PRIMARY : UiButton.Variant.SECONDARY);
        storagesButton.setVariant(showStorages ? UiButton.Variant.PRIMARY : UiButton.Variant.SECONDARY);
        // Si no caben en una fila (mapa estrecho o panel de zonas abierto), siguen en la de debajo.
        int rowLimit = mapR - 6 - sideToggle.getWidth() - 6;
        int rowY = y;
        for (UiButton b : new UiButton[]{chunkGridButton, regionGridButton, labelsButton, waypointsButton, perimetersButton, storagesButton, roofButton}) {
            if (!b.isVisible()) continue;
            if (x > mapL + 6 && x + b.getWidth() > rowLimit) {
                x = mapL + 6;
                rowY += 19;
            }
            b.setX(x);
            b.setY(rowY);
            x += b.getWidth() + 3;
        }
        toolbarBottom = rowY + 16;
        layoutSnapButtons(bar);
        chunkGridButton.setVariant(showChunkGrid ? UiButton.Variant.PRIMARY : UiButton.Variant.SECONDARY);
        regionGridButton.setVariant(showRegionGrid ? UiButton.Variant.PRIMARY : UiButton.Variant.SECONDARY);
        labelsButton.setVariant(showLabels ? UiButton.Variant.PRIMARY : UiButton.Variant.SECONDARY);
        waypointsButton.setVariant(showWaypoints ? UiButton.Variant.PRIMARY : UiButton.Variant.SECONDARY);
        roofButton.setVariant(netherRoof ? UiButton.Variant.PRIMARY : UiButton.Variant.SECONDARY);

        sideToggle.setLabel(sideOpen ? "Zonas ▸" : "◂ Zonas");
        sideToggle.setX(mapR - 6 - sideToggle.getWidth());
        sideToggle.setY(y);
        sideToggle.setVisible(bar);

        zoomLabelButton.setLabel(String.format(Locale.ROOT, zoom < 1 ? "%.2f×" : "%.1f×", zoom));
        boolean playerHere = playerInDimension();
        // Los ajustes avanzados son todos del servidor: con el mapa solo de cliente no aplican.
        boolean fromServer = DockOverlay428.state().mapFromServer();
        if (!fromServer) settingsOpen = false;
        int bx = mapR - 6;
        int by = mapB - 6 - 16;
        for (UiButton b : new UiButton[]{settingsButton, meButton, zoomInButton, zoomLabelButton, zoomOutButton}) {
            boolean show = bar && (b != meButton || playerHere) && (b != settingsButton || fromServer);
            b.setVisible(show);
            if (!show) continue;
            bx -= b.getWidth();
            b.setX(bx);
            b.setY(by);
            bx -= 3;
        }
        settingsButton.setVariant(settingsOpen ? UiButton.Variant.PRIMARY : UiButton.Variant.SECONDARY);

        boolean pop = bar && settingsOpen;
        int py = popY + 20;
        for (UiButton b : new UiButton[]{maxReqButton, reloadButton, clearAllButton}) {
            b.setX(popX + 8);
            b.setY(py);
            b.setVisible(pop);
            py += 22;
        }
        clearAllButton.setLabel(clearArmed ? "Pulsa otra vez para vaciar" : "Vaciar caché del mapa");

        boolean side = bar && sideOpen;
        searchField.setBoxBounds(sideX + 6, sideY + 6, SIDE_W - 12, 18);
        searchField.setVisible(side);
        var sel = selected();
        boolean showSel = side && sel != null;
        int selY = sideB - SEL_H;
        int inner = SIDE_W - 12;
        int btnY = selY + 42;
        if (op) {
            int w = (inner - 6) / 3;
            goButton.setWidth(w);
            editButton.setWidth(w);
            deleteButton.setWidth(inner - 2 * w - 6);
            goButton.setX(sideX + 6);
            editButton.setX(sideX + 6 + w + 3);
            deleteButton.setX(sideX + 6 + 2 * (w + 3));
        } else {
            goButton.setWidth(inner);
            goButton.setX(sideX + 6);
        }
        goButton.setY(btnY);
        editButton.setY(btnY);
        deleteButton.setY(btnY);
        goButton.setVisible(showSel);
        editButton.setVisible(showSel && op);
        deleteButton.setVisible(showSel && op);
        deleteButton.setLabel(deleteArmed ? "¿Seguro?" : "Borrar");
        deleteButton.setTooltip(Tooltip.create(Component.literal(deleteArmed ? "Pulsa otra vez para borrar la zona" : "Borrar la zona")));

        nameField.setBoxBounds(formX + 12, formY + 40 + snapRowH(), formW - 24, 19);
        nameField.setVisible(formOpen && formKind != null && formKind != Kind.STORAGE);
        wpYField.setBoxBounds(formX + 62, formY + 66, 52, 19);
        wpYField.setVisible(formOpen && formKind == Kind.WAYPOINT);
        zoneChoice.setLabel(clickedArea == null ? "Zona de exploración" : Theme428.ellipsize(font, "Editar la zona " + clickedArea.name(), formW - 36));
        boolean yRow = formOpen && (formKind == Kind.PERIMETER || formKind == Kind.STORAGE);
        int yRowY = yRowY();
        yMinField.setBoxBounds(formX + 62, yRowY, 52, 19);
        yMaxField.setBoxBounds(formX + 136, yRowY, 52, 19);
        yMinField.setVisible(yRow);
        yMaxField.setVisible(yRow);
        boolean chooser = formOpen && formKind == null;
        int oy = formY + 40 + snapRowH();
        for (Kind k : Kind.values()) {
            UiButton choice = choiceButton(k);
            boolean show = chooser && allowedKinds().contains(k);
            choice.setVisible(show);
            if (!show) continue;
            choice.setX(formX + 12);
            choice.setY(oy);
            choice.setWidth(formW - 24);
            oy += 24;
        }
        submitButton.setX(formX + formW - 116);
        submitButton.setY(formY + formH - 28);
        submitButton.setVisible(formOpen && formKind != null);
        submitButton.setLabel(submitLabel());
        cancelButton.setX(formX + formW - 28);
        cancelButton.setY(formY + 6);
        cancelButton.setVisible(formOpen);
    }

    // ---------------------------------------------------------------- state helpers

    private boolean isOp() {
        return minecraft != null && minecraft.player != null && minecraft.player.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER);
    }

    private boolean playerInDimension() {
        return minecraft != null && minecraft.player != null
            && minecraft.player.level().dimension().identifier().toString().equals(dimension);
    }

    private ExplorationMapOpenPayload.Area selected() {
        if (selectedName == null) return null;
        for (var a : areas) {
            if (a.dimension().equals(dimension) && a.name().equals(selectedName)) return a;
        }
        return null;
    }

    private void select(ExplorationMapOpenPayload.Area area) {
        String name = area == null ? null : area.name();
        if (!Objects.equals(name, selectedName)) deleteArmed = false;
        selectedName = name;
    }

    private List<ExplorationMapOpenPayload.Area> zoneList() {
        String q = searchField == null ? "" : searchField.getValue().trim().toLowerCase(Locale.ROOT);
        List<ExplorationMapOpenPayload.Area> out = new ArrayList<>();
        for (var a : areas) {
            if (!a.dimension().equals(dimension)) continue;
            if (!q.isEmpty() && !a.name().toLowerCase(Locale.ROOT).contains(q)) continue;
            out.add(a);
        }
        out.sort(Comparator.comparing(a -> a.name().toLowerCase(Locale.ROOT)));
        return out;
    }

    private int zoneCount() {
        int n = 0;
        for (var a : areas) if (a.dimension().equals(dimension)) n++;
        return n;
    }

    private static String size(ExplorationMapOpenPayload.Area a) {
        return (a.maxChunkX() - a.minChunkX() + 1) + "×" + (a.maxChunkZ() - a.minChunkZ() + 1) + "c";
    }

    private static long areaSize(ExplorationMapOpenPayload.Area a) {
        return (long) (a.maxChunkX() - a.minChunkX() + 1) * (a.maxChunkZ() - a.minChunkZ() + 1);
    }

    private void focusArea(ExplorationMapOpenPayload.Area a, boolean fit) {
        centerX = (a.minChunkX() * 16 + (a.maxChunkX() + 1) * 16) / 2.0;
        centerZ = (a.minChunkZ() * 16 + (a.maxChunkZ() + 1) * 16) / 2.0;
        if (fit) {
            double wBlocks = (a.maxChunkX() - a.minChunkX() + 1) * 16.0;
            double hBlocks = (a.maxChunkZ() - a.minChunkZ() + 1) * 16.0;
            double z = Math.min((mapR - mapL) * 0.7 / wBlocks, (mapB - mapT) * 0.7 / hBlocks);
            zoom = Math.max(MIN_ZOOM, Math.min(16, z));
        }
    }

    private void centerOnPlayer() {
        if (minecraft == null || minecraft.player == null || !playerInDimension()) return;
        centerX = minecraft.player.getX();
        centerZ = minecraft.player.getZ();
    }

    private void zoomBy(double steps) {
        zoom = Math.max(MIN_ZOOM, Math.min(16, zoom * Math.pow(1.18, steps)));
    }

    private void zoomTo(double z) {
        zoom = z;
    }

    /** Vuelve a leer en el servidor las regiones que se ven y olvida lo que el cliente tenía guardado de esta dimensión. */
    private void reloadLoaded() {
        List<ExplorationMapClearCachePayload.TileCoord> coords = new ArrayList<>();
        for (long r : layer.visibleRegions()) coords.add(new ExplorationMapClearCachePayload.TileCoord(smp.carpet428.exploration.MapTiles.unpackX(r), smp.carpet428.exploration.MapTiles.unpackZ(r)));
        layer.forgetDimension();
        ClientPlayNetworking.send(new ExplorationMapClearCachePayload(dimension, true, coords));
    }

    private void clearCache() {
        layer.forgetDimension();
        ClientPlayNetworking.send(new ExplorationMapClearCachePayload(dimension, false, List.of()));
    }

    private void setSnap(Snap mode) {
        snapMode = mode;
        // Con una selección en curso (o recién marcada y sin ser una zona ya existente) se reajusta al momento.
        if (selecting || (formOpen && editingArea == null)) syncChunks();
    }

    /** El selector de precisión va dentro del formulario si hay una selección nueva; si no, abajo a la izquierda del mapa. */
    private boolean snapInForm() {
        return formOpen && formKind != null && formKind != Kind.WAYPOINT && editingArea == null;
    }

    private void layoutSnapButtons(boolean bar) {
        boolean inForm = snapInForm();
        boolean show = inForm || (bar && (pickKind != null || marksAreas()));
        int x = inForm ? formX + 12 + font.width("Precisión") + 8 : mapL + 6;
        int y = inForm ? formY + 38 : mapB - 6 - 16;
        for (Snap mode : Snap.values()) {
            UiButton b = snapButtons[mode.ordinal()];
            b.setVisible(show);
            b.setX(x);
            b.setY(y);
            b.setVariant(mode == snapMode ? UiButton.Variant.PRIMARY : UiButton.Variant.SECONDARY);
            x += b.getWidth() + 2;
        }
    }

    /** Espacio que ocupa la fila de precisión en el formulario. */
    private int snapRowH() {
        return snapInForm() ? 22 : 0;
    }

    private UiButton choiceButton(Kind k) {
        return switch (k) {
            case WAYPOINT -> waypointChoice;
            case ZONE -> zoneChoice;
            case PERIMETER -> perimeterChoice;
            case STORAGE -> storageChoice;
        };
    }

    /** Lo que este jugador puede crear con una selección, según sus permisos y las reglas del servidor. */
    private List<Kind> allowedKinds() {
        List<Kind> out = new ArrayList<>(4);
        var state = DockOverlay428.state();
        boolean canSelection = ClientPlayNetworking.canSend(MapSelectionPayload.ID);
        if (state.waypoints && state.waypointsFromMap && canSelection) out.add(Kind.WAYPOINT);
        if (isOp()) out.add(Kind.ZONE);
        if (state.perimeters && canSelection) out.add(Kind.PERIMETER);
        if (state.projects && canSelection && (isOp() || !projectNames().isEmpty())) out.add(Kind.STORAGE);
        return out;
    }

    /** Si puede crear algo que ocupe un área; un waypoint es solo un punto. */
    private boolean marksAreas() {
        for (Kind k : allowedKinds()) if (k != Kind.WAYPOINT) return true;
        return false;
    }

    private int formHeight() {
        if (!formOpen || formKind == null) return 44 + 24 * Math.max(1, allowedKinds().size()) + 6;
        return snapRowH() + switch (formKind) {
            case WAYPOINT -> 130;
            case ZONE -> 96;
            case PERIMETER -> 124;
            case STORAGE -> 38 + PROJECT_ROWS * PROJECT_ROW_H + 6 + 19 + 8 + 36;
        };
    }

    private int yRowY() {
        return formKind == Kind.STORAGE ? projectListTop() + PROJECT_ROWS * PROJECT_ROW_H + 6 : formY + 66 + snapRowH();
    }

    private int projectListTop() { return formY + 38 + snapRowH(); }

    /** Proyectos a los que este jugador puede poner almacén: sin ser OP, solo los que aún no tienen. */
    private List<String> projectNames() {
        List<String> names = DockOverlay428.state().projectNames;
        if (names == null) return List.of();
        return isOp() ? names : names.stream().filter(n -> !projectHasStorage(n)).toList();
    }

    private boolean projectHasStorage(String name) {
        List<String> with = DockOverlay428.state().projectsWithStorage;
        return name != null && with != null && with.contains(name);
    }

    private String submitLabel() {
        if (awaitingSince != 0) return "Enviando…";
        if (formKind == null) return "";
        return switch (formKind) {
            case WAYPOINT -> moveArmed != null && moveArmed.equalsIgnoreCase(nameField.getValue().trim()) ? "Moverlo aquí" : "Crear waypoint";
            case ZONE -> editingArea == null ? "Crear zona" : "Guardar";
            case PERIMETER -> "Crear perímetro";
            case STORAGE -> projectHasStorage(storageProject) ? "Reemplazar" : "Asignar almacén";
        };
    }

    /** Selección en bloques, ordenada: {minX, minZ, maxX, maxZ}. */
    /** Lado de la unidad a la que se ajusta la selección: las zonas de exploración van como poco por chunks. */
    private int snapSize() {
        return chunkSnap() ? Math.max(16, snapMode.size) : snapMode.size;
    }

    /** Selección en bloques ajustada a la precisión elegida, ordenada: {minX, minZ, maxX, maxZ}. */
    private int[] blockBounds() {
        if (formOpen && formKind == Kind.WAYPOINT) {
            int px = waypointX(), pz = waypointZ();
            return new int[]{px, pz, px, pz};
        }
        int u = snapSize();
        int minX = Math.min(selStartX, selEndX), minZ = Math.min(selStartZ, selEndZ);
        int maxX = Math.max(selStartX, selEndX), maxZ = Math.max(selStartZ, selEndZ);
        if (u == 1) return new int[]{minX, minZ, maxX, maxZ};
        return new int[]{Math.floorDiv(minX, u) * u, Math.floorDiv(minZ, u) * u, Math.floorDiv(maxX, u) * u + u - 1, Math.floorDiv(maxZ, u) * u + u - 1};
    }

    /** El bloque del waypoint: el del clic o, si se ha arrastrado, el centro de lo marcado. */
    private int waypointX() { return Math.floorDiv(selStartX + selEndX, 2); }
    private int waypointZ() { return Math.floorDiv(selStartZ + selEndZ, 2); }

    /** Las coordenadas de chunk (las que usan las zonas) salen de la selección ya ajustada. */
    private void syncChunks() {
        int[] bb = blockBounds();
        selStartChunkX = Math.floorDiv(bb[0], 16);
        selStartChunkZ = Math.floorDiv(bb[1], 16);
        selEndChunkX = Math.floorDiv(bb[2], 16);
        selEndChunkZ = Math.floorDiv(bb[3], 16);
    }

    /** Tamaño de la selección en la unidad elegida, para la etiqueta junto al cursor. */
    private String selectionSize() {
        int[] bb = blockBounds();
        int w = bb[2] - bb[0] + 1, h = bb[3] - bb[1] + 1;
        int u = snapSize();
        if (u == 1) return w + " × " + h + " bloques";
        String units = (w / u) + " × " + (h / u) + (u == 16 ? " chunks" : " regiones");
        return units + " · " + w + " × " + h + " bloques";
    }

    private void setSelStart(int bx, int bz) {
        selStartX = selEndX = bx;
        selStartZ = selEndZ = bz;
        syncChunks();
    }

    private void setSelEnd(int bx, int bz) {
        selEndX = bx;
        selEndZ = bz;
        syncChunks();
    }

    /** La selección se ve ajustada a chunks solo cuando va a ser una zona de exploración. */
    private boolean chunkSnap() {
        if (formOpen) return formKind == Kind.ZONE;
        if (pickKind != null) return pickKind == Kind.ZONE;
        List<Kind> kinds = allowedKinds();
        return kinds.size() == 1 && kinds.get(0) == Kind.ZONE;
    }

    /** Altura por defecto: todo el mundo de esa dimensión (el servidor la recorta igualmente). */
    private void prefillY() {
        boolean overworld = "minecraft:overworld".equals(dimension);
        yMinField.setValue(overworld ? "-64" : "0");
        yMaxField.setValue(overworld ? "319" : "255");
    }

    /** Tras soltar el clic derecho: el menú de opciones, o directamente el formulario si solo hay una. */
    private void afterSelection() {
        if (pickKind != null) {
            openKind(pickKind);
            return;
        }
        List<Kind> kinds = allowedKinds();
        if (kinds.isEmpty()) return;
        if (kinds.size() == 1) {
            openKind(kinds.get(0));
            return;
        }
        formKind = null;
        formError = "";
        formOpen = true;
        settingsOpen = false;
        searchField.setFocused(false);
        setFocused(null);
    }

    private void editClickedArea(ExplorationMapOpenPayload.Area area) {
        clickedArea = null;
        selectedName = area.name();
        deleteArmed = false;
        openEdit(area);
    }

    private void openKind(Kind kind) {
        formError = "";
        awaitingSince = 0;
        if (kind == Kind.WAYPOINT) {
            formKind = kind;
            editingArea = null;
            moveArmed = null;
            nameField.setValue("");
            wpYField.setValue("");
            openForm();
            return;
        }
        if (kind == Kind.ZONE) {
            formKind = Kind.ZONE;
            int minCX = Math.min(selStartChunkX, selEndChunkX), maxCX = Math.max(selStartChunkX, selEndChunkX);
            int minCZ = Math.min(selStartChunkZ, selEndChunkZ), maxCZ = Math.max(selStartChunkZ, selEndChunkZ);
            for (var area : areas) {
                if (area.dimension().equals(dimension) && area.minChunkX() == minCX && area.minChunkZ() == minCZ
                    && area.maxChunkX() == maxCX && area.maxChunkZ() == maxCZ) {
                    select(area);
                    openEdit(area);
                    return;
                }
            }
            openCreate();
            return;
        }
        formKind = kind;
        editingArea = null;
        prefillY();
        if (kind == Kind.PERIMETER) {
            nameField.setValue(pickTarget != null && pickKind == Kind.PERIMETER ? pickTarget : "");
            openForm();
        } else {
            List<String> names = projectNames();
            if (pickKind == Kind.STORAGE && pickTarget != null) storageProject = pickTarget;
            else if (storageProject == null || !names.contains(storageProject)) storageProject = names.size() == 1 ? names.get(0) : null;
            int idx = storageProject == null ? -1 : names.indexOf(storageProject);
            projectScroll = idx < PROJECT_ROWS ? 0 : (idx - PROJECT_ROWS + 1) * PROJECT_ROW_H;
            formOpen = true;
            settingsOpen = false;
            searchField.setFocused(false);
            setFocused(null);
        }
    }

    private void closeForm() {
        formOpen = false;
        clickedArea = null;
        moveArmed = null;
        awaitingSince = 0;
        formError = "";
    }

    /** Respuesta del servidor a un perímetro o almacén enviado desde el formulario. */
    void acceptSelectionResult(MapSelectionResultPayload p) {
        awaitingSince = 0;
        if (!p.ok()) {
            formError = p.message();
            return;
        }
        if (p.action().startsWith("waypoint")) showWaypoints = true;
        closeForm();
        toast = p.message();
        toastUntil = System.currentTimeMillis() + 5000;
        if (returnScreen != null) goBack();
    }

    /** En modo selector, vuelve a la pantalla de origen y le pide los datos al día. */
    private void goBack() {
        var back = returnScreen;
        String refresh = returnRefresh;
        returnScreen = null;
        returnRefresh = null;
        clear();
        minecraft.gui.setScreen(back);
        if (refresh != null) ClientPlayNetworking.send(new ScreenOpenRequestPayload(refresh));
    }

    private void submitWaypoint() {
        String name = nameField.getValue().trim();
        if (!smp.carpet428.waypoint.WaypointStore.isValidName(name)) {
            formError = name.isEmpty() ? "Ponle un nombre al waypoint." : "Nombre: letras, números, _ o - (máx. 32, sin espacios).";
            return;
        }
        int y = MapSelectionPayload.SURFACE;
        String yText = wpYField.getValue().trim();
        if (!yText.isEmpty()) {
            try {
                y = Integer.parseInt(yText);
            } catch (NumberFormatException e) {
                formError = "Pon la altura con números o déjala vacía.";
                return;
            }
        }
        boolean move = name.equalsIgnoreCase(moveArmed);
        if (!move) {
            for (var wp : DockOverlay428.state().waypointList) {
                if (!wp.name.equalsIgnoreCase(name)) continue;
                moveArmed = name;
                formError = "Ya existe " + wp.name + ": pulsa otra vez para moverlo aquí.";
                return;
            }
        }
        boolean roof = "minecraft:the_nether".equals(dimension) && netherRoof && DockOverlay428.state().mapFromServer();
        int x = waypointX(), z = waypointZ();
        formError = "";
        awaitingSince = System.currentTimeMillis();
        ClientPlayNetworking.send(new MapSelectionPayload(move ? "waypoint_move" : "waypoint", name, dimension, x, y, z, x, roof ? 1 : 0, z));
    }

    private void submitSelection() {
        int y1, y2;
        try {
            y1 = Integer.parseInt(yMinField.getValue().trim());
            y2 = Integer.parseInt(yMaxField.getValue().trim());
        } catch (NumberFormatException e) {
            formError = "Pon la altura con números (por ejemplo -64 y 319).";
            return;
        }
        String target;
        if (formKind == Kind.PERIMETER) {
            target = nameField.getValue().trim();
            if (target.isEmpty()) {
                formError = "Ponle un nombre al perímetro.";
                return;
            }
            if (!target.toLowerCase(Locale.ROOT).matches("[a-z0-9_-]{1,48}")) {
                formError = "Nombre: minúsculas, números, _ o - (sin espacios).";
                return;
            }
        } else {
            target = storageProject;
            if (target == null) {
                formError = "Elige el proyecto.";
                return;
            }
        }
        int[] bb = blockBounds();
        formError = "";
        awaitingSince = System.currentTimeMillis();
        ClientPlayNetworking.send(new MapSelectionPayload(formKind == Kind.PERIMETER ? "perimeter" : "storage", target, dimension, bb[0], y1, bb[1], bb[2], y2, bb[3]));
    }

    private void openCreate() {
        formKind = Kind.ZONE;
        editingArea = null;
        nameField.setValue("");
        submitButton.setLabel("Crear zona");
        openForm();
    }

    private void openEdit(ExplorationMapOpenPayload.Area area) {
        formKind = Kind.ZONE;
        formError = "";
        editingArea = area;
        nameField.setValue(area.name());
        selStartChunkX = area.minChunkX();
        selStartChunkZ = area.minChunkZ();
        selEndChunkX = area.maxChunkX();
        selEndChunkZ = area.maxChunkZ();
        selStartX = area.minChunkX() * 16;
        selStartZ = area.minChunkZ() * 16;
        selEndX = area.maxChunkX() * 16 + 15;
        selEndZ = area.maxChunkZ() * 16 + 15;
        submitButton.setLabel("Guardar");
        openForm();
    }

    private void openForm() {
        formOpen = true;
        settingsOpen = false;
        searchField.setFocused(false);
        setFocused(nameField);
        nameField.setFocused(true);
    }

    private void submit() {
        if (!formOpen || formKind == null || awaitingSince != 0) return;
        if (formKind == Kind.WAYPOINT) {
            submitWaypoint();
            return;
        }
        if (formKind != Kind.ZONE) {
            submitSelection();
            return;
        }
        String name = nameField.getValue().trim();
        if (name.isBlank()) return;
        int minCX = Math.min(selStartChunkX, selEndChunkX);
        int maxCX = Math.max(selStartChunkX, selEndChunkX);
        int minCZ = Math.min(selStartChunkZ, selEndChunkZ);
        int maxCZ = Math.max(selStartChunkZ, selEndChunkZ);
        if (editingArea == null) {
            ClientPlayNetworking.send(new ExplorationMapCreateRegionPayload(name, dimension, minCX, minCZ, maxCX, maxCZ));
        } else {
            ClientPlayNetworking.send(new ExplorationMapUpdateRegionPayload(editingArea.name(), name, editingArea.dimension(), minCX, minCZ, maxCX, maxCZ, false));
        }
        selectedName = name;
        closeForm();
    }

    private void deleteSelected() {
        var a = selected();
        deleteArmed = false;
        if (a == null) return;
        ClientPlayNetworking.send(new ExplorationMapUpdateRegionPayload(a.name(), "", a.dimension(), 0, 0, 0, 0, true));
        selectedName = null;
    }

    private void dimension(String next) {
        if (dimension.equals(next)) return;
        clear();
        dimension = next;
        serverPlayers = List.of();
        centerX = centerZ = 0;
        zoom = 1;
        selecting = false;
        selectedName = null;
        deleteArmed = false;
        clearArmed = false;
        listScroll = 0;
    }

    private String shortDim() {
        for (int i = 0; i < DIMS.length; i++) if (DIMS[i].equals(dimension)) return DIM_NAMES[i];
        return dimension;
    }

    void accept(ExplorationMapTilePayload p) { layer.accept(p); }

    /** El servidor confirma que la tesela que ya teníamos sigue igual. */
    void acceptUnchanged(ExplorationMapTileUnchangedPayload p) { layer.acceptUnchanged(p); }

    // ---------------------------------------------------------------- render

    @Override
    public void extractRenderState(GuiGraphicsExtractor c) {
        int mx = c.mouseX();
        int my = c.mouseY();
        float d = c.partialTicks();
        if (awaitingSince != 0 && System.currentTimeMillis() - awaitingSince > 6000) {
            awaitingSince = 0;
            formError = "El servidor no ha respondido. Prueba otra vez.";
        }
        computeLayout();
        layoutWidgets();
        int l = mapL, t = mapT, r = mapR, b = mapB;
        int cx = (l + r) / 2;
        int cy = (t + b) / 2;
        boolean inMap = !formOpen && mx >= l && mx < r && my >= t && my < b && !overWidget(mx, my) && !inPopover(mx, my);

        extractBackground(c);
        int px = inMap ? mx : cx;
        int pz = inMap ? my : cy;
        int wx = (int) Math.floor(centerX + (px - cx) / zoom);
        int wz = (int) Math.floor(centerZ + (pz - cy) / zoom);
        requestStatus(wx, wz);
        int chunkX = Math.floorDiv(wx, 16);
        int chunkZ = Math.floorDiv(wz, 16);
        String biome = biomeName(wx, wz);
        String subtitle = (biome.isEmpty() ? "" : biome + "  ·  ") + wx + ", " + wz + "  ·  chunk " + chunkX + ", " + chunkZ
            + "  ·  región " + Math.floorDiv(chunkX, 32) + ", " + Math.floorDiv(chunkZ, 32);
        int subMax = dimTabs[0].getX() - panelX - 30 - (Menu428Screen.isMenuChild(this) ? 70 : 0);
        drawWindowFrame(c, "Mapa · " + shortDim(), Theme428.ellipsize(font, subtitle, Math.max(40, subMax)));
        if (!formOpen) drawCloseButton(c, mx, my);

        // Mapa
        c.fill(l, t, r, b, 0xFF0E1015);
        c.enableScissor(l, t, r, b);
        layer.draw(c, "minecraft:the_nether".equals(dimension) && netherRoof && DockOverlay428.state().mapFromServer() ? dimension + smp.carpet428.exploration.MapPainter.ROOF : dimension, l, t, r, b, cx, cy, centerX, centerZ, zoom, maxRequests);
        grid(c, l, t, r, b, cx, cy);
        List<MapPlayer> players = mapPlayers();
        var hoveredPlayer = inMap && !dragging ? playerAt(players, mx, my, cx, cy) : null;
        var hoveredWp = inMap && !dragging && hoveredPlayer == null ? waypointAt(mx, my) : null;
        var hovered = inMap && !dragging && hoveredPlayer == null && hoveredWp == null ? areaAt(mx, my) : null;
        var hoveredOverlay = inMap && !dragging && !selecting && hoveredPlayer == null && hoveredWp == null && hovered == null ? overlayAt(mx, my) : null;
        drawOverlays(c, l, t, r, b, cx, cy, hoveredOverlay);
        drawAreas(c, l, t, r, b, cx, cy, hovered);
        drawWaypoints(c, l, t, r, b, cx, cy, hoveredWp);
        drawPlayers(c, players, l, t, r, b, cx, cy, hoveredPlayer);
        c.disableScissor();
        c.outline(l, t, r - l, b - t, Theme428.BORDER_SUBTLE);
        if (hoveredOverlay != null && !formOpen) drawOverlayTip(c, hoveredOverlay, mx, my, l, t, r, b);
        if (pickKind != null && !formOpen) {
            String what = switch (pickKind) {
                case WAYPOINT -> "el waypoint";
                case ZONE -> "la zona";
                case PERIMETER -> "el perímetro";
                case STORAGE -> "el almacén" + (pickTarget != null ? " de " + pickTarget : "");
            };
            String banner = "Clic derecho y arrastra para marcar " + what + " · Esc para volver";
            banner = Theme428.ellipsize(font, banner, r - l - 24);
            int bw = font.width(banner) + 16;
            int bx = (l + r - bw) / 2;
            int by = toolbarBottom + 4;
            c.fill(bx, by, bx + bw, by + 18, 0xE00E1015);
            c.outline(bx, by, bw, 18, Theme428.ACCENT_GOLD);
            c.text(font, banner, bx + 8, by + 5, Theme428.TEXT_PRIMARY, false);
        }
        if (selecting) {
            String dims = selectionSize();
            int dw = font.width(dims) + 8;
            int dx = Math.min(r - dw - 2, mx + 12);
            int dy = Math.min(b - 14, my + 12);
            c.fill(dx, dy, dx + dw, dy + 12, 0xE00E1015);
            c.text(font, dims, dx + 4, dy + 2, 0xFFFFFFFF, false);
        }

        if (sideOpen && !formOpen) drawSidePanel(c, mx, my, d);
        if (settingsOpen && !formOpen) drawPopover(c);

        // Pie: estado técnico a la izquierda, atajos a la derecha
        int fy = panelY + panelH - FOOTER_H + 1;
        int msptColor = mspt <= 35f ? Theme428.TEXT_SECONDARY : (mspt <= 48f ? 0xFFE0C060 : 0xFFE05A5A);
        String status = String.format(Locale.ROOT, "%.1f mspt", mspt);
        c.text(font, status, panelX + 12, fy + 4, msptColor, false);
        int sx = panelX + 12 + font.width(status);
        if (layer.pending() > 0) {
            String loading = "  ·  cargando " + layer.pending();
            c.text(font, loading, sx, fy + 4, Theme428.TEXT_MUTED, false);
            sx += font.width(loading);
        }
        if (!toast.isEmpty() && System.currentTimeMillis() < toastUntil) {
            String done = "  ·  " + toast;
            c.text(font, done, sx, fy + 4, 0xFF7BD88F, false);
            sx += font.width(done);
        }
        String hint = "Arrastrar mueve · rueda zoom · clic selecciona" + (marksAreas() ? " · clic der. y arrastrar marca un área · G precisión" : allowedKinds().isEmpty() ? "" : " · clic der. pone un waypoint") + " · Espacio tu pos · F 0,0";
        hint = Theme428.ellipsize(font, hint, Math.max(0, panelX + panelW - 12 - sx - 16));
        c.text(font, hint, panelX + panelW - 12 - font.width(hint), fy + 4, Theme428.TEXT_MUTED, false);

        if (formOpen) {
            c.fill(0, 0, width, height, 0x80000000);
            drawFormPanel(c, mx, my, d);
        }

        super.extractRenderState(c);

        if (!formOpen && isCloseButtonHit(mx, my)) {
            c.setTooltipForNextFrame(font, Component.literal("Cerrar"), mx, my);
        } else if (hoveredPlayer != null) {
            List<Component> lines = new ArrayList<>();
            lines.add(Component.literal(hoveredPlayer.self ? hoveredPlayer.name + " §7(tú)" : hoveredPlayer.name));
            lines.add(Component.literal("§7" + (int) Math.floor(hoveredPlayer.x) + ", " + (int) Math.floor(hoveredPlayer.z)));
            if (!hoveredPlayer.self && playerInDimension()) {
                double dx = hoveredPlayer.x - minecraft.player.getX();
                double dz = hoveredPlayer.z - minecraft.player.getZ();
                lines.add(Component.literal("§7a " + Math.round(Math.sqrt(dx * dx + dz * dz)) + " bloques"));
            }
            c.setComponentTooltipForNextFrame(font, lines, mx, my);
        } else if (hoveredWp != null) {
            List<Component> lines = new ArrayList<>();
            lines.add(Component.literal(hoveredWp.name));
            lines.add(Component.literal("§7" + hoveredWp.x + ", " + hoveredWp.y + ", " + hoveredWp.z));
            if (playerInDimension()) {
                double dx = hoveredWp.x + 0.5 - minecraft.player.getX();
                double dz = hoveredWp.z + 0.5 - minecraft.player.getZ();
                lines.add(Component.literal("§7a " + Math.round(Math.sqrt(dx * dx + dz * dz)) + " bloques"));
            }
            if (canTeleport()) lines.add(Component.literal("§bClic: ir"));
            c.setComponentTooltipForNextFrame(font, lines, mx, my);
        } else if (hovered != null) {
            c.setComponentTooltipForNextFrame(font, List.of(
                Component.literal(hovered.name()),
                Component.literal(size(hovered) + "  ·  chunks " + hovered.minChunkX() + "," + hovered.minChunkZ()
                    + " → " + hovered.maxChunkX() + "," + hovered.maxChunkZ())), mx, my);
        }
    }

    private boolean overWidget(double mx, double my) {
        for (GuiEventListener e : children()) {
            if (e instanceof AbstractWidget w && w.isVisible() && w.isMouseOver(mx, my)) return true;
        }
        return false;
    }

    private boolean inPopover(double mx, double my) {
        return settingsOpen && mx >= popX && mx < popX + POP_W && my >= popY && my < popY + POP_H;
    }

    private boolean inSide(double mx, double my) {
        return sideOpen && mx >= sideX && mx < sideX + SIDE_W && my >= sideY && my < sideB;
    }

    private void drawPopover(GuiGraphicsExtractor c) {
        Theme428.drawCard(c, popX, popY, POP_W, POP_H, Theme428.PANEL_BG, Theme428.BORDER_BRIGHT);
        c.text(font, "AJUSTES AVANZADOS", popX + 8, popY + 7, Theme428.TEXT_MUTED, false);
    }

    private int listTop() {
        return sideY + 42;
    }

    private int listBottom() {
        return selected() != null ? sideB - SEL_H - 4 : sideB - 4;
    }

    private void drawSidePanel(GuiGraphicsExtractor c, int mx, int my, float d) {
        Theme428.drawCard(c, sideX, sideY, SIDE_W, sideB - sideY, Theme428.SIDEBAR_BG, Theme428.BORDER_SUBTLE);
        searchField.renderBox(c, sideX + 6, sideY + 6, SIDE_W - 12, 18, mx, my, d);

        List<ExplorationMapOpenPayload.Area> list = zoneList();
        String q = searchField.getValue().trim();
        String label = q.isEmpty() ? "ZONAS · " + zoneCount() : "ZONAS · " + list.size() + " DE " + zoneCount();
        c.text(font, label, sideX + 7, sideY + 30, Theme428.TEXT_MUTED, false);

        int top = listTop();
        int bottom = listBottom();
        int maxScroll = Math.max(0, list.size() * ROW_H - (bottom - top));
        listScroll = Math.max(0, Math.min(listScroll, maxScroll));
        boolean scrolls = maxScroll > 0;
        int rowW = SIDE_W - 12 - (scrolls ? 6 : 0);
        var sel = selected();

        if (list.isEmpty()) {
            String empty = q.isEmpty() ? "Sin zonas en esta dimensión" : "Sin resultados";
            c.text(font, Theme428.ellipsize(font, empty, SIDE_W - 14), sideX + 7, top + 4, Theme428.TEXT_MUTED, false);
        }
        c.enableScissor(sideX + 1, top, sideX + SIDE_W - 1, bottom);
        for (int i = 0; i < list.size(); i++) {
            var a = list.get(i);
            int y = top + i * ROW_H - (int) listScroll;
            if (y + ROW_H <= top || y >= bottom) continue;
            boolean isSel = sel != null && a.name().equals(sel.name());
            boolean hover = mx >= sideX + 6 && mx < sideX + 6 + rowW && my >= Math.max(top, y) && my < Math.min(bottom, y + ROW_H - 2);
            int bg = isSel ? Theme428.CARD_SELECTED : (hover ? Theme428.CARD_HOVER : Theme428.CARD_BG);
            Theme428.drawCard(c, sideX + 6, y, rowW, ROW_H - 2, bg, isSel ? Theme428.BORDER_BRIGHT : Theme428.BORDER_SUBTLE);
            String sz = size(a);
            int szW = font.width(sz);
            c.text(font, sz, sideX + 6 + rowW - 5 - szW, y + 5, Theme428.TEXT_MUTED, false);
            String name = Theme428.ellipsize(font, a.name(), rowW - szW - 16);
            c.text(font, name, sideX + 11, y + 5, isSel ? Theme428.TEXT_PRIMARY : Theme428.TEXT_SECONDARY, false);
        }
        c.disableScissor();
        if (scrolls) {
            Theme428.drawScrollbar(c, sideX + SIDE_W - 9, top, bottom, list.size() * ROW_H, bottom - top, listScroll, false);
        }

        if (sel != null) {
            int y = sideB - SEL_H;
            c.fill(sideX + 1, y - 2, sideX + SIDE_W - 1, y - 1, Theme428.BORDER_SUBTLE);
            c.text(font, "SELECCIONADA", sideX + 7, y + 4, Theme428.TEXT_MUTED, false);
            c.text(font, Theme428.ellipsize(font, sel.name(), SIDE_W - 14), sideX + 7, y + 16, Theme428.TEXT_PRIMARY, false);
            String info = size(sel) + " · " + sel.minChunkX() + "," + sel.minChunkZ() + " → " + sel.maxChunkX() + "," + sel.maxChunkZ();
            c.text(font, Theme428.ellipsize(font, info, SIDE_W - 14), sideX + 7, y + 28, Theme428.TEXT_SECONDARY, false);
        }
    }

    private void drawFormPanel(GuiGraphicsExtractor c, int mx, int my, float d) {
        Theme428.drawPanel(c, formX, formY, formW, formH);
        Theme428.drawHeader(c, formX, formY, formW, 32);
        c.fill(formX + 1, formY + 1, formX + 4, formY + 31, Theme428.ACCENT_GOLD);
        String title;
        if (formKind == null) title = "¿Qué quieres marcar?";
        else title = switch (formKind) {
            case WAYPOINT -> "Nuevo waypoint";
            case ZONE -> editingArea == null ? "Nueva zona de exploración" : ("Editar · " + editingArea.name());
            case PERIMETER -> "Nuevo perímetro";
            case STORAGE -> pickKind == Kind.STORAGE && pickTarget != null ? "Almacén de " + pickTarget : "Almacén de proyecto";
        };
        c.text(font, Theme428.ellipsize(font, title, formW - 44), formX + 12, formY + 6, Theme428.TEXT_PRIMARY);
        String bounds;
        if (formKind == Kind.ZONE) {
            int minCX = Math.min(selStartChunkX, selEndChunkX);
            int maxCX = Math.max(selStartChunkX, selEndChunkX);
            int minCZ = Math.min(selStartChunkZ, selEndChunkZ);
            int maxCZ = Math.max(selStartChunkZ, selEndChunkZ);
            bounds = minCX + "," + minCZ + " → " + maxCX + "," + maxCZ + " (" + (maxCX - minCX + 1) + "×" + (maxCZ - minCZ + 1) + " chunks)";
        } else if (formKind == Kind.WAYPOINT) {
            bounds = "X " + waypointX() + " · Z " + waypointZ() + " · " + shortDim();
        } else {
            int[] bb = blockBounds();
            bounds = bb[0] + "," + bb[1] + " → " + bb[2] + "," + bb[3] + " (" + (bb[2] - bb[0] + 1) + "×" + (bb[3] - bb[1] + 1) + " bloques)";
        }
        c.text(font, Theme428.ellipsize(font, bounds, formW - 24), formX + 12, formY + 19, Theme428.TEXT_SECONDARY, false);
        if (formKind == null) return;
        if (snapInForm()) c.text(font, "Precisión", formX + 12, formY + 42, Theme428.TEXT_SECONDARY, false);
        if (formKind == Kind.WAYPOINT) {
            c.text(font, "Altura Y", formX + 12, formY + 72, Theme428.TEXT_SECONDARY, false);
            wpYField.renderBox(c, formX + 62, formY + 66, 52, 19, mx, my, d);
            c.text(font, Theme428.ellipsize(font, "vacía = sobre el suelo", formW - 134), formX + 122, formY + 72, Theme428.TEXT_MUTED, false);
        }
        if (formKind != Kind.STORAGE) nameField.renderBox(c, formX + 12, formY + 40 + snapRowH(), formW - 24, 19, mx, my, d);
        if (formKind == Kind.STORAGE) drawProjectList(c, mx, my);
        if (formKind == Kind.PERIMETER || formKind == Kind.STORAGE) {
            int yy = yRowY();
            c.text(font, "Altura Y", formX + 12, yy + 6, Theme428.TEXT_SECONDARY, false);
            yMinField.renderBox(c, formX + 62, yy, 52, 19, mx, my, d);
            c.text(font, "→", formX + 121, yy + 6, Theme428.TEXT_MUTED, false);
            yMaxField.renderBox(c, formX + 136, yy, 52, 19, mx, my, d);
            if (formW - 200 > 40) c.text(font, Theme428.ellipsize(font, "de abajo arriba", formW - 204), formX + 196, yy + 6, Theme428.TEXT_MUTED, false);
        }
        Theme428.drawFooter(c, formX, formY + formH - 36, formW, formY + formH);
        String note = !formError.isEmpty() ? formError
            : formKind == Kind.STORAGE && projectHasStorage(storageProject) ? "Sustituye el almacén que tiene ahora."
            : formKind == Kind.PERIMETER ? "Minúsculas, números, _ o -"
            : formKind == Kind.WAYPOINT ? "Letras, números, _ o -" : "";
        if (!note.isEmpty()) {
            int color = !formError.isEmpty() ? 0xFFE05A5A : Theme428.TEXT_MUTED;
            int noteW = formW - 24 - 112;
            List<net.minecraft.util.FormattedCharSequence> lines = font.split(Component.literal(note), noteW);
            int ly = formY + formH - 28 + (lines.size() > 1 ? -1 : 5);
            for (int i = 0; i < Math.min(2, lines.size()); i++) c.text(font, lines.get(i), formX + 12, ly + i * 10, color, false);
        }
    }

    private void drawProjectList(GuiGraphicsExtractor c, int mx, int my) {
        int top = projectListTop();
        int x = formX + 12;
        int w = formW - 24;
        int h = PROJECT_ROWS * PROJECT_ROW_H;
        c.fill(x, top, x + w, top + h, Theme428.INPUT_BG);
        c.outline(x, top, w, h, Theme428.INPUT_BORDER);
        List<String> names = projectNames();
        if (names.isEmpty()) {
            c.text(font, Theme428.ellipsize(font, "No hay proyectos. Créalos en Proyectos.", w - 12), x + 6, top + h / 2 - 4, Theme428.TEXT_MUTED, false);
            return;
        }
        projectScroll = Math.max(0, Math.min(projectScroll, Math.max(0, names.size() * PROJECT_ROW_H - h)));
        c.enableScissor(x + 1, top + 1, x + w - 1, top + h - 1);
        for (int i = 0; i < names.size(); i++) {
            int ry = top + i * PROJECT_ROW_H - (int) projectScroll;
            if (ry + PROJECT_ROW_H <= top || ry >= top + h) continue;
            String name = names.get(i);
            boolean sel = name.equals(storageProject);
            boolean hover = mx >= x && mx < x + w && my >= Math.max(top, ry) && my < Math.min(top + h, ry + PROJECT_ROW_H);
            if (sel) c.fill(x + 1, ry, x + w - 1, ry + PROJECT_ROW_H, Theme428.withAlpha(Theme428.BRAND, 0x60));
            else if (hover) c.fill(x + 1, ry, x + w - 1, ry + PROJECT_ROW_H, 0x20FFFFFF);
            String tag = projectHasStorage(name) ? "con almacén" : "";
            int tagW = tag.isEmpty() ? 0 : font.width(tag) + 8;
            c.text(font, Theme428.ellipsize(font, name, w - 12 - tagW), x + 6, ry + 3, sel ? 0xFFFFFFFF : Theme428.TEXT_PRIMARY, false);
            if (!tag.isEmpty()) c.text(font, tag, x + w - 6 - font.width(tag), ry + 3, Theme428.TEXT_MUTED, false);
        }
        c.disableScissor();
    }

    /** Proyecto de la lista bajo el ratón, o null. */
    private String projectAt(double mx, double my) {
        int top = projectListTop();
        int x = formX + 12;
        int w = formW - 24;
        if (mx < x || mx >= x + w || my < top || my >= top + PROJECT_ROWS * PROJECT_ROW_H) return null;
        int i = (int) ((my - top + projectScroll) / PROJECT_ROW_H);
        List<String> names = projectNames();
        return i >= 0 && i < names.size() ? names.get(i) : null;
    }

    /** Zona bajo el cursor; si hay varias, la más pequeña (la que está encima). */
    private ExplorationMapOpenPayload.Area areaAt(double x, double y) {
        int cx = (mapL + mapR) / 2;
        int cy = (mapT + mapB) / 2;
        int chX = Math.floorDiv((int) Math.floor(centerX + (x - cx) / zoom), 16);
        int chZ = Math.floorDiv((int) Math.floor(centerZ + (y - cy) / zoom), 16);
        ExplorationMapOpenPayload.Area best = null;
        for (var a : areas) {
            if (!a.dimension().equals(dimension)) continue;
            if (chX < a.minChunkX() || chX > a.maxChunkX() || chZ < a.minChunkZ() || chZ > a.maxChunkZ()) continue;
            if (best == null || areaSize(a) < areaSize(best)) best = a;
        }
        return best;
    }

    static void setOverlays(List<MapOverlaysPayload.Overlay> list) {
        overlays = list != null ? List.copyOf(list) : List.of();
    }

    private static boolean hasOverlays(int kind) {
        for (var o : overlays) if (o.kind() == kind) return true;
        return false;
    }

    private static boolean overlayShown(MapOverlaysPayload.Overlay o) {
        return o.kind() == MapOverlaysPayload.PERIMETER ? showPerimeters : showStorages;
    }

    /** Rectángulo en pantalla (sin recortar) de un área en bloques: {x, y, x2, y2}. */
    private int[] overlayRect(MapOverlaysPayload.Overlay o, int cx, int cy) {
        int x = (int) Math.floor(cx + (o.minX() - centerX) * zoom);
        int y = (int) Math.floor(cy + (o.minZ() - centerZ) * zoom);
        int x2 = Math.max(x + 1, (int) Math.floor(cx + (o.maxX() + 1 - centerX) * zoom));
        int y2 = Math.max(y + 1, (int) Math.floor(cy + (o.maxZ() + 1 - centerZ) * zoom));
        return new int[]{x, y, x2, y2};
    }

    /** El perímetro o almacén más pequeño bajo el ratón: así se puede apuntar a uno metido dentro de otro. */
    private MapOverlaysPayload.Overlay overlayAt(double mx, double my) {
        MapOverlaysPayload.Overlay best = null;
        long bestSize = Long.MAX_VALUE;
        int cx = (mapL + mapR) / 2, cy = (mapT + mapB) / 2;
        for (var o : overlays) {
            if (!overlayShown(o) || !o.dimension().equals(dimension)) continue;
            int[] rc = overlayRect(o, cx, cy);
            // Con poco zoom se da un par de píxeles de margen para poder apuntar a áreas diminutas.
            int pad = rc[2] - rc[0] < 4 || rc[3] - rc[1] < 4 ? 2 : 0;
            if (mx < rc[0] - pad || mx >= rc[2] + pad || my < rc[1] - pad || my >= rc[3] + pad) continue;
            long size = (long) (o.maxX() - o.minX() + 1) * (o.maxZ() - o.minZ() + 1);
            if (size < bestSize) {
                bestSize = size;
                best = o;
            }
        }
        return best;
    }

    private void drawOverlays(GuiGraphicsExtractor c, int l, int t, int r, int b, int cx, int cy, MapOverlaysPayload.Overlay hovered) {
        if (overlays.isEmpty()) return;
        for (var o : overlays) {
            if (!overlayShown(o) || !o.dimension().equals(dimension)) continue;
            int[] rc = overlayRect(o, cx, cy);
            int clX = Math.max(l, rc[0]), clY = Math.max(t, rc[1]), clX2 = Math.min(r, rc[2]), clY2 = Math.min(b, rc[3]);
            if (clX2 <= clX || clY2 <= clY) continue;
            int color = o.kind() == MapOverlaysPayload.PERIMETER ? PERIMETER_COLOR : STORAGE_COLOR;
            boolean hover = o == hovered;
            c.fill(clX, clY, clX2, clY2, (hover ? 0x48000000 : 0x24000000) | (color & 0xFFFFFF));
            c.outline(clX, clY, clX2 - clX, clY2 - clY, hover ? 0xFFFFFFFF : color);
            // El nombre dentro, arriba a la izquierda, solo si cabe y las etiquetas están activadas.
            if (showLabels && !hover && clX2 - clX > 30 && clY2 - clY > 14) {
                String name = Theme428.ellipsize(font, o.name(), clX2 - clX - 6);
                c.text(font, name, clX + 3, clY + 3, color, true);
            }
        }
    }

    private void drawOverlayTip(GuiGraphicsExtractor c, MapOverlaysPayload.Overlay o, int mx, int my, int l, int t, int r, int b) {
        boolean perimeter = o.kind() == MapOverlaysPayload.PERIMETER;
        String title = (perimeter ? "Perímetro · " : "Almacén · ") + o.name();
        String size = (o.maxX() - o.minX() + 1) + " × " + (o.maxZ() - o.minZ() + 1) + " bloques · Y " + o.minY() + " → " + o.maxY();
        String coords = o.minX() + ", " + o.minZ() + " → " + o.maxX() + ", " + o.maxZ();
        int w = Math.max(font.width(title), Math.max(font.width(size), font.width(coords))) + 10;
        int h = 36;
        int x = Math.min(r - w - 2, mx + 12);
        int y = Math.min(b - h - 2, my + 12);
        x = Math.max(l + 2, x);
        y = Math.max(t + 2, y);
        c.fill(x, y, x + w, y + h, 0xF00E1015);
        c.outline(x, y, w, h, perimeter ? PERIMETER_COLOR : STORAGE_COLOR);
        c.text(font, title, x + 5, y + 4, Theme428.TEXT_PRIMARY, false);
        c.text(font, size, x + 5, y + 14, Theme428.TEXT_SECONDARY, false);
        c.text(font, coords, x + 5, y + 24, Theme428.TEXT_MUTED, false);
    }

    private void drawAreas(GuiGraphicsExtractor c, int l, int t, int r, int b, int cx, int cy, ExplorationMapOpenPayload.Area hovered) {
        if (formOpen || selecting) highlight(c, l, t, r, b, cx, cy);
        var sel = selected();
        List<ExplorationMapOpenPayload.Area> visible = new ArrayList<>();
        Map<ExplorationMapOpenPayload.Area, int[]> boxes = new HashMap<>();
        for (var area : areas) {
            if (!area.dimension().equals(dimension)) continue;
            int x = (int) (cx + (area.minChunkX() * 16 - centerX) * zoom);
            int y = (int) (cy + (area.minChunkZ() * 16 - centerZ) * zoom);
            int x2 = (int) (cx + ((area.maxChunkX() + 1) * 16 - centerX) * zoom);
            int y2 = (int) (cy + ((area.maxChunkZ() + 1) * 16 - centerZ) * zoom);
            int clX = Math.max(l, x), clY = Math.max(t, y), clX2 = Math.min(r, x2), clY2 = Math.min(b, y2);
            if (clX2 <= clX || clY2 <= clY) continue;
            boolean isSel = sel != null && area.name().equals(sel.name());
            boolean isHover = area == hovered;
            c.fill(clX, clY, clX2, clY2, isSel ? Theme428.withAlpha(Theme428.BRAND, 0x70) : (isHover ? Theme428.withAlpha(Theme428.BRAND, 0x50) : Theme428.withAlpha(Theme428.BRAND, 0x30)));
            int border = isSel || isHover ? 0xFFFFFFFF : Theme428.withAlpha(Theme428.BRAND, 0xC0);
            c.outline(clX, clY, clX2 - clX, clY2 - clY, border);
            if (isSel && clX2 - clX > 4 && clY2 - clY > 4) c.outline(clX + 1, clY + 1, clX2 - clX - 2, clY2 - clY - 2, border);
            visible.add(area);
            boxes.put(area, new int[]{clX, clY, clX2, clY2});
        }

        // Etiquetas sin solaparse: primero la seleccionada y la del cursor, después de mayor a menor.
        // Una etiqueta que choca con otra ya puesta no se dibuja (se ve al pasar el ratón o al acercar).
        visible.sort((a1, a2) -> Long.compare(areaSize(a2), areaSize(a1)));
        List<ExplorationMapOpenPayload.Area> order = new ArrayList<>();
        if (sel != null && boxes.containsKey(sel)) order.add(sel);
        if (hovered != null && hovered != sel && boxes.containsKey(hovered)) order.add(hovered);
        if (showLabels) {
            for (var a : visible) if (!order.contains(a)) order.add(a);
        }
        List<int[]> placed = new ArrayList<>();
        for (var area : order) {
            boolean priority = area == sel || area == hovered;
            int[] box = boxes.get(area);
            String label = priority ? area.name() + " · " + size(area) : area.name();
            int lw = font.width(label);
            int lx = box[2] + 4;
            if (lx + lw > r) lx = Math.max(l + 2, box[0] - lw - 4);
            int ly = Math.max(t + 2, Math.min(b - 12, box[1] + 2));
            int[] rect = {lx - 2, ly - 1, lx + lw + 2, ly + 10};
            if (!priority && collides(rect, placed)) continue;
            placed.add(rect);
            c.fill(rect[0], rect[1], rect[2], rect[3], priority ? 0xE00E1015 : 0xB00E1015);
            c.text(font, label, lx, ly, priority ? 0xFFFFFFFF : Theme428.BRAND);
        }
    }

    private static boolean collides(int[] rect, List<int[]> placed) {
        for (int[] p : placed) {
            if (rect[0] < p[2] + 2 && rect[2] + 2 > p[0] && rect[1] < p[3] + 1 && rect[3] + 1 > p[1]) return true;
        }
        return false;
    }

    private void highlight(GuiGraphicsExtractor c, int l, int t, int r, int b, int cx, int cy) {
        if (!chunkSnap()) {
            int[] bb = blockBounds();
            int x = (int) Math.floor(cx + (bb[0] - centerX) * zoom);
            int y = (int) Math.floor(cy + (bb[1] - centerZ) * zoom);
            int x2 = Math.max(x + 1, (int) Math.floor(cx + (bb[2] + 1 - centerX) * zoom));
            int y2 = Math.max(y + 1, (int) Math.floor(cy + (bb[3] + 1 - centerZ) * zoom));
            int clX = Math.max(l, x), clY = Math.max(t, y), clX2 = Math.min(r, x2), clY2 = Math.min(b, y2);
            if (clX2 <= clX || clY2 <= clY) return;
            c.fill(clX, clY, clX2, clY2, 0x5553A7E5);
            c.outline(clX, clY, clX2 - clX, clY2 - clY, 0xFF53A7E5);
            return;
        }
        int minCX = Math.min(selStartChunkX, selEndChunkX);
        int maxCX = Math.max(selStartChunkX, selEndChunkX);
        int minCZ = Math.min(selStartChunkZ, selEndChunkZ);
        int maxCZ = Math.max(selStartChunkZ, selEndChunkZ);
        int x = (int) (cx + (minCX * 16 - centerX) * zoom);
        int y = (int) (cy + (minCZ * 16 - centerZ) * zoom);
        int x2 = (int) (x + (maxCX - minCX + 1) * 16 * zoom);
        int y2 = (int) (y + (maxCZ - minCZ + 1) * 16 * zoom);
        int clippedX = Math.max(l, x);
        int clippedY = Math.max(t, y);
        int clippedX2 = Math.min(r, x2);
        int clippedY2 = Math.min(b, y2);
        c.fill(clippedX, clippedY, clippedX2, clippedY2, 0x55E55353);
        c.outline(clippedX, clippedY, Math.max(0, clippedX2 - clippedX), Math.max(0, clippedY2 - clippedY), 0xFFE55353);
    }

    private void grid(GuiGraphicsExtractor c, int l, int t, int r, int b, int cx, int cy) {
        if (showChunkGrid && 16 * zoom >= 4) gridLines(c, l, t, r, b, cx, cy, 16, 0x30FFFFFF);
        if (showRegionGrid && 512 * zoom >= 4) gridLines(c, l, t, r, b, cx, cy, 512, 0x90E0E0E0);
    }

    // ---------------------------------------------------------------- waypoints

    private static final int WP_SIZE = 14;

    /** Waypoints de la dimensión que se está viendo (vienen en el estado del dock). */
    private List<ScreenOpenNetworking.WaypointInfo> mapWaypoints() {
        var s = DockOverlay428.state();
        if (s == null || !s.waypoints || s.waypointList == null) return List.of();
        List<ScreenOpenNetworking.WaypointInfo> out = new ArrayList<>();
        for (var wp : s.waypointList) if (dimension.equals(wp.dimension)) out.add(wp);
        return out;
    }

    private boolean canTeleport() {
        return minecraft.player != null && minecraft.player.connection != null
            && (minecraft.player.isCreative() || minecraft.player.isSpectator());
    }

    private int wpScreenX(ScreenOpenNetworking.WaypointInfo wp, int cx) {
        return (int) Math.floor(cx + (wp.x + 0.5 - centerX) * zoom);
    }

    private int wpScreenY(ScreenOpenNetworking.WaypointInfo wp, int cy) {
        return (int) Math.floor(cy + (wp.z + 0.5 - centerZ) * zoom);
    }

    /** El de encima (el último que se dibuja) gana si hay varios bajo el ratón. */
    private ScreenOpenNetworking.WaypointInfo waypointAt(double x, double y) {
        if (!showWaypoints || x < mapL || x >= mapR || y < mapT || y >= mapB) return null;
        int cx = (mapL + mapR) / 2;
        int cy = (mapT + mapB) / 2;
        var list = mapWaypoints();
        int h = WP_SIZE / 2 + 1;
        for (int i = list.size() - 1; i >= 0; i--) {
            var wp = list.get(i);
            int sx = wpScreenX(wp, cx);
            int sy = wpScreenY(wp, cy);
            if (x >= sx - h && x < sx + h && y >= sy - h && y < sy + h) return wp;
        }
        return null;
    }

    private void drawWaypoints(GuiGraphicsExtractor c, int l, int t, int r, int b, int cx, int cy, ScreenOpenNetworking.WaypointInfo hovered) {
        if (!showWaypoints) return;
        int h = WP_SIZE / 2;
        for (var wp : mapWaypoints()) {
            int sx = wpScreenX(wp, cx);
            int sy = wpScreenY(wp, cy);
            if (sx + h + 60 < l || sx - h - 60 > r || sy + h + 12 < t || sy - h > b) continue;
            boolean over = wp == hovered;
            int bx = sx - h, by = sy - h;
            c.fill(bx - 1, by + 1, bx + WP_SIZE + 1, by + WP_SIZE + 2, 0x60000000);
            Theme428.drawCard(c, bx, by, WP_SIZE, WP_SIZE, over ? 0xF0282834 : 0xE6121216,
                over ? Theme428.TEXT_PRIMARY : WaypointsScreen.colorOf(wp));
            c.pose().pushMatrix();
            c.pose().translate(bx + 2f, by + 2f);
            c.pose().scale(0.625f, 0.625f);
            c.item(WaypointDock.icon(wp), 0, 0);
            c.pose().popMatrix();
            if (showLabels || over) {
                String name = Theme428.ellipsize(font, wp.name, 90);
                int tw = font.width(name);
                int tx = sx - tw / 2, ty = by + WP_SIZE + 2;
                c.fill(tx - 2, ty - 1, tx + tw + 2, ty + 9, 0xB0000000);
                c.text(font, name, tx, ty, over ? Theme428.TEXT_PRIMARY : 0xFFE6E6E6, false);
            }
        }
    }

    // ---------------------------------------------------------------- jugadores y bioma

    /**
     * Pide el estado al servidor cada 2 s, o antes (150 ms) si el ratón pasa a otro trozo de 4×4 bloques, para el bioma.
     * La lista de jugadores el servidor la manda como mucho cada 2 s.
     */
    private static String areaKey(String dimension, int x, int z) {
        int a = ExplorationMapStatusPayload.AREA;
        return dimension + " " + Math.floorDiv(x, a) + " " + Math.floorDiv(z, a);
    }

    /**
     * Pide estado al servidor: enseguida si el cuadrado de biomas bajo el ratón no está aún (el servidor ignora lo que
     * llegue a menos de 100 ms) y, si no, cada 2 s para la lista de jugadores y el mspt.
     */
    private void requestStatus(int wx, int wz) {
        long now = System.currentTimeMillis();
        if (biomeConnection != minecraft.getConnection()) { biomeConnection = minecraft.getConnection(); BIOME_AREAS.clear(); }
        String key = areaKey(dimension, wx, wz);
        int cell = key.hashCode();
        boolean need = !BIOME_AREAS.containsKey(key) && (cell != lastStatusCell || now - lastStatusRequest >= 600);
        if (now - lastStatusRequest < (need ? 110 : 2000)) return;
        lastStatusRequest = now;
        lastStatusCell = cell;
        statusDimension = dimension;
        ClientPlayNetworking.send(new ExplorationMapStatusRequestPayload(dimension, wx, wz));
    }

    /** Nombre del bioma: del propio cliente si tiene el chunk cargado y si no, lo último que dijo el servidor cerca. */
    private String biomeName(int wx, int wz) {
        String id = "";
        // El cliente devuelve un EmptyLevelChunk (todo Plains) para lo que no tiene, aunque hasChunk diga que sí: solo
        // vale un chunk de verdad. Y se lee directo del chunk porque getBiome mezcla cuartos de chunks vecinos.
        var chunk = playerInDimension() ? minecraft.level.getChunkSource().getChunk(wx >> 4, wz >> 4, net.minecraft.world.level.chunk.status.ChunkStatus.FULL, false) : null;
        if (chunk != null && !(chunk instanceof net.minecraft.world.level.chunk.EmptyLevelChunk)) {
            int y = chunk.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, wx & 15, wz & 15) - 1;
            id = chunk.getBiome(wx, y, wz).unwrapKey().map(k -> k.identifier().toString()).orElse("");
        } else {
            List<String> area = BIOME_AREAS.get(areaKey(dimension, wx, wz));
            if (area == null) return lastBiome; // Aún no ha llegado: se queda el último.
            int c = ExplorationMapStatusPayload.CELLS;
            id = area.get(Math.floorMod(wz, ExplorationMapStatusPayload.AREA) / 4 * c + Math.floorMod(wx, ExplorationMapStatusPayload.AREA) / 4);
        }
        Identifier key = id.isEmpty() ? null : Identifier.tryParse(id);
        lastBiome = key == null ? "" : Component.translatable("biome." + key.getNamespace() + "." + key.getPath()).getString();
        return lastBiome;
    }

    private record MapPlayer(String name, String uuid, double x, double z, float yaw, boolean self, boolean bot) { }

    /**
     * Jugadores a pintar: los que el cliente ve (posición al momento) y los que manda el servidor si la regla
     * mapShowAllPlayers está activa. Tú vas el último para quedar encima.
     */
    private List<MapPlayer> mapPlayers() {
        Map<String, MapPlayer> out = new LinkedHashMap<>();
        // Si deja de llegar la lista se queda la última posición conocida; quien sale del servidor (ya no está en el
        // tabulador) se quita al momento, sin esperar a la siguiente lista.
        // Solo el servidor sabe quién es un bot: se guarda aunque luego la posición salga de lo que ve el cliente.
        var connection = minecraft.getConnection();
        java.util.Set<String> bots = new java.util.HashSet<>();
        if (serverPlayersDimension.equals(dimension)) {
            for (var p : serverPlayers) {
                if (connection != null && connection.getPlayerInfo(p.uuid()) == null) continue;
                if (p.bot()) bots.add(p.uuid().toString());
                out.put(p.uuid().toString(), new MapPlayer(p.name(), p.uuid().toString(), p.x(), p.z(), p.yaw(), false, p.bot()));
            }
        }
        if (playerInDimension()) {
            for (var p : minecraft.level.players()) {
                if (p == minecraft.player || (p.isSpectator() && !minecraft.player.isSpectator())) continue;
                String id = p.getUUID().toString();
                out.put(id, new MapPlayer(p.getScoreboardName(), id, p.getX(), p.getZ(), p.getYRot(), false, bots.contains(id)));
            }
            var me = minecraft.player;
            out.remove(me.getUUID().toString());
            out.put(me.getUUID().toString(), new MapPlayer(me.getScoreboardName(), me.getUUID().toString(), me.getX(), me.getZ(), me.getYRot(), true, false));
        }
        return new ArrayList<>(out.values());
    }

    private double playerScreenX(MapPlayer p, int cx) { return cx + (p.x - centerX) * zoom; }
    private double playerScreenY(MapPlayer p, int cy) { return cy + (p.z - centerZ) * zoom; }

    private MapPlayer playerAt(List<MapPlayer> players, double mx, double my, int cx, int cy) {
        for (int i = players.size() - 1; i >= 0; i--) {
            var p = players.get(i);
            if (Math.abs(mx - playerScreenX(p, cx)) <= 5 && Math.abs(my - playerScreenY(p, cy)) <= 5) return p;
        }
        return null;
    }

    /**
     * Color de cada jugador en la barra de localización: el que tenga su icono (equipo, /waypoint) si el cliente lo
     * sigue, y si no el que saca el juego de su UUID, igual que la barra.
     */
    private Map<String, Integer> locatorColors() {
        Map<String, Integer> out = new HashMap<>();
        var connection = minecraft.getConnection();
        if (connection == null || minecraft.player == null) return out;
        connection.getWaypointManager().forEachWaypoint(minecraft.player, w -> w.id().left().ifPresent(id ->
            w.icon().color.ifPresent(color -> out.put(id.toString(), color))));
        return out;
    }

    private static int locatorColor(Map<String, Integer> colors, String uuid) {
        Integer color = colors.get(uuid);
        if (color != null) return 0xFF000000 | color;
        return 0xFF000000 | net.minecraft.util.ARGB.setBrightness(net.minecraft.util.ARGB.color(255, java.util.UUID.fromString(uuid).hashCode()), 0.9F);
    }

    private void drawPlayers(GuiGraphicsExtractor c, List<MapPlayer> players, int l, int t, int r, int b, int cx, int cy, MapPlayer hovered) {
        Map<String, Integer> colors = locatorColors();
        for (var p : players) {
            double px = playerScreenX(p, cx), py = playerScreenY(p, cy);
            if (px < l - 70 || px > r + 70 || py < t - 20 || py > b + 20) continue;
            boolean over = p == hovered;
            int color = locatorColor(colors, p.uuid);
            int edge = over ? 0xFFF4F4F4 : color;
            int hx = (int) Math.round(px) - 4, hy = (int) Math.round(py) - 4;
            c.fill(hx - 2, hy - 1, hx + 10, hy + 10, 0x50000000);
            c.fill(hx - 1, hy - 1, hx + 9, hy + 9, edge);
            drawArrow(c, hx + 4, hy + 4, p.yaw, p.self ? 0xFFF4F4F4 : 0xFFD0D0D0, color);
            PlayerFaces.draw(c, p.name, p.uuid, hx, hy, 8);
            if (p.bot) drawPixels(c, hx + 5, hy + 4, BOT_GEAR, BOT_GEAR_COLORS);
            if (!p.self && (showLabels || over)) {
                String name = Theme428.ellipsize(font, p.name, 90);
                int tw = font.width(name);
                int tx = hx + 4 - tw / 2, ty = hy + 11;
                c.fill(tx - 2, ty - 1, tx + tw + 2, ty + 9, 0xB0000000);
                c.text(font, name, tx, ty, over ? Theme428.TEXT_PRIMARY : 0xFFE6E6E6, false);
            }
        }
    }

    /*
     * Flecha de dirección en pixel art: siempre los mismos píxeles, sea cual sea el zoom, y gira alrededor de la cara
     * en 8 posiciones. Hay dos dibujos (recta hacia arriba y diagonal hacia arriba-derecha) y el resto sale de girarlos
     * 90°. Cada dibujo va en coordenadas respecto al centro de la cara (la cara ocupa -4..3 en x e y, su borde -5 y 4).
     * '#' relleno, 'o' contorno.
     */
    private static final String[] ARROW_UP = {
        "...oo...",
        "..o##o..",
        ".o####o.",
        "o######o",
        "oooooooo"};
    private static final int ARROW_UP_X = -4, ARROW_UP_Y = -10;
    private static final String[] ARROW_DIAGONAL = {
        "oooooo",
        "o####o",
        ".o###o",
        "..o##o",
        "...o#o",
        "....oo"};
    private static final int ARROW_DIAGONAL_X = 3, ARROW_DIAGONAL_Y = -9;
    /** [dirección 0..7, de 45° en 45° empezando arriba y en sentido horario] → {x, y, 1 si es relleno} por píxel. */
    private static final int[][][] ARROWS = new int[8][][];
    static {
        int[][] up = arrowPixels(ARROW_UP, ARROW_UP_X, ARROW_UP_Y), diagonal = arrowPixels(ARROW_DIAGONAL, ARROW_DIAGONAL_X, ARROW_DIAGONAL_Y);
        for (int i = 0; i < 4; i++) {
            ARROWS[i * 2] = up;
            ARROWS[i * 2 + 1] = diagonal;
            up = rotateArrow(up);
            diagonal = rotateArrow(diagonal);
        }
    }

    /** Engranaje en pixel art que marca a los bots, en la esquina de abajo a la derecha de la cara. */
    private static final String[] BOT_GEAR = {
        "..o.o..",
        ".ooooo.",
        "oo###oo",
        ".o#.#o.",
        "oo###oo",
        ".ooooo.",
        "..o.o.."};
    private static final Map<Character, Integer> BOT_GEAR_COLORS = Map.of('o', 0xFF1E2228, '#', 0xFFB8C2CC);

    private static void drawPixels(GuiGraphicsExtractor c, int x0, int y0, String[] rows, Map<Character, Integer> colors) {
        for (int y = 0; y < rows.length; y++) {
            for (int x = 0; x < rows[y].length(); x++) {
                Integer color = colors.get(rows[y].charAt(x));
                if (color != null) c.fill(x0 + x, y0 + y, x0 + x + 1, y0 + y + 1, color);
            }
        }
    }

    private static int[][] arrowPixels(String[] rows, int ox, int oy) {
        List<int[]> out = new ArrayList<>();
        for (int y = 0; y < rows.length; y++) {
            for (int x = 0; x < rows[y].length(); x++) {
                char ch = rows[y].charAt(x);
                if (ch != '.') out.add(new int[] {ox + x, oy + y, ch == '#' ? 1 : 0});
            }
        }
        return out.toArray(new int[0][]);
    }

    /** Gira 90° en sentido horario alrededor del centro de la cara: el píxel (x, y) pasa a (-y-1, x). */
    private static int[][] rotateArrow(int[][] pixels) {
        int[][] out = new int[pixels.length][];
        for (int i = 0; i < pixels.length; i++) out[i] = new int[] {-pixels[i][1] - 1, pixels[i][0], pixels[i][2]};
        return out;
    }

    /** Yaw 0 = sur (+Z), que en el mapa es abajo; la dirección se redondea a la más cercana de las 8. */
    private static void drawArrow(GuiGraphicsExtractor c, int centerX, int centerY, float yaw, int fill, int outline) {
        double rad = Math.toRadians(yaw);
        double angle = Math.atan2(-Math.sin(rad), -Math.cos(rad));
        int dir = Math.floorMod((int) Math.round(angle / (Math.PI / 4)), 8);
        for (int[] px : ARROWS[dir]) {
            int x = centerX + px[0], y = centerY + px[1];
            c.fill(x, y, x + 1, y + 1, px[2] == 1 ? fill : outline);
        }
    }

    private void gridLines(GuiGraphicsExtractor c, int l, int t, int r, int b, int cx, int cy, int spacing, int color) {
        int minX = (int) Math.floor(centerX + (l - cx) / zoom);
        int maxX = (int) Math.ceil(centerX + (r - cx) / zoom);
        int minZ = (int) Math.floor(centerZ + (t - cy) / zoom);
        int maxZ = (int) Math.ceil(centerZ + (b - cy) / zoom);
        for (int x = Math.floorDiv(minX, spacing) * spacing; x <= maxX; x += spacing) {
            int sx = (int) Math.floor(cx + (x - centerX) * zoom);
            if (sx >= l && sx < r) c.fill(sx, t, sx + 1, b, color);
        }
        for (int z = Math.floorDiv(minZ, spacing) * spacing; z <= maxZ; z += spacing) {
            int sy = (int) Math.floor(cy + (z - centerZ) * zoom);
            if (sy >= t && sy < b) c.fill(l, sy, r, sy + 1, color);
        }
    }

    // ---------------------------------------------------------------- input

    @Override
    public boolean mouseClicked(MouseButtonEvent event428, boolean doubleClick428) {
        double x = event428.x(), y = event428.y(); int button = MouseButtons428.classic(event428);
        if (formOpen) {
            if (button == 0 && formKind == Kind.STORAGE && awaitingSince == 0) {
                String project = projectAt(x, y);
                if (project != null) {
                    storageProject = project;
                    formError = "";
                    setFocused(null);
                    yMinField.setFocused(false);
                    yMaxField.setFocused(false);
                    return true;
                }
            }
            // Clic fuera del formulario: lo cierra, como Esc.
            if (button == 0 && (x < formX || x >= formX + formW || y < formY || y >= formY + formH) && awaitingSince == 0) {
                closeForm();
                return true;
            }
            super.mouseClicked(event428, doubleClick428);
            return true;
        }
        if (button == 0 && isCloseButtonHit(x, y)) {
            onClose();
            return true;
        }
        if (super.mouseClicked(event428, doubleClick428)) return true;
        if (searchField.isFocused()) {
            searchField.setFocused(false);
            setFocused(null);
        }
        if (settingsOpen && !inPopover(x, y)) {
            settingsOpen = false;
            clearArmed = false;
        }
        if (inSide(x, y)) {
            if (button == 0) clickZoneList(x, y);
            return true;
        }
        boolean inMap = x >= mapL && x < mapR && y >= mapT && y < mapB && !inPopover(x, y);
        int cx = (mapL + mapR) / 2;
        int cy = (mapT + mapB) / 2;
        if (button == 1 && inMap && (pickKind != null || !allowedKinds().isEmpty())) {
            setSelStart((int) Math.floor(centerX + (x - cx) / zoom), (int) Math.floor(centerZ + (y - cy) / zoom));
            selecting = true;
            return true;
        }
        if (button == 0 && inMap) {
            dragging = true;
            lastX = pressX = x;
            lastY = pressY = y;
            return true;
        }
        return false;
    }

    private void clickZoneList(double x, double y) {
        int top = listTop();
        int bottom = listBottom();
        if (y < top || y >= bottom || x < sideX + 6 || x >= sideX + SIDE_W - 6) return;
        int i = (int) ((y - top + listScroll) / ROW_H);
        List<ExplorationMapOpenPayload.Area> list = zoneList();
        if (i < 0 || i >= list.size()) return;
        var a = list.get(i);
        select(a);
        focusArea(a, false);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event428, double dx, double dy) {
        double x = event428.x(), y = event428.y(); int button = MouseButtons428.classic(event428);
        if (formOpen) {
            super.mouseDragged(event428, dx, dy);
            return true;
        }
        int cx = (mapL + mapR) / 2;
        int cy = (mapT + mapB) / 2;
        if (selecting && button == 1) {
            setSelEnd((int) Math.floor(centerX + (x - cx) / zoom), (int) Math.floor(centerZ + (y - cy) / zoom));
            return true;
        }
        if (dragging && button == 0) {
            centerX -= (x - lastX) / zoom;
            centerZ -= (y - lastY) / zoom;
            lastX = x;
            lastY = y;
            return true;
        }
        return super.mouseDragged(event428, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event428) {
        double x = event428.x(), y = event428.y(); int button = MouseButtons428.classic(event428);
        if (formOpen) {
            super.mouseReleased(event428);
            return true;
        }
        if (selecting && button == 1) {
            selecting = false;
            // Un clic derecho sin arrastrar sobre una zona la abre para editarla (solo OP), o da a elegir si ahí se
            // puede poner también un waypoint.
            if (pickKind == null && isOp() && selStartX == selEndX && selStartZ == selEndZ) {
                var area = areaAt(x, y);
                clickedArea = area;
                if (area != null && !allowedKinds().contains(Kind.WAYPOINT)) {
                    editClickedArea(area);
                    return true;
                }
            }
            afterSelection();
            return true;
        }
        if (button == 0 && dragging) {
            dragging = false;
            if (Math.abs(x - pressX) < 3 && Math.abs(y - pressY) < 3) {
                var wp = waypointAt(x, y);
                if (wp != null) {
                    if (canTeleport()) {
                        minecraft.player.connection.sendCommand("waypoints tp " + wp.name);
                        minecraft.gui.setScreen(null);
                    }
                    return true;
                }
                var area = areaAt(x, y);
                select(area);
                if (area != null) sideOpen = true;
            }
            return true;
        }
        return super.mouseReleased(event428);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double h, double v) {
        if (formOpen && formKind == Kind.STORAGE && v != 0) {
            projectScroll -= v * PROJECT_ROW_H * 2;
            return true;
        }
        if (formOpen || selecting) return true;
        if (v == 0) return false;
        if (inSide(x, y)) {
            listScroll -= v * ROW_H * 2;
            return true;
        }
        if (inPopover(x, y)) return true;
        int cx = (mapL + mapR) / 2;
        int cy = (mapT + mapB) / 2;
        double old = zoom;
        zoom = Math.max(MIN_ZOOM, Math.min(16, zoom * Math.pow(1.18, v)));
        centerX += (x - cx) * (1 / old - 1 / zoom);
        centerZ += (y - cy) * (1 / old - 1 / zoom);
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event428) {
        int key = event428.key(), scan = event428.keycode(), modifiers = event428.modifiers();
        if (formOpen) {
            if (key == InputConstants.KEY_ESCAPE) {
                closeForm();
                return true;
            }
            if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
                submit();
                return true;
            }
            // El campo se edita y se consumen todas las teclas para que Espacio o F no muevan el mapa detrás.
            super.keyPressed(event428);
            return true;
        }
        if (searchField.isFocused()) {
            if (key == InputConstants.KEY_ESCAPE) {
                searchField.setFocused(false);
                setFocused(null);
                return true;
            }
            super.keyPressed(event428);
            return true;
        }
        if (key == InputConstants.KEY_ESCAPE && settingsOpen) {
            settingsOpen = false;
            clearArmed = false;
            return true;
        }
        if (key == InputConstants.KEY_G && snapButtons[0].isVisible()) {
            setSnap(snapMode.next());
            return true;
        }
        if (key == InputConstants.KEY_SPACE) {
            centerOnPlayer();
            return true;
        }
        if (key == InputConstants.KEY_F) {
            centerX = centerZ = 0;
            zoom = 1;
            return true;
        }
        return super.keyPressed(event428);
    }

    @Override
    public void onClose() {
        if (returnScreen != null) {
            goBack();
            return;
        }
        clear();
        minecraft.gui.setScreen(null);
    }

    private void clear() {
        layer.release();
    }
}
