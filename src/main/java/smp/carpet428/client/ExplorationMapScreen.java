package smp.carpet428.client;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;

import java.util.*;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.renderer.RenderPipelines;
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
    private UiButton zoomOutButton, zoomLabelButton, zoomInButton, meButton, settingsButton;
    private UiButton maxReqButton, reloadButton, clearAllButton;
    private UiButton goButton, editButton, deleteButton;
    private UiButton submitButton, cancelButton;
    private UiTextField nameField, searchField;
    private ExplorationMapOpenPayload.Area editingArea;

    ExplorationMapScreen(ExplorationMapOpenPayload data) {
        super(Component.literal("Mapa de exploración"));
        dimension = data.dimension();
        centerX = data.centerChunkX() * 16.0;
        centerZ = data.centerChunkZ() * 16.0;
        maxRequests = data.maxRequests();
        mspt = data.mspt();
        areas = data.areas();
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

    void clientTileSaved(String world, String cacheDim, int level, int x, int z, smp.carpet428.exploration.MapPainter.Columns cols) { layer.clientTileSaved(world, cacheDim, level, x, z, cols); }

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
        formH = 96;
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
        cancelButton = UiButton.ghost(formX + formW - 28, formY + 6, 20, 18, "×", b -> formOpen = false);
        addWidget(nameField);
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
            tab.visible = bar;
            tab.setVariant(DIMS[i].equals(dimension) ? UiButton.Variant.PRIMARY : UiButton.Variant.SECONDARY);
        }

        int x = mapL + 6;
        int y = mapT + 6;
        chunkGridButton.visible = regionGridButton.visible = labelsButton.visible = bar;
        waypointsButton.visible = bar && !mapWaypoints().isEmpty();
        roofButton.visible = bar && "minecraft:the_nether".equals(dimension) && DockOverlay428.state().mapFromServer();
        for (UiButton b : new UiButton[]{chunkGridButton, regionGridButton, labelsButton, waypointsButton, roofButton}) {
            if (!b.visible) continue;
            b.setX(x);
            b.setY(y);
            x += b.getWidth() + 3;
        }
        chunkGridButton.setVariant(showChunkGrid ? UiButton.Variant.PRIMARY : UiButton.Variant.SECONDARY);
        regionGridButton.setVariant(showRegionGrid ? UiButton.Variant.PRIMARY : UiButton.Variant.SECONDARY);
        labelsButton.setVariant(showLabels ? UiButton.Variant.PRIMARY : UiButton.Variant.SECONDARY);
        waypointsButton.setVariant(showWaypoints ? UiButton.Variant.PRIMARY : UiButton.Variant.SECONDARY);
        roofButton.setVariant(netherRoof ? UiButton.Variant.PRIMARY : UiButton.Variant.SECONDARY);

        sideToggle.setLabel(sideOpen ? "Zonas ▸" : "◂ Zonas");
        sideToggle.setX(mapR - 6 - sideToggle.getWidth());
        sideToggle.setY(y);
        sideToggle.visible = bar;

        zoomLabelButton.setLabel(String.format(Locale.ROOT, zoom < 1 ? "%.2f×" : "%.1f×", zoom));
        boolean playerHere = playerInDimension();
        // Los ajustes avanzados son todos del servidor: con el mapa solo de cliente no aplican.
        boolean fromServer = DockOverlay428.state().mapFromServer();
        if (!fromServer) settingsOpen = false;
        int bx = mapR - 6;
        int by = mapB - 6 - 16;
        for (UiButton b : new UiButton[]{settingsButton, meButton, zoomInButton, zoomLabelButton, zoomOutButton}) {
            boolean show = bar && (b != meButton || playerHere) && (b != settingsButton || fromServer);
            b.visible = show;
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
            b.visible = pop;
            py += 22;
        }
        clearAllButton.setLabel(clearArmed ? "Pulsa otra vez para vaciar" : "Vaciar caché del mapa");

        boolean side = bar && sideOpen;
        searchField.setBoxBounds(sideX + 6, sideY + 6, SIDE_W - 12, 18);
        searchField.visible = side;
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
        goButton.visible = showSel;
        editButton.visible = showSel && op;
        deleteButton.visible = showSel && op;
        deleteButton.setLabel(deleteArmed ? "¿Seguro?" : "Borrar");
        deleteButton.setTooltip(Tooltip.create(Component.literal(deleteArmed ? "Pulsa otra vez para borrar la zona" : "Borrar la zona")));

        nameField.setBoxBounds(formX + 12, formY + 40, formW - 24, 19);
        nameField.visible = formOpen;
        submitButton.setX(formX + formW - 116);
        submitButton.setY(formY + formH - 28);
        submitButton.visible = formOpen;
        cancelButton.setX(formX + formW - 28);
        cancelButton.setY(formY + 6);
        cancelButton.visible = formOpen;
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

    private void openCreate() {
        editingArea = null;
        nameField.setValue("");
        submitButton.setLabel("Crear zona");
        openForm();
    }

    private void openEdit(ExplorationMapOpenPayload.Area area) {
        editingArea = area;
        nameField.setValue(area.name());
        selStartChunkX = area.minChunkX();
        selStartChunkZ = area.minChunkZ();
        selEndChunkX = area.maxChunkX();
        selEndChunkZ = area.maxChunkZ();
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
        formOpen = false;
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
    public void extractRenderState(GuiGraphicsExtractor c, int mx, int my, float d) {
        computeLayout();
        layoutWidgets();
        int l = mapL, t = mapT, r = mapR, b = mapB;
        int cx = (l + r) / 2;
        int cy = (t + b) / 2;
        boolean inMap = !formOpen && mx >= l && mx < r && my >= t && my < b && !overWidget(mx, my) && !inPopover(mx, my);

        extractBackground(c, mx, my, d);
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
        drawAreas(c, l, t, r, b, cx, cy, hovered);
        drawWaypoints(c, l, t, r, b, cx, cy, hoveredWp);
        drawPlayers(c, players, l, t, r, b, cx, cy, hoveredPlayer);
        c.disableScissor();
        c.outline(l, t, r - l, b - t, Theme428.BORDER_SUBTLE);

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
        String hint = "Arrastrar mueve · rueda zoom · clic selecciona" + (isOp() ? " · clic der. nueva zona" : "") + " · Espacio tu pos · F 0,0";
        hint = Theme428.ellipsize(font, hint, Math.max(0, panelX + panelW - 12 - sx - 16));
        c.text(font, hint, panelX + panelW - 12 - font.width(hint), fy + 4, Theme428.TEXT_MUTED, false);

        if (formOpen) {
            c.fill(0, 0, width, height, 0x80000000);
            drawFormPanel(c, mx, my, d);
        }

        super.extractRenderState(c, mx, my, d);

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
            if (e instanceof AbstractWidget w && w.visible && w.isMouseOver(mx, my)) return true;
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
        String title = editingArea == null ? "Nueva zona" : ("Editar · " + editingArea.name());
        c.text(font, Theme428.ellipsize(font, title, formW - 44), formX + 12, formY + 6, Theme428.TEXT_PRIMARY);
        int minCX = Math.min(selStartChunkX, selEndChunkX);
        int maxCX = Math.max(selStartChunkX, selEndChunkX);
        int minCZ = Math.min(selStartChunkZ, selEndChunkZ);
        int maxCZ = Math.max(selStartChunkZ, selEndChunkZ);
        String bounds = minCX + "," + minCZ + " → " + maxCX + "," + maxCZ + " (" + (maxCX - minCX + 1) + "×" + (maxCZ - minCZ + 1) + " chunks)";
        c.text(font, Theme428.ellipsize(font, bounds, formW - 24), formX + 12, formY + 19, Theme428.TEXT_SECONDARY, false);
        nameField.renderBox(c, formX + 12, formY + 40, formW - 24, 19, mx, my, d);
        Theme428.drawFooter(c, formX, formY + formH - 36, formW, formY + formH);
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
            c.fill(clX, clY, clX2, clY2, isSel ? 0x50FFE08A : (isHover ? 0x48E0A95B : 0x30E0A95B));
            int border = isSel || isHover ? 0xFFFFFFFF : 0xC0FFD584;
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
            c.text(font, label, lx, ly, priority ? 0xFFFFFFFF : 0xFFFFD584);
        }
    }

    private static boolean collides(int[] rect, List<int[]> placed) {
        for (int[] p : placed) {
            if (rect[0] < p[2] + 2 && rect[2] + 2 > p[0] && rect[1] < p[3] + 1 && rect[3] + 1 > p[1]) return true;
        }
        return false;
    }

    private void highlight(GuiGraphicsExtractor c, int l, int t, int r, int b, int cx, int cy) {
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
            id = chunk.getNoiseBiome(wx >> 2, y >> 2, wz >> 2).unwrapKey().map(k -> k.identifier().toString()).orElse("");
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

    private record MapPlayer(String name, String uuid, double x, double z, float yaw, boolean self) { }

    /**
     * Jugadores a pintar: los que el cliente ve (posición al momento) y los que manda el servidor si la regla
     * mapShowAllPlayers está activa. Tú vas el último para quedar encima.
     */
    private List<MapPlayer> mapPlayers() {
        Map<String, MapPlayer> out = new LinkedHashMap<>();
        // Si deja de llegar la lista se queda la última posición conocida; quien sale del servidor (ya no está en el
        // tabulador) se quita al momento, sin esperar a la siguiente lista.
        var connection = minecraft.getConnection();
        if (serverPlayersDimension.equals(dimension)) {
            for (var p : serverPlayers) if (connection == null || connection.getPlayerInfo(p.uuid()) != null) out.put(p.uuid().toString(), new MapPlayer(p.name(), p.uuid().toString(), p.x(), p.z(), p.yaw(), false));
        }
        if (playerInDimension()) {
            for (var p : minecraft.level.players()) {
                if (p == minecraft.player || (p.isSpectator() && !minecraft.player.isSpectator())) continue;
                out.put(p.getUUID().toString(), new MapPlayer(p.getScoreboardName(), p.getUUID().toString(), p.getX(), p.getZ(), p.getYRot(), false));
            }
            var me = minecraft.player;
            out.remove(me.getUUID().toString());
            out.put(me.getUUID().toString(), new MapPlayer(me.getScoreboardName(), me.getUUID().toString(), me.getX(), me.getZ(), me.getYRot(), true));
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
        if (button == 1 && inMap && isOp()) {
            selStartChunkX = selEndChunkX = Math.floorDiv((int) Math.floor(centerX + (x - cx) / zoom), 16);
            selStartChunkZ = selEndChunkZ = Math.floorDiv((int) Math.floor(centerZ + (y - cy) / zoom), 16);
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
            selEndChunkX = Math.floorDiv((int) Math.floor(centerX + (x - cx) / zoom), 16);
            selEndChunkZ = Math.floorDiv((int) Math.floor(centerZ + (y - cy) / zoom), 16);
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
            int minCX = Math.min(selStartChunkX, selEndChunkX);
            int maxCX = Math.max(selStartChunkX, selEndChunkX);
            int minCZ = Math.min(selStartChunkZ, selEndChunkZ);
            int maxCZ = Math.max(selStartChunkZ, selEndChunkZ);
            if (selStartChunkX == selEndChunkX && selStartChunkZ == selEndChunkZ) {
                var area = areaAt(x, y);
                if (area != null) {
                    select(area);
                    openEdit(area);
                    return true;
                }
            }
            for (var area : areas) {
                if (area.dimension().equals(dimension)
                    && area.minChunkX() == minCX && area.minChunkZ() == minCZ
                    && area.maxChunkX() == maxCX && area.maxChunkZ() == maxCZ) {
                    select(area);
                    openEdit(area);
                    return true;
                }
            }
            openCreate();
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
                formOpen = false;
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
        clear();
        minecraft.gui.setScreen(null);
    }

    private void clear() {
        layer.release();
    }
}
