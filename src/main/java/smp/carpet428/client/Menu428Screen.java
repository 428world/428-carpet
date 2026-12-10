package smp.carpet428.client;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.PlayerSkinDrawer;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;
import smp.carpet428.Carpet428;
import smp.carpet428.client.ui.Theme428;
import smp.carpet428.client.ui.UiScreen;
import smp.carpet428.client.ui.UiTextField;
import smp.carpet428.motd.MotdMarkup;
import smp.carpet428.network.PerimeterNetworking.HudSnapshot;
import smp.carpet428.network.ScreenOpenNetworking.DockState;
import smp.carpet428.network.ScreenOpenRequestPayload;
import smp.carpet428.network.TodoActionPayload;

/** Menú de 428: ventana centrada que se abre con el logo (inventario y pausa) o con su tecla propia. */
public final class Menu428Screen extends UiScreen {
    private static final Identifier LOGO = Carpet428.id("textures/gui/carpet428_logo.png");
    private static final String[] SERVERS = {"SMP", "CMP", "MMP"};
    private static final String[] GROUPS = {"JUEGO", "CONSTRUCCIÓN", "ADMIN · OP"};
    private static final int HEADER_H = 44;
    private static final int FOOTER_H = 20;
    private static final int SIDE_W = 180;
    private static final int GAP = 5;
    private static final int SEARCH_H = 18;
    private static final int QUICK_H = 39;
    private static final int SCAN_DOT = 0xFF5BD67A;

    // ---- Volver al menú (Esc y botón "← Menú") ----
    /** Menú al que vuelve la pantalla del mod abierta desde él. */
    private static @Nullable Menu428Screen returnTo;
    /** Pantalla abierta directamente desde el menú: es la que lleva el botón "← Menú" en la cabecera. */
    private static @Nullable Screen menuChild;
    /** true mientras se procesa una pulsación de Esc. */
    private static boolean escActive;
    /** Último apartado abierto en esta sesión, para el bloque "Continuar". */
    private static @Nullable String lastSectionId;
    /** Último modo de Careful break distinto de off, para volver a él con el interruptor. */
    private static String lastCarefulMode = "sneak";

    public static void beginEsc() { escActive = true; }
    public static void endEsc() { escActive = false; }

    /** true si la pantalla se abrió desde el menú y debe mostrar "← Menú". */
    public static boolean isMenuChild(Screen screen) {
        return returnTo != null && screen != null && screen == menuChild;
    }

    /** Vuelve al menú desde la pantalla abierta desde él. */
    public static boolean goBack() {
        Menu428Screen target = returnTo;
        if (target == null || target.client == null) return false;
        returnTo = null;
        menuChild = null;
        target.client.setScreen(target);
        return true;
    }

    /**
     * Llamado al cambiar de pantalla. Si Esc va a cerrar del todo una pantalla del mod abierta desde el menú,
     * devuelve el menú para abrirlo en su lugar; si no, null.
     */
    public static @Nullable Screen redirect(@Nullable Screen current, @Nullable Screen next) {
        if (next != null) {
            if (!GuiScale428.isModScreen(next)) {
                returnTo = null;
                menuChild = null;
            } else if (next instanceof Menu428Screen) {
                menuChild = null;
            } else if (returnTo != null && (current instanceof Menu428Screen
                || (current != null && current == menuChild && (next.getClass() == current.getClass()
                    || (current instanceof StatsScreen && next instanceof RegistryScreen)
                    || (current instanceof RegistryScreen && next instanceof StatsScreen))))) {
                // Recién abierta desde el menú, o la misma pantalla reconstruida al llegarle datos nuevos.
                menuChild = next;
            }
            return null;
        }
        Menu428Screen target = returnTo;
        returnTo = null;
        menuChild = null;
        if (target == null || !escActive || current == null || current instanceof Menu428Screen) return null;
        if (!GuiScale428.isModScreen(current)) return null;
        return target;
    }

    /** rule: regla de Carpet que hay que activar al abrirlo (null si ya está activa). group: índice en GROUPS. */
    private record Section(String title, String desc, String id, ItemStack icon, @Nullable String rule, int group) {}

    private record Hit(int x, int y, int w, int h, Runnable action) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    /** Posición de un apartado en el último frame, para moverse con las flechas. */
    private record Tile(int index, int x, int y, int w, int h) {
        int cx() { return x + w / 2; }
        int cy() { return y + h / 2; }
    }

    private final @Nullable Screen parent;
    /** Zonas clicables del último frame: el layout se calcula solo en render. */
    private final List<Hit> hits = new ArrayList<>();
    private final List<Tile> tiles = new ArrayList<>();
    private List<Section> sections = List.of();
    /** Apartados que pasan el filtro de búsqueda, en el orden en que se dibujan. */
    private List<Section> visible = List.of();
    private String hoverDesc = null;
    /** Apartado elegido con el teclado (-1: ninguno); índice en visible. */
    private int selected = -1;
    private UiTextField search;
    private String query = "";
    private int searchX, searchY, searchW;

    public Menu428Screen(@Nullable Screen parent) {
        super(Text.literal("Menú 428"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        search = new UiTextField(textRenderer, 0, 0, 100, SEARCH_H, "Buscar apartado…  ( / )");
        search.setMaxLength(32);
        search.setText(query);
        addSelectableChild(search);
        requestState();
    }

    static void requestState() {
        if (ClientPlayNetworking.canSend(ScreenOpenRequestPayload.ID)) {
            ClientPlayNetworking.send(new ScreenOpenRequestPayload("dock"));
        }
    }

    @Override
    public void close() {
        if (client != null) client.setScreen(parent);
    }

    private static List<Section> buildSections(DockState s) {
        List<Section> out = new ArrayList<>();
        // Un OP ve todos los apartados: si su regla está apagada, abrirlo la activa.
        add(out, s, s.guide, "commandGuide", "Guías", "Guías del servidor", "guide", Items.BOOKSHELF, 0);
        add(out, s, s.exploration, "explorationManager", "Mapa", "Zonas de generación del mundo", "exploration", Items.FILLED_MAP, 0);
        add(out, s, s.waypoints, "commandWaypoints", "Waypoints", "Puntos guardados del servidor", "waypoints", Items.RECOVERY_COMPASS, 0);
        add(out, s, s.finder, "commandFinder", "Buscar", "Encontrar y contar ítems en los almacenes", "finder", Items.SPYGLASS, 0);
        add(out, s, s.projects, "commandProjects", "Proyectos", "Planos, materiales y subregiones", "projects", Items.SHULKER_BOX, 1);
        add(out, s, s.perimeters, "commandPerimeters", "Perímetros", "Zonas, paleta de bloques y guías 3D", "perimeters", Items.TNT, 1);
        add(out, s, s.actions, "commandActions", "Acciones", "Automatizar comandos del servidor", "actions", Items.COMPARATOR, 1);
        if (s.isOp) add(out, s, s.viewInv, "commandViewInventory", "Inventarios", "Ver y editar inventarios de jugadores y bots", "inventories", Items.ENDER_CHEST, 2);
        if (s.isOp) add(out, s, s.stats, "commandStats", "Stats", "Scoreboards y objetivos", "stats", Items.WRITABLE_BOOK, 2);
        if (s.isOp) add(out, s, s.stats, "commandStats", "Registro", "Jugadores, bots y archivos", "registry", Items.NAME_TAG, 2);
        if (s.isOp) out.add(new Section("Rules", "Reglas de Carpet, 428 y Aeternum", "rules", new ItemStack(Items.COMMAND_BLOCK), null, 2));
        return out;
    }

    private static void add(List<Section> out, DockState s, boolean on, String rule, String title, String desc, String id,
                            net.minecraft.item.Item icon, int group) {
        if (on) out.add(new Section(title, desc, id, new ItemStack(icon), null, group));
        else if (s.isOp) out.add(new Section(title, desc + "  ·  se activará la regla " + rule, id, new ItemStack(icon), rule, group));
    }

    private List<Section> filter(List<Section> all) {
        String q = query.trim().toLowerCase(Locale.ROOT);
        if (q.isEmpty()) return all;
        List<Section> out = new ArrayList<>();
        for (Section s : all) {
            if (s.title.toLowerCase(Locale.ROOT).contains(q) || s.desc.toLowerCase(Locale.ROOT).contains(q)
                || s.id.contains(q)) out.add(s);
        }
        return out;
    }

    private @Nullable Section section(String id) {
        for (Section s : sections) if (s.id.equals(id)) return s;
        return null;
    }

    private void openSection(Section section) {
        if (client == null) return;
        Screen local = switch (section.id) {
            case "waypoints" -> new WaypointsScreen(this);
            case "finder" -> new FinderScreen(this);
            case "inventories" -> new InventoriesScreen(this);
            default -> null;
        };
        if (local == null && !ClientPlayNetworking.canSend(ScreenOpenRequestPayload.ID)) return;
        if (section.rule != null) {
            // Activa la regla antes de pedir la pantalla; los paquetes llegan al servidor en orden.
            command("carpet " + section.rule + " true", false);
            requestState();
        }
        lastSectionId = section.id;
        returnTo = this;
        if (local != null) client.setScreen(local);
        else {
            RegistryScreen.openNext = "registry".equals(section.id);
            ClientPlayNetworking.send(new ScreenOpenRequestPayload(section.id));
        }
    }

    /** Abre el cuadro de nueva nota; si la regla está apagada y eres OP, la activa antes. */
    private void openNoteInput(DockState s) {
        if (client == null || (!s.todoList && !s.isOp)) return;
        if (!s.todoList) {
            command("carpet todoList true", false);
            s.todoList = true;
            requestState();
        }
        client.setScreen(new TodoQuickInputScreen());
    }

    /** Ejecuta un comando; si leave, vuelve al juego. */
    private void command(String cmd, boolean leave) {
        if (client == null || client.player == null || client.player.networkHandler == null) return;
        client.player.networkHandler.sendChatCommand(cmd);
        if (leave) client.setScreen(null);
    }

    private static boolean over(int x, int y, int w, int h, int mx, int my) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    /** Botón plano con texto centrado; registra su zona clicable. */
    private void button(DrawContext c, int x, int y, int w, int h, String label, boolean active, int mx, int my, @Nullable Runnable action) {
        boolean hover = action != null && over(x, y, w, h, mx, my);
        int bg = active ? Theme428.CARD_SELECTED : hover ? Theme428.CARD_HOVER : Theme428.CARD_BG;
        int border = active ? Theme428.TEXT_PRIMARY : hover ? Theme428.BORDER_BRIGHT : Theme428.BORDER_SUBTLE;
        Theme428.drawCard(c, x, y, w, h, bg, border);
        int color = action == null && !active ? Theme428.TEXT_MUTED : active || hover ? Theme428.TEXT_PRIMARY : Theme428.TEXT_SECONDARY;
        c.drawText(textRenderer, label, x + (w - textRenderer.getWidth(label)) / 2, y + (h - 7) / 2, color, false);
        if (action != null) hits.add(new Hit(x, y, w, h, action));
    }

    private void label(DrawContext c, String text, int x, int y) {
        c.drawText(textRenderer, text, x, y, Theme428.TEXT_MUTED, false);
    }

    /** Enlace de texto alineado a la derecha (Editar, + Nota). */
    private void link(DrawContext c, String text, int right, int y, int mx, int my, Runnable action) {
        int tw = textRenderer.getWidth(text);
        boolean hover = over(right - tw - 2, y - 2, tw + 4, 12, mx, my);
        c.drawText(textRenderer, text, right - tw, y, hover ? Theme428.TEXT_PRIMARY : Theme428.TEXT_SECONDARY, false);
        hits.add(new Hit(right - tw - 2, y - 2, tw + 4, 12, action));
    }

    private boolean searchFocused() {
        return search != null && search.isFocused();
    }

    private String menuKeyName() {
        if (ScreenKeybinds.menuKey == null) return "Tab";
        return ScreenKeybinds.menuKey.getBoundKeyLocalizedText().getString();
    }

    @Override
    public void render(DrawContext c, int mx, int my, float delta) {
        super.render(c, mx, my, delta);
        hits.clear();
        tiles.clear();
        hoverDesc = null;
        if (client == null || client.player == null) return;
        DockState s = DockOverlay428.state();
        sections = buildSections(s);
        String typed = search.getText();
        if (!typed.equals(query)) {
            query = typed;
            selected = query.isBlank() ? -1 : 0;
        }
        visible = filter(sections);
        if (selected >= visible.size()) selected = visible.size() - 1;

        computePanel(Math.min(640, (int) (width * 0.75)), Math.min(420, (int) (height * 0.78)));
        Theme428.drawPanel(c, panelX, panelY, panelW, panelH);
        renderHeader(c, s, mx, my);

        int bodyTop = panelY + HEADER_H;
        int bodyBottom = panelY + panelH - FOOTER_H;
        int sideX = panelX + panelW - SIDE_W;
        c.fill(sideX, bodyTop, panelX + panelW - 1, bodyBottom, Theme428.SIDEBAR_BG);
        c.fill(sideX, bodyTop, sideX + 1, bodyBottom, Theme428.BORDER_SUBTLE);

        renderMain(c, s, panelX + 12, bodyTop + 10, sideX - panelX - 24, bodyBottom - bodyTop - 20, mx, my, delta);
        renderSide(c, s, sideX + 10, bodyTop + 10, SIDE_W - 20, bodyBottom - bodyTop - 18, mx, my);
        renderFooter(c, bodyBottom);
    }

    private List<PlayerListEntry> onlinePlayers() {
        Collection<PlayerListEntry> entries = client.getNetworkHandler() != null ? client.getNetworkHandler().getPlayerList() : List.of();
        List<PlayerListEntry> players = new ArrayList<>(entries);
        players.sort(Comparator.comparing(e -> e.getProfile().getName().toLowerCase(Locale.ROOT)));
        return players;
    }

    private void renderHeader(DrawContext c, DockState s, int mx, int my) {
        Theme428.drawHeader(c, panelX, panelY, panelW, HEADER_H);
        c.drawTexture(RenderPipelines.GUI_TEXTURED, LOGO, panelX + 10, panelY + 10, 0f, 0f, 24, 24, 24, 24);
        c.drawTextWithShadow(textRenderer, "428", panelX + 42, panelY + 11, Theme428.TEXT_PRIMARY);
        int online = onlinePlayers().size();
        String base = s.activeTime != null && !s.activeTime.isEmpty() ? s.activeTime : "Menú del servidor";
        String sub = base + "  ·  " + online + " en línea";
        c.drawText(textRenderer, sub, panelX + 42, panelY + 24, Theme428.TEXT_SECONDARY, false);
        int leftEnd = panelX + 42 + Math.max(textRenderer.getWidth("428"), textRenderer.getWidth(sub)) + 14;

        drawCloseButton(c, mx, my);
        hits.add(new Hit(panelX + panelW - 28, panelY + 10, 20, 20, this::close));

        // Config del dock de Tab, junto a cerrar.
        int gx = panelX + panelW - 52;
        boolean gearHover = over(gx, panelY + 10, 20, 20, mx, my);
        if (gearHover) {
            c.fill(gx, panelY + 10, gx + 20, panelY + 30, Theme428.CARD_HOVER);
            c.drawBorder(gx, panelY + 10, 20, 20, Theme428.BORDER_BRIGHT);
            hoverDesc = "Configurar el dock de Tab: qué ves al mantener Tab";
        }
        Theme428.drawGear(c, gx + 4, panelY + 14, gearHover ? Theme428.TEXT_PRIMARY : Theme428.TEXT_SECONDARY);
        hits.add(new Hit(gx, panelY + 10, 20, 20, () -> client.setScreen(new DockConfigScreen(this))));

        int rx = panelX + panelW - 60;
        if (s.isOp) {
            int bw = textRenderer.getWidth("OP") + 10;
            rx -= bw;
            Theme428.drawBadge(c, textRenderer, rx, panelY + 15, "OP", Theme428.CARD_SELECTED, Theme428.TEXT_PRIMARY);
            rx -= 6;
        }
        String name = client.player.getGameProfile().getName();
        PlayerListEntry self = client.getNetworkHandler() != null ? client.getNetworkHandler().getPlayerListEntry(client.player.getUuid()) : null;
        int nx = rx - textRenderer.getWidth(name);
        c.drawText(textRenderer, name, nx, panelY + 18, Theme428.TEXT_PRIMARY, false);
        if (self != null) PlayerSkinDrawer.draw(c, self.getSkinTextures(), nx - 12, panelY + 17, 8);
        int rightStart = nx - 12 - 14;

        // Selector de servidor centrado en la cabecera.
        int pillW = 34;
        int total = SERVERS.length * pillW + (SERVERS.length - 1) * 4;
        int start = panelX + (panelW - total) / 2;
        if (start < leftEnd) start = leftEnd;
        if (start + total > rightStart) return;
        for (int i = 0; i < SERVERS.length; i++) {
            String srv = SERVERS[i];
            int bx = start + i * (pillW + 4);
            button(c, bx, panelY + 13, pillW, 18, srv, false, mx, my, () -> command("server " + srv, true));
            if (over(bx, panelY + 13, pillW, 18, mx, my)) hoverDesc = "Cambiar al servidor " + srv;
        }
    }

    /** Cámara y Careful break salen si su regla está activa; a un OP le salen siempre y el clic activa la regla. */
    private boolean hasQuickRow(DockState s) {
        boolean showDims = s.dimension && (client.player.isCreative() || client.player.isSpectator());
        boolean csOn = s.cameraMode != null && !"off".equals(s.cameraMode);
        return showDims || s.isOp || csOn || s.carefulBreak;
    }

    private void renderMain(DrawContext c, DockState s, int x, int y, int w, int h, int mx, int my, float delta) {
        // Búsqueda de apartados: "/" la enfoca, Enter abre el primero.
        searchX = x;
        searchY = y;
        searchW = w;
        search.setBoxBounds(x, y, w, SEARCH_H);
        search.renderBox(c, x, y, w, SEARCH_H, mx, my, delta);
        if (over(x, y, w, SEARCH_H, mx, my) && !searchFocused()) hoverDesc = "Filtra los apartados por nombre  ·  atajo /";

        boolean quick = hasQuickRow(s);
        int top = y + SEARCH_H + 9;
        int bottom = y + h - (quick ? QUICK_H : 0);

        if (visible.isEmpty()) {
            String msg = query.isBlank() ? "No hay apartados activos en este servidor."
                : "Ningún apartado coincide con «" + query.trim() + "».";
            c.drawText(textRenderer, Theme428.ellipsize(textRenderer, msg, w), x, top + 4, Theme428.TEXT_SECONDARY, false);
        } else {
            renderTiles(c, s, x, top, w, bottom - top, mx, my);
        }
        if (quick) renderQuick(c, s, x, y + h - 27, w, mx, my);
    }

    /** Apartados agrupados (Juego, Construcción, Admin); si no caben, rejilla compacta sin grupos. */
    private void renderTiles(DrawContext c, DockState s, int x, int y, int w, int h, int mx, int my) {
        List<List<Integer>> groups = new ArrayList<>();
        for (int g = 0; g < GROUPS.length; g++) groups.add(new ArrayList<>());
        for (int i = 0; i < visible.size(); i++) groups.get(visible.get(i).group).add(i);
        int nonEmpty = 0;
        int rows = 0;
        int cols = 4;
        for (List<Integer> g : groups) {
            if (g.isEmpty()) continue;
            nonEmpty++;
            rows += (g.size() + cols - 1) / cols;
        }
        int labelH = 12;
        int groupGap = 7;
        int tileH = (h - nonEmpty * labelH - (nonEmpty - 1) * groupGap - Math.max(0, rows - nonEmpty) * GAP) / Math.max(1, rows);
        tileH = Math.min(64, tileH);
        int tileW = (w - (cols - 1) * GAP) / cols;

        if (tileH >= 30) {
            int py = y;
            for (int g = 0; g < GROUPS.length; g++) {
                List<Integer> idx = groups.get(g);
                if (idx.isEmpty()) continue;
                label(c, GROUPS[g], x, py);
                py += labelH;
                for (int k = 0; k < idx.size(); k++) {
                    int tx = x + (k % cols) * (tileW + GAP);
                    int ty = py + (k / cols) * (tileH + GAP);
                    drawTile(c, s, idx.get(k), tx, ty, tileW, tileH, mx, my);
                }
                py += ((idx.size() + cols - 1) / cols) * (tileH + GAP) - GAP + groupGap;
            }
            return;
        }

        // Poco espacio: todo en una rejilla sin títulos de grupo.
        cols = w >= 400 ? 5 : 4;
        tileW = (w - (cols - 1) * GAP) / cols;
        int flatRows = (visible.size() + cols - 1) / cols;
        tileH = Math.max(22, Math.min(64, (h - (flatRows - 1) * GAP) / flatRows));
        for (int i = 0; i < visible.size(); i++) {
            drawTile(c, s, i, x + (i % cols) * (tileW + GAP), y + (i / cols) * (tileH + GAP), tileW, tileH, mx, my);
        }
    }

    private void drawTile(DrawContext c, DockState s, int i, int tx, int ty, int tw, int th, int mx, int my) {
        Section sec = visible.get(i);
        boolean hover = over(tx, ty, tw, th, mx, my);
        boolean sel = i == selected;
        boolean lit = hover || sel;
        Theme428.drawCard(c, tx, ty, tw, th, lit ? Theme428.CARD_HOVER : Theme428.CARD_BG,
            lit ? Theme428.TEXT_PRIMARY : Theme428.BORDER_SUBTLE);
        if (sel) c.fill(tx + 1, ty + th - 3, tx + tw - 1, ty + th - 1, Theme428.TEXT_PRIMARY);
        int titleColor = lit ? Theme428.TEXT_PRIMARY : Theme428.TEXT_SECONDARY;
        if (th >= 40) {
            // Icono a 2× si hay sitio (fichas altas), si no a tamaño normal.
            float sc = th >= 60 ? 2f : th >= 50 ? 1.5f : 1f;
            int is = Math.round(16 * sc);
            int iy = ty + (th - is - 14) / 2;
            c.getMatrices().pushMatrix();
            c.getMatrices().translate(tx + (tw - is) / 2f, iy);
            c.getMatrices().scale(sc, sc);
            c.drawItem(sec.icon, 0, 0);
            c.getMatrices().popMatrix();
            String title = Theme428.ellipsize(textRenderer, sec.title, tw - 6);
            c.drawText(textRenderer, title, tx + (tw - textRenderer.getWidth(title)) / 2, iy + is + 6, titleColor, false);
        } else {
            c.drawItem(sec.icon, tx + 14, ty + (th - 16) / 2);
            c.drawText(textRenderer, Theme428.ellipsize(textRenderer, sec.title, tw - 40), tx + 34, ty + (th - 7) / 2, titleColor, false);
        }
        if (i < 10) c.drawText(textRenderer, String.valueOf((i + 1) % 10), tx + 4, ty + 4, Theme428.TEXT_MUTED, false);

        // Insignias: lo que tiene datos se cuenta, lo que trabaja lleva un punto.
        String badge = null;
        String badgeDesc = null;
        switch (sec.id) {
            case "waypoints" -> {
                int n = s.waypointList != null ? s.waypointList.size() : 0;
                if (n > 0) { badge = String.valueOf(n); badgeDesc = n + (n == 1 ? " waypoint guardado" : " waypoints guardados"); }
            }
            case "projects" -> {
                int n = MaterialsHudOverlay.claimedCount();
                if (n > 0) { badge = String.valueOf(n); badgeDesc = n + (n == 1 ? " material reclamado" : " materiales reclamados"); }
            }
            case "perimeters" -> {
                HudSnapshot hud = PerimeterHudOverlay.current();
                if (hud != null && hud.scanning) {
                    c.fill(tx + tw - 8, ty + 4, tx + tw - 4, ty + 8, SCAN_DOT);
                    badgeDesc = "escaneando " + (hud.totalChunks > 0 ? hud.scannedChunks * 100 / hud.totalChunks + "%" : "");
                }
            }
            default -> { }
        }
        if (badge != null) {
            int bw = textRenderer.getWidth(badge) + 10;
            Theme428.drawBadge(c, textRenderer, tx + tw - bw - 3, ty + 3, badge, Theme428.CARD_SELECTED, Theme428.TEXT_PRIMARY);
        }
        if (hover) hoverDesc = sec.title + ": " + sec.desc + (badgeDesc != null ? "  ·  " + badgeDesc : "");
        tiles.add(new Tile(i, tx, ty, tw, th));
        hits.add(new Hit(tx, ty, tw, th, () -> openSection(sec)));
    }

    private void renderQuick(DrawContext c, DockState s, int x, int py, int w, int mx, int my) {
        boolean showDims = s.dimension && (client.player.isCreative() || client.player.isSpectator());
        boolean csOn = s.cameraMode != null && !"off".equals(s.cameraMode);
        boolean cbOn = s.carefulBreak;
        label(c, "RÁPIDO", x, py - 11);
        int qx = x;
        if (showDims) {
            String current = client.player.getWorld().getRegistryKey().getValue().toString();
            String[][] dims = {{"Overworld", "minecraft:overworld", "overworld"}, {"Nether", "minecraft:the_nether", "nether"}, {"End", "minecraft:the_end", "end"}};
            for (String[] d : dims) {
                int bw = textRenderer.getWidth(d[0]) + 12;
                boolean here = d[1].equals(current);
                button(c, qx, py, bw, 16, d[0], here, mx, my, here ? null : () -> command(d[2], true));
                if (over(qx, py, bw, 16, mx, my)) hoverDesc = here ? "Ya estás en " + d[0] : "Ir a " + d[0];
                qx += bw + 3;
            }
            qx += 6;
        }
        if (csOn || s.isOp) {
            boolean on = csOn && client.player.isSpectator();
            String text = on ? "Cámara (/cs): on" : "Cámara (/cs)";
            int bw = textRenderer.getWidth(text) + 12;
            button(c, qx, py, bw, 16, text, on, mx, my, () -> {
                if (!csOn) command("carpet cameraMode on", false);
                command("cs", true);
            });
            if (over(qx, py, bw, 16, mx, my)) {
                hoverDesc = csOn ? "Alterna el modo cámara (espectador) y vuelve a tu posición"
                    : "Activa /cs en el servidor (cameraMode on) y entra en modo cámara";
            }
            qx += bw + 9;
        }
        if (!cbOn && !s.isOp) return;

        // Careful break: interruptor on/off y, encendido, el modo (sneak / always).
        String mode = cbOn && s.carefulBreakMode != null ? s.carefulBreakMode : "off";
        boolean on = cbOn && !"off".equals(mode);
        if (on) lastCarefulMode = mode;
        String text = "Careful break";
        int tw = textRenderer.getWidth(text);
        int modeW = on ? textRenderer.getWidth("always") + 12 : 0;
        int total = tw + 6 + 20 + (on ? 4 + modeW : 0);
        if (qx + total > x + w) return;
        int swX = qx + tw + 6;
        boolean hover = over(qx, py, tw + 26, 16, mx, my);
        c.drawText(textRenderer, text, qx, py + 4, hover || on ? Theme428.TEXT_PRIMARY : Theme428.TEXT_SECONDARY, false);
        Theme428.drawCard(c, swX, py + 3, 20, 10, on ? Theme428.CARD_SELECTED : Theme428.INPUT_BG,
            on ? Theme428.TEXT_PRIMARY : hover ? Theme428.BORDER_BRIGHT : Theme428.INPUT_BORDER);
        int knobX = on ? swX + 11 : swX + 2;
        c.fill(knobX, py + 5, knobX + 7, py + 11, on ? Theme428.TEXT_PRIMARY : Theme428.TEXT_SECONDARY);
        Runnable toggle;
        if (!cbOn) {
            toggle = () -> {
                command("carpet carefulBreak true", false);
                command("carefulbreak sneak", false);
                s.carefulBreak = true;
                s.carefulBreakMode = "sneak";
                requestState();
            };
            if (hover) hoverDesc = "Activa Careful break en el servidor y lo pone en modo sneak";
        } else if (on) {
            toggle = () -> {
                s.carefulBreakMode = "off";
                command("carefulbreak off", false);
            };
            if (hover) hoverDesc = "Los bloques rotos van directos al inventario  ·  clic: apagar";
        } else {
            String back = lastCarefulMode;
            toggle = () -> {
                s.carefulBreakMode = back;
                command("carefulbreak " + back, false);
            };
            if (hover) hoverDesc = "Los bloques rotos van directos al inventario  ·  clic: encender en modo " + back;
        }
        hits.add(new Hit(qx, py, tw + 26, 16, toggle));
        if (on) {
            int mxX = swX + 24;
            String next = "sneak".equals(mode) ? "always" : "sneak";
            button(c, mxX, py, modeW, 16, mode + " ▾", false, mx, my, () -> {
                s.carefulBreakMode = next;
                command("carefulbreak " + next, false);
            });
            if (over(mxX, py, modeW, 16, mx, my)) {
                hoverDesc = ("sneak".equals(mode) ? "Solo agachado" : "Siempre") + "  ·  clic: pasar a " + next;
            }
        }
    }

    private record Resume(ItemStack icon, String title, String detail, Runnable action, String desc) {}

    private void renderSide(DrawContext c, DockState s, int x, int y, int w, int h, int mx, int my) {
        int bottom = y + h;
        int py = renderContinue(c, x, y, w, mx, my);

        // Tareas del servidor
        List<String> tasks = s.tasks != null ? s.tasks : List.of();
        if (s.joinMotd || !tasks.isEmpty()) {
            c.fill(x, py, x + w, py + 1, Theme428.BORDER_SUBTLE);
            py += 7;
            label(c, "TAREAS", x, py);
            if (s.isOp) {
                link(c, "Editar", x + w, py, mx, my,
                    () -> client.setScreen(new MotdTasksScreen(this, DockOverlay428.cachedTasks(), true)));
            }
            py += 13;
            if (tasks.isEmpty()) {
                c.drawText(textRenderer, "Sin tareas", x, py, Theme428.TEXT_MUTED, false);
                py += 10;
            }
            int taskLimit = Math.min(bottom - 40, py + 5 * 10);
            outer:
            for (int i = 0; i < tasks.size(); i++) {
                for (OrderedText line : textRenderer.wrapLines(Text.literal("· ").append(MotdMarkup.parse(tasks.get(i))), w)) {
                    if (py + 10 > taskLimit) break outer;
                    c.drawText(textRenderer, line, x, py, Theme428.TEXT_PRIMARY, false);
                    py += 10;
                }
            }
            py += 6;
        }

        // Notas personales
        if ((!s.todoList && !s.isOp) || bottom - py < 30) return;
        c.fill(x, py, x + w, py + 1, Theme428.BORDER_SUBTLE);
        py += 7;
        label(c, "MIS NOTAS", x, py);
        link(c, "+ Nota", x + w, py, mx, my, () -> openNoteInput(s));
        if (over(x + w - textRenderer.getWidth("+ Nota") - 2, py - 2, textRenderer.getWidth("+ Nota") + 4, 12, mx, my)) {
            hoverDesc = "Añadir una nota personal  ·  atajo N";
        }
        py += 13;
        List<String> todos = s.todos != null ? s.todos : List.of();
        if (todos.isEmpty()) {
            c.drawText(textRenderer, "Sin notas", x, py, Theme428.TEXT_MUTED, false);
            return;
        }
        for (int i = 0; i < todos.size(); i++) {
            List<OrderedText> wrapped = textRenderer.wrapLines(Text.literal(todos.get(i)), w - 12);
            if (py + wrapped.size() * 10 > bottom) {
                c.drawText(textRenderer, "+" + (todos.size() - i) + " más", x, Math.min(py, bottom - 9), Theme428.TEXT_MUTED, false);
                break;
            }
            int idx = i;
            int dx = x + w - 8;
            boolean hover = over(dx - 1, py - 1, 10, 10, mx, my);
            c.drawText(textRenderer, "×", dx, py, hover ? Theme428.TEXT_PRIMARY : Theme428.TEXT_MUTED, false);
            if (hover) hoverDesc = "Borrar esta nota";
            hits.add(new Hit(dx - 1, py - 1, 10, 10, () -> {
                if (ClientPlayNetworking.canSend(TodoActionPayload.ID)) {
                    ClientPlayNetworking.send(new TodoActionPayload("delete", idx, ""));
                }
            }));
            for (OrderedText line : wrapped) {
                c.drawText(textRenderer, line, x, py, Theme428.TEXT_PRIMARY, false);
                py += 10;
            }
            py += 2;
        }
    }

    /** Bloque "Continuar": último apartado abierto y lo que el jugador tiene en marcha. Devuelve la y siguiente. */
    private int renderContinue(DrawContext c, int x, int y, int w, int mx, int my) {
        label(c, "CONTINUAR", x, y);
        int cy = y + 12;
        List<Resume> items = new ArrayList<>();
        Section last = lastSectionId != null ? section(lastSectionId) : null;
        if (last != null) {
            items.add(new Resume(last.icon, last.title, "Último apartado abierto", () -> openSection(last),
                "Volver a " + last.title));
        }
        Section projects = section("projects");
        if (projects != null && MaterialsHudOverlay.claimedCount() > 0) {
            int n = MaterialsHudOverlay.claimedCount();
            items.add(new Resume(new ItemStack(Items.CHEST), "Mis materiales",
                n + (n == 1 ? " ítem" : " ítems") + " · faltan " + MaterialsHudOverlay.claimedMissing(),
                () -> openSection(projects), "Materiales que has reclamado en Proyectos"));
        }
        Section perims = section("perimeters");
        HudSnapshot hud = PerimeterHudOverlay.current();
        if (perims != null && hud != null && hud.name != null) {
            String detail = hud.scanning && hud.totalChunks > 0
                ? "Escaneando " + (hud.scannedChunks * 100 / hud.totalChunks) + "%"
                : hud.totalClusters + " grupos · " + hud.totalMatchedBlocks + " bloques";
            items.add(new Resume(new ItemStack(Items.TNT), hud.name, detail, () -> openSection(perims),
                "Perímetro activo en el HUD"));
        }
        if (items.isEmpty()) {
            c.drawText(textRenderer, Theme428.ellipsize(textRenderer, "Nada en marcha todavía", w), x, cy, Theme428.TEXT_MUTED, false);
            return cy + 16;
        }
        int ch = 26;
        for (Resume r : items) {
            boolean hover = over(x, cy, w, ch, mx, my);
            Theme428.drawCard(c, x, cy, w, ch, hover ? Theme428.CARD_HOVER : Theme428.CARD_ALT_BG,
                hover ? Theme428.BORDER_BRIGHT : Theme428.BORDER_SUBTLE);
            c.drawItem(r.icon, x + 5, cy + 5);
            int tw = w - 30;
            c.drawText(textRenderer, Theme428.ellipsize(textRenderer, r.title, tw), x + 25, cy + 4, Theme428.TEXT_PRIMARY, false);
            c.drawText(textRenderer, Theme428.ellipsize(textRenderer, r.detail, tw), x + 25, cy + 14, Theme428.TEXT_SECONDARY, false);
            if (hover) hoverDesc = r.desc;
            hits.add(new Hit(x, cy, w, ch, r.action));
            cy += ch + 4;
        }
        return cy + 4;
    }

    /** Pie: descripción de lo que señala el ratón o, en reposo, quién está en línea y los atajos. */
    private void renderFooter(DrawContext c, int bodyBottom) {
        Theme428.drawFooter(c, panelX, bodyBottom, panelW, panelY + panelH);
        int ty = bodyBottom + 7;
        int left = panelX + 12;
        if (hoverDesc != null) {
            c.drawText(textRenderer, Theme428.ellipsize(textRenderer, hoverDesc, panelW - 24), left, ty, Theme428.TEXT_SECONDARY, false);
            return;
        }
        if (selected >= 0 && selected < visible.size()) {
            Section sec = visible.get(selected);
            c.drawText(textRenderer, Theme428.ellipsize(textRenderer, sec.title + ": " + sec.desc + "  ·  Enter abrir", panelW - 24),
                left, ty, Theme428.TEXT_SECONDARY, false);
            return;
        }
        String hint = menuKeyName() + " cierra · 1-9 abre · / busca · N nota";
        int hintX = panelX + panelW - 12 - textRenderer.getWidth(hint);
        c.drawText(textRenderer, hint, hintX, ty, Theme428.TEXT_MUTED, false);

        // Jugadores en línea en una sola línea: cabeza + nombre mientras quepan.
        int limit = hintX - 12;
        List<PlayerListEntry> players = onlinePlayers();
        int px = left;
        for (int i = 0; i < players.size(); i++) {
            PlayerListEntry e = players.get(i);
            String name = e.getProfile().getName();
            int need = 12 + textRenderer.getWidth(name) + 8;
            String more = "+" + (players.size() - i) + " más";
            boolean lastOne = i == players.size() - 1;
            if (px + need > limit - (lastOne ? 0 : textRenderer.getWidth(more) + 4)) {
                if (px + textRenderer.getWidth(more) <= limit) c.drawText(textRenderer, more, px, ty, Theme428.TEXT_MUTED, false);
                break;
            }
            PlayerSkinDrawer.draw(c, e.getSkinTextures(), px, ty - 1, 8);
            c.drawText(textRenderer, name, px + 11, ty, Theme428.TEXT_SECONDARY, false);
            px += need;
        }
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button == 0) {
            for (Hit hit : List.copyOf(hits)) {
                if (hit.contains(mx, my)) {
                    hit.action.run();
                    return true;
                }
            }
        }
        if (!(mx >= searchX && mx < searchX + searchW && my >= searchY && my < searchY + SEARCH_H)) setFocused(null);
        return super.mouseClicked(mx, my, button);
    }

    /** Flechas: izquierda/derecha recorren en orden; arriba/abajo saltan al apartado más cercano de otra fila. */
    private void moveSelection(int dx, int dy) {
        if (visible.isEmpty()) return;
        if (selected < 0) {
            selected = 0;
            return;
        }
        if (dx != 0) {
            selected = Math.floorMod(selected + dx, visible.size());
            return;
        }
        Tile cur = null;
        for (Tile t : tiles) if (t.index == selected) cur = t;
        if (cur == null) {
            selected = Math.floorMod(selected + dy, visible.size());
            return;
        }
        Tile best = null;
        long bestScore = Long.MAX_VALUE;
        for (Tile t : tiles) {
            int vy = t.cy() - cur.cy();
            if (dy > 0 ? vy <= 0 : vy >= 0) continue;
            long score = (long) Math.abs(vy) * 1000 + Math.abs(t.cx() - cur.cx());
            if (score < bestScore) {
                bestScore = score;
                best = t;
            }
        }
        if (best != null) selected = best.index;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        boolean typing = searchFocused();
        if (ScreenKeybinds.menuKey != null && ScreenKeybinds.menuKey.matchesKey(keyCode, scanCode)
            && (!typing || keyCode == GLFW.GLFW_KEY_TAB)) {
            close();
            return true;
        }
        if (typing) {
            switch (keyCode) {
                case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> {
                    if (!visible.isEmpty()) openSection(visible.get(Math.max(0, selected)));
                    return true;
                }
                case GLFW.GLFW_KEY_ESCAPE -> {
                    if (!search.getText().isEmpty()) search.setText("");
                    else setFocused(null);
                    return true;
                }
                case GLFW.GLFW_KEY_DOWN -> { moveSelection(1, 0); return true; }
                case GLFW.GLFW_KEY_UP -> { moveSelection(-1, 0); return true; }
                default -> { return super.keyPressed(keyCode, scanCode, modifiers); }
            }
        }
        switch (keyCode) {
            case GLFW.GLFW_KEY_RIGHT -> { moveSelection(1, 0); return true; }
            case GLFW.GLFW_KEY_LEFT -> { moveSelection(-1, 0); return true; }
            case GLFW.GLFW_KEY_DOWN -> { moveSelection(0, 1); return true; }
            case GLFW.GLFW_KEY_UP -> { moveSelection(0, -1); return true; }
            case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER, GLFW.GLFW_KEY_SPACE -> {
                if (selected >= 0 && selected < visible.size()) openSection(visible.get(selected));
                else moveSelection(0, 0);
                return true;
            }
            default -> { }
        }
        // Atajos 1-9 y 0 (décimo). Con Shift no: en teclados españoles "/" es Shift+7.
        boolean plain = (modifiers & (GLFW.GLFW_MOD_SHIFT | GLFW.GLFW_MOD_CONTROL | GLFW.GLFW_MOD_ALT)) == 0;
        int idx = keyCode == GLFW.GLFW_KEY_0 ? 9 : keyCode - GLFW.GLFW_KEY_1;
        if (plain && idx >= 0 && idx < 10 && idx < visible.size()) {
            selected = idx;
            openSection(visible.get(idx));
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean charTyped(char chr, int modifiers) {
        if (!searchFocused()) {
            if (chr == '/') {
                setFocused(search);
                return true;
            }
            if (chr == 'n' || chr == 'N') {
                openNoteInput(DockOverlay428.state());
                return true;
            }
        }
        return super.charTyped(chr, modifiers);
    }
}
