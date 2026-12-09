package smp.carpet428.client;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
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
import smp.carpet428.motd.MotdMarkup;
import smp.carpet428.network.PerimeterNetworking.HudSnapshot;
import smp.carpet428.network.ScreenOpenNetworking.DockState;
import smp.carpet428.network.ScreenOpenRequestPayload;
import smp.carpet428.network.TodoActionPayload;

/** Menú de 428: ventana centrada que se abre con el logo (inventario y pausa) o con su tecla propia. */
public final class Menu428Screen extends UiScreen {
    private static final Identifier LOGO = Carpet428.id("textures/gui/carpet428_logo.png");
    private static final String[] SERVERS = {"SMP", "CMP", "MMP"};
    private static final int HEADER_H = 44;
    private static final int FOOTER_H = 20;
    private static final int SIDE_W = 180;
    private static final int GAP = 5;

    // ---- Volver al menú (Esc y botón "← Menú") ----
    /** Menú al que vuelve la pantalla del mod abierta desde él. */
    private static @Nullable Menu428Screen returnTo;
    /** Pantalla abierta directamente desde el menú: es la que lleva el botón "← Menú" en la cabecera. */
    private static @Nullable Screen menuChild;
    /** true mientras se procesa una pulsación de Esc. */
    private static boolean escActive;
    /** Último apartado abierto en esta sesión, para el bloque "Continuar". */
    private static @Nullable String lastSectionId;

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
                || (current != null && current == menuChild && next.getClass() == current.getClass()))) {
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

    /** rule: regla de Carpet que hay que activar al abrirlo (null si ya está activa). */
    private record Section(String title, String desc, String id, ItemStack icon, @Nullable String rule) {}

    private record Hit(int x, int y, int w, int h, Runnable action) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    private final @Nullable Screen parent;
    /** Zonas clicables del último frame: el layout se calcula solo en render. */
    private final List<Hit> hits = new ArrayList<>();
    private List<Section> sections = List.of();
    private String hoverDesc = null;
    /** Apartado elegido con el teclado (-1: ninguno). */
    private int selected = -1;
    private int cols = 5;

    public Menu428Screen(@Nullable Screen parent) {
        super(Text.literal("Menú 428"));
        this.parent = parent;
    }

    @Override
    protected void init() {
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
        add(out, s, s.guide, "commandGuide", "Guías", "Guías del servidor", "guide", Items.BOOKSHELF);
        add(out, s, s.projects, "commandProjects", "Proyectos", "Planos, materiales y subregiones", "projects", Items.SHULKER_BOX);
        add(out, s, s.perimeters, "commandPerimeters", "Perímetros", "Zonas, paleta de bloques y guías 3D", "perimeters", Items.TNT);
        add(out, s, s.exploration, "explorationManager", "Mapa", "Zonas de generación del mundo", "exploration", Items.FILLED_MAP);
        add(out, s, s.waypoints, "commandWaypoints", "Waypoints", "Puntos guardados del servidor", "waypoints", Items.RECOVERY_COMPASS);
        add(out, s, s.finder, "commandFinder", "Buscar", "Encontrar y contar ítems en los almacenes", "finder", Items.SPYGLASS);
        add(out, s, s.actions, "commandActions", "Acciones", "Automatizar comandos del servidor", "actions", Items.COMPARATOR);
        if (s.isOp) add(out, s, s.viewInv, "commandViewInventory", "Inventarios", "Ver y editar inventarios de jugadores y bots", "inventories", Items.ENDER_CHEST);
        if (s.isOp) add(out, s, s.stats, "commandStats", "Stats", "Jugadores, bots y estadísticas", "stats", Items.WRITABLE_BOOK);
        if (s.isOp) out.add(new Section("Rules", "Reglas de Carpet, 428 y Aeternum", "rules", new ItemStack(Items.COMMAND_BLOCK), null));
        return out;
    }

    private static void add(List<Section> out, DockState s, boolean on, String rule, String title, String desc, String id, net.minecraft.item.Item icon) {
        if (on) out.add(new Section(title, desc, id, new ItemStack(icon), null));
        else if (s.isOp) out.add(new Section(title, desc + "  ·  se activará la regla " + rule, id, new ItemStack(icon), rule));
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
        else ClientPlayNetworking.send(new ScreenOpenRequestPayload(section.id));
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

    @Override
    public void render(DrawContext c, int mx, int my, float delta) {
        super.render(c, mx, my, delta);
        hits.clear();
        hoverDesc = null;
        if (client == null || client.player == null) return;
        DockState s = DockOverlay428.state();
        sections = buildSections(s);
        if (selected >= sections.size()) selected = sections.size() - 1;

        computePanel(Math.min(640, (int) (width * 0.75)), Math.min(420, (int) (height * 0.78)));
        Theme428.drawPanel(c, panelX, panelY, panelW, panelH);
        renderHeader(c, s, mx, my);

        int bodyTop = panelY + HEADER_H;
        int bodyBottom = panelY + panelH - FOOTER_H;
        int sideX = panelX + panelW - SIDE_W;
        c.fill(sideX, bodyTop, panelX + panelW - 1, bodyBottom, Theme428.SIDEBAR_BG);
        c.fill(sideX, bodyTop, sideX + 1, bodyBottom, Theme428.BORDER_SUBTLE);

        renderMain(c, s, panelX + 12, bodyTop + 10, sideX - panelX - 24, bodyBottom - bodyTop - 20, mx, my);
        renderSide(c, s, sideX + 10, bodyTop + 10, SIDE_W - 20, bodyBottom - bodyTop - 18, mx, my);

        Theme428.drawFooter(c, panelX, bodyBottom, panelW, panelY + panelH);
        String hint;
        int hintColor = Theme428.TEXT_SECONDARY;
        if (hoverDesc != null) {
            hint = hoverDesc;
        } else if (selected >= 0 && selected < sections.size()) {
            Section sec = sections.get(selected);
            hint = sec.title + ": " + sec.desc + "  ·  Enter abrir";
        } else {
            hint = "Flechas elegir  ·  Enter abrir  ·  1-9 atajo  ·  Esc volver";
            hintColor = Theme428.TEXT_MUTED;
        }
        c.drawText(textRenderer, Theme428.ellipsize(textRenderer, hint, panelW - 24), panelX + 12, bodyBottom + 7, hintColor, false);
    }

    private void renderHeader(DrawContext c, DockState s, int mx, int my) {
        Theme428.drawHeader(c, panelX, panelY, panelW, HEADER_H);
        c.drawTexture(RenderPipelines.GUI_TEXTURED, LOGO, panelX + 10, panelY + 10, 0f, 0f, 24, 24, 24, 24);
        c.drawTextWithShadow(textRenderer, "428", panelX + 42, panelY + 11, Theme428.TEXT_PRIMARY);
        String sub = s.activeTime != null && !s.activeTime.isEmpty() ? s.activeTime : "Menú del servidor";
        c.drawText(textRenderer, sub, panelX + 42, panelY + 24, Theme428.TEXT_SECONDARY, false);
        int leftEnd = panelX + 42 + Math.max(textRenderer.getWidth("428"), textRenderer.getWidth(sub)) + 14;

        drawCloseButton(c, mx, my);
        hits.add(new Hit(panelX + panelW - 28, panelY + 10, 20, 20, this::close));

        int rx = panelX + panelW - 36;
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

    private void renderMain(DrawContext c, DockState s, int x, int y, int w, int h, int mx, int my) {
        boolean quick = hasQuickRow(s);
        int continueH = 23 + 34;
        int quickH = quick ? 39 : 0;
        int py = y;
        label(c, "APARTADOS", x, py);
        py += 12;

        if (sections.isEmpty()) {
            c.drawText(textRenderer, "No hay apartados activos en este servidor.", x, py + 4, Theme428.TEXT_SECONDARY, false);
            py += 20;
        } else {
            cols = w >= 400 ? 5 : 4;
            int tileW = (w - (cols - 1) * GAP) / cols;
            int rows = (sections.size() + cols - 1) / cols;
            int slots = Math.max(rows, 2);
            int tileH = Math.max(44, Math.min(84, (h - 12 - continueH - quickH - 12 - (slots - 1) * GAP) / slots));
            for (int i = 0; i < sections.size(); i++) {
                Section sec = sections.get(i);
                int tx = x + (i % cols) * (tileW + GAP);
                int ty = py + (i / cols) * (tileH + GAP);
                boolean hover = over(tx, ty, tileW, tileH, mx, my);
                boolean sel = i == selected;
                boolean lit = hover || sel;
                Theme428.drawCard(c, tx, ty, tileW, tileH, lit ? Theme428.CARD_HOVER : Theme428.CARD_BG,
                    lit ? Theme428.TEXT_PRIMARY : Theme428.BORDER_SUBTLE);
                if (sel) c.fill(tx + 1, ty + tileH - 3, tx + tileW - 1, ty + tileH - 1, Theme428.TEXT_PRIMARY);
                c.drawItem(sec.icon, tx + (tileW - 16) / 2, ty + tileH / 2 - 15);
                String title = Theme428.ellipsize(textRenderer, sec.title, tileW - 6);
                c.drawText(textRenderer, title, tx + (tileW - textRenderer.getWidth(title)) / 2, ty + tileH / 2 + 7,
                    lit ? Theme428.TEXT_PRIMARY : Theme428.TEXT_SECONDARY, false);
                if (i < 9) c.drawText(textRenderer, String.valueOf(i + 1), tx + 4, ty + 4, Theme428.TEXT_MUTED, false);
                if (hover) hoverDesc = sec.title + ": " + sec.desc;
                hits.add(new Hit(tx, ty, tileW, tileH, () -> openSection(sec)));
            }
            py += rows * (tileH + GAP) - GAP;
        }

        renderContinue(c, x, py + 12, w, mx, my);
        if (quick) renderQuick(c, s, x, y + h - 27, w, mx, my);
    }

    private record Resume(ItemStack icon, String title, String detail, Runnable action, String desc) {}

    /** Bloque "Continuar": último apartado abierto y lo que el jugador tiene en marcha (materiales, perímetro). */
    private void renderContinue(DrawContext c, int x, int y, int w, int mx, int my) {
        label(c, "CONTINUAR", x, y);
        int cy = y + 11;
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
            Theme428.drawCard(c, x, cy, w, 34, Theme428.CARD_ALT_BG, Theme428.BORDER_SUBTLE);
            c.drawText(textRenderer, Theme428.ellipsize(textRenderer, "Lo que abras o tengas en marcha aparecerá aquí para volver de un clic.", w - 16),
                x + 8, cy + 13, Theme428.TEXT_MUTED, false);
            return;
        }
        int cw = (w - (items.size() - 1) * GAP) / items.size();
        for (int i = 0; i < items.size(); i++) {
            Resume r = items.get(i);
            int cx = x + i * (cw + GAP);
            boolean hover = over(cx, cy, cw, 34, mx, my);
            Theme428.drawCard(c, cx, cy, cw, 34, hover ? Theme428.CARD_HOVER : Theme428.CARD_ALT_BG,
                hover ? Theme428.BORDER_BRIGHT : Theme428.BORDER_SUBTLE);
            c.drawItem(r.icon, cx + 8, cy + 9);
            int tw = cw - 36;
            c.drawText(textRenderer, Theme428.ellipsize(textRenderer, r.title, tw), cx + 30, cy + 7,
                hover ? Theme428.TEXT_PRIMARY : Theme428.TEXT_PRIMARY, false);
            c.drawText(textRenderer, Theme428.ellipsize(textRenderer, r.detail, tw), cx + 30, cy + 19, Theme428.TEXT_SECONDARY, false);
            if (hover) hoverDesc = r.desc;
            hits.add(new Hit(cx, cy, cw, 34, r.action));
        }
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
            qx += bw + 3;
        }
        if (!cbOn && s.isOp) {
            String text = "Careful break: off";
            int bw = textRenderer.getWidth(text) + 12;
            if (qx + bw <= x + w) {
                button(c, qx, py, bw, 16, text, false, mx, my, () -> {
                    command("carpet carefulBreak true", false);
                    command("carefulbreak sneak", false);
                    s.carefulBreak = true;
                    s.carefulBreakMode = "sneak";
                    requestState();
                });
                if (over(qx, py, bw, 16, mx, my)) hoverDesc = "Activa Careful break en el servidor y lo pone en modo sneak";
            }
        } else if (cbOn) {
            String mode = s.carefulBreakMode == null ? "off" : s.carefulBreakMode;
            String next = switch (mode) {
                case "off" -> "sneak";
                case "sneak" -> "always";
                default -> "off";
            };
            String text = "Careful break: " + mode;
            int bw = textRenderer.getWidth(text) + 12;
            if (qx + bw <= x + w) {
                button(c, qx, py, bw, 16, text, !"off".equals(mode), mx, my, () -> {
                    s.carefulBreakMode = next;
                    command("carefulbreak " + next, false);
                });
                if (over(qx, py, bw, 16, mx, my)) hoverDesc = "Los bloques rotos van directos al inventario  ·  clic: pasar a " + next;
            }
        }
    }

    private void renderSide(DrawContext c, DockState s, int x, int y, int w, int h, int mx, int my) {
        int bottom = y + h;
        int py = y;

        // Jugadores
        Collection<PlayerListEntry> entries = client.getNetworkHandler() != null ? client.getNetworkHandler().getPlayerList() : List.of();
        List<PlayerListEntry> players = new ArrayList<>(entries);
        players.sort(Comparator.comparing(e -> e.getProfile().getName().toLowerCase()));
        label(c, "JUGADORES", x, py);
        String count = String.valueOf(players.size());
        c.drawText(textRenderer, count, x + w - textRenderer.getWidth(count), py, Theme428.TEXT_MUTED, false);
        py += 13;
        int maxRows = 8;
        int shown = players.size() > maxRows ? maxRows - 1 : players.size();
        for (int i = 0; i < shown; i++) {
            PlayerListEntry e = players.get(i);
            PlayerSkinDrawer.draw(c, e.getSkinTextures(), x, py, 8);
            c.drawText(textRenderer, Theme428.ellipsize(textRenderer, e.getProfile().getName(), w - 12), x + 12, py, Theme428.TEXT_PRIMARY, false);
            py += 11;
        }
        if (players.size() > shown) {
            c.drawText(textRenderer, "+" + (players.size() - shown) + " más", x + 12, py, Theme428.TEXT_MUTED, false);
            py += 11;
        }
        py += 6;

        // Tareas del servidor
        List<String> tasks = s.tasks != null ? s.tasks : List.of();
        if (s.joinMotd || !tasks.isEmpty()) {
            c.fill(x, py, x + w, py + 1, Theme428.BORDER_SUBTLE);
            py += 7;
            label(c, "TAREAS", x, py);
            if (s.isOp) {
                String edit = "Editar";
                int ew = textRenderer.getWidth(edit);
                boolean hover = over(x + w - ew - 2, py - 2, ew + 4, 12, mx, my);
                c.drawText(textRenderer, edit, x + w - ew, py, hover ? Theme428.TEXT_PRIMARY : Theme428.TEXT_SECONDARY, false);
                hits.add(new Hit(x + w - ew - 2, py - 2, ew + 4, 12,
                    () -> client.setScreen(new MotdTasksScreen(this, DockOverlay428.cachedTasks(), true))));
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
        String add = "+ Nota";
        int aw = textRenderer.getWidth(add);
        boolean addHover = over(x + w - aw - 2, py - 2, aw + 4, 12, mx, my);
        c.drawText(textRenderer, add, x + w - aw, py, addHover ? Theme428.TEXT_PRIMARY : Theme428.TEXT_SECONDARY, false);
        hits.add(new Hit(x + w - aw - 2, py - 2, aw + 4, 12, () -> {
            if (!s.todoList) {
                command("carpet todoList true", false);
                s.todoList = true;
                requestState();
            }
            client.setScreen(new TodoQuickInputScreen());
        }));
        py += 13;
        List<String> todos = s.todos != null ? s.todos : List.of();
        if (todos.isEmpty()) {
            c.drawText(textRenderer, "Sin notas", x, py, Theme428.TEXT_MUTED, false);
            return;
        }
        for (int i = 0; i < todos.size(); i++) {
            List<OrderedText> wrapped = textRenderer.wrapLines(Text.literal(todos.get(i)), w - 12);
            if (py + wrapped.size() * 10 > bottom) break;
            int idx = i;
            int dx = x + w - 8;
            boolean hover = over(dx - 1, py - 1, 10, 10, mx, my);
            c.drawText(textRenderer, "×", dx, py, hover ? Theme428.TEXT_PRIMARY : Theme428.TEXT_MUTED, false);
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
        return super.mouseClicked(mx, my, button);
    }

    private void moveSelection(int delta) {
        if (sections.isEmpty()) return;
        if (selected < 0) {
            selected = 0;
            return;
        }
        int next = selected + delta;
        if (delta == 1 || delta == -1) {
            selected = Math.floorMod(next, sections.size());
        } else if (next >= 0 && next < sections.size()) {
            selected = next;
        } else if (delta > 0 && selected / cols < (sections.size() - 1) / cols) {
            selected = sections.size() - 1; // fila de abajo incompleta
        }
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (ScreenKeybinds.menuKey != null && ScreenKeybinds.menuKey.matchesKey(keyCode, scanCode)) {
            close();
            return true;
        }
        switch (keyCode) {
            case GLFW.GLFW_KEY_RIGHT -> { moveSelection(1); return true; }
            case GLFW.GLFW_KEY_LEFT -> { moveSelection(-1); return true; }
            case GLFW.GLFW_KEY_DOWN -> { moveSelection(cols); return true; }
            case GLFW.GLFW_KEY_UP -> { moveSelection(-cols); return true; }
            case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER, GLFW.GLFW_KEY_SPACE -> {
                if (selected >= 0 && selected < sections.size()) openSection(sections.get(selected));
                else moveSelection(0);
                return true;
            }
            default -> { }
        }
        int idx = keyCode - GLFW.GLFW_KEY_1;
        if (idx >= 0 && idx < 9 && idx < sections.size()) {
            selected = idx;
            openSection(sections.get(idx));
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }
}
