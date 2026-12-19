package smp.carpet428.client;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.Nullable;
import smp.carpet428.client.ui.Theme428;
import smp.carpet428.client.ui.UiScreen;
import smp.carpet428.network.ScreenOpenNetworking.DockState;

/**
 * Con qué tecla se abre el dock y qué le enseña a cada jugador: un interruptor por pieza, agrupados en tarjetas. Solo salen
 * las piezas que este jugador puede tener en este servidor (los apartados de OP, solo a los OP).
 */
public final class DockConfigScreen extends UiScreen {
    private static final int HEAD_H = 20;
    private static final int CARD_PAD = 6;
    private static final int CARD_GAP = 8;
    private static final int COL_GAP = 10;
    private static final int SW_W = 22;
    private static final int SW_H = 12;

    private record Option(String key, String label, String desc, ItemStack icon) {}

    private record Group(String title, List<Option> options) {}

    private record Hit(int x, int y, int w, int h, Runnable action) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    private final @Nullable Screen parent;
    private final List<Hit> hits = new ArrayList<>();
    private String hoverDesc;
    private int rowH = 20;
    /** Esperando la tecla nueva del dock. */
    private boolean capturing;
    private @Nullable Hit keyHit;

    public DockConfigScreen(@Nullable Screen parent) {
        super(Component.literal("Ajustes del dock"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        Menu428Screen.requestState();
    }

    @Override
    public void onClose() {
        if (minecraft != null) minecraft.gui.setScreen(parent);
    }

    private static List<Group> groups(DockState s) {
        List<Group> out = new ArrayList<>();
        List<Option> tiles = new ArrayList<>();
        if (s.quickDock) {
            for (DockOverlay428.Tile t : DockOverlay428.availableTiles()) {
                String desc = "menu".equals(t.id()) ? "Abre el menú 428 desde el dock (apagado por defecto)"
                    : t.group() == 2 ? "Apartado de OP" : "Apartado del menú 428";
                tiles.add(new Option("tile:" + t.id(), t.label(), desc, t.icon()));
            }
        }
        if (!tiles.isEmpty()) out.add(new Group("APARTADOS", tiles));

        List<Option> general = new ArrayList<>();
        if (s.joinMotd) general.add(new Option("header", "Cabecera", "Logo de 428 y tiempo activo del servidor", new ItemStack(Items.CLOCK)));
        general.add(new Option("servers", "Servidores", "Botones SMP, CMP y MMP de la fila rápida", new ItemStack(Items.ENDER_PEARL)));
        out.add(new Group("GENERAL", general));

        List<Option> quick = new ArrayList<>();
        if (s.dimension) quick.add(new Option("dims", "Dimensiones", "Overworld, Nether y End (en creativo o espectador)", new ItemStack(Items.GRASS_BLOCK)));
        if (s.cameraMode != null && !"off".equals(s.cameraMode)) quick.add(new Option("cs", "Cámara (/cs)", "Modo cámara", new ItemStack(Items.ENDER_EYE)));
        if (s.carefulBreak) quick.add(new Option("cb", "Rotura cuidadosa", "Interruptor de Careful break", new ItemStack(Items.DIAMOND_PICKAXE)));
        if (s.here) quick.add(new Option("here", "Brillar (/here)", "Brillas 20 segundos para que te encuentren", new ItemStack(Items.GLOWSTONE_DUST)));
        if (!quick.isEmpty()) out.add(new Group("FILA RÁPIDA", quick));

        List<Option> panels = new ArrayList<>();
        if (s.joinMotd) panels.add(new Option("tasks", "Tareas", "Tareas del servidor (MOTD)", new ItemStack(Items.WRITABLE_BOOK)));
        if (s.todoList) panels.add(new Option("notes", "Mis notas", "Notas personales", new ItemStack(Items.PAPER)));
        if (s.waypoints) panels.add(new Option("waypoints", "Waypoints fijados", "Los que fijas en la pantalla de Waypoints", new ItemStack(Items.LODESTONE)));
        if (!panels.isEmpty()) out.add(new Group("PANELES", panels));
        return out;
    }

    private int cardH(Group g) {
        return HEAD_H + g.options.size() * rowH + CARD_PAD;
    }

    private int columnH(List<Group> col) {
        int h = 0;
        for (Group g : col) h += cardH(g) + CARD_GAP;
        return Math.max(0, h - CARD_GAP);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor c) {
        int mx = c.mouseX();
        int my = c.mouseY();
        float delta = c.partialTicks();
        super.extractRenderState(c);
        hits.clear();
        hoverDesc = null;
        List<Group> groups = groups(DockOverlay428.state());

        // Dos columnas: los apartados a la izquierda y el resto a la derecha.
        List<Group> left = new ArrayList<>();
        List<Group> right = new ArrayList<>();
        for (Group g : groups) ("APARTADOS".equals(g.title) ? left : right).add(g);
        if (left.isEmpty() && right.size() > 1) left.add(right.remove(0));

        // Filas de 20 px; si la pantalla es baja, más apretadas.
        int chrome = 44 + 12 + 12 + 22;
        rowH = 20;
        while (rowH > 14 && chrome + Math.max(columnH(left), columnH(right)) > height - 16) rowH--;
        // Si ni con filas de 14 cabe, pasa grupos de la columna más alta a la otra mientras baje la altura:
        // así el pie no tapa (ni recibe los clics de) las últimas filas.
        while (chrome + Math.max(columnH(left), columnH(right)) > height - 16) {
            List<Group> tall = columnH(left) >= columnH(right) ? left : right;
            List<Group> other = tall == left ? right : left;
            if (tall.size() < 2) break;
            int before = Math.max(columnH(left), columnH(right));
            Group g = tall.remove(tall.size() - 1);
            other.add(g);
            if (Math.max(columnH(left), columnH(right)) >= before) {
                other.remove(other.size() - 1);
                tall.add(g);
                break;
            }
        }
        computePanel(500, chrome + Math.max(columnH(left), columnH(right)));
        int keyX = panelX + panelW - 36 - keyButtonW();
        drawWindowFrame(c, "Ajustes del dock", Theme428.ellipsize(font, "Elige qué quieres ver al mantener " + ScreenKeybinds.quickDockKeyName(), keyX - panelX - 84));
        drawKeyButton(c, keyX, panelY + 12, mx, my);
        drawCloseButton(c, mx, my);
        hits.add(new Hit(panelX + panelW - 28, panelY + 10, 20, 20, this::onClose));

        int top = panelY + 44 + 12;
        int colW = (panelW - 24 - COL_GAP) / 2;
        int x1 = panelX + 12;
        drawColumn(c, left, x1, top, colW, mx, my);
        drawColumn(c, right, x1 + colW + COL_GAP, top, colW, mx, my);

        // Pie: descripción de lo que hay bajo el ratón y «Mostrar todo».
        int footY = panelY + panelH - 22;
        Theme428.drawFooter(c, panelX, footY, panelW, panelY + panelH);
        String reset = "Mostrar todo";
        int rw = font.width(reset) + 12;
        int rx = panelX + panelW - 10 - rw;
        boolean overReset = mx >= rx && mx < rx + rw && my >= footY + 4 && my < footY + 18;
        Theme428.drawCard(c, rx, footY + 4, rw, 14, overReset ? Theme428.CARD_HOVER : Theme428.CARD_BG,
            overReset ? Theme428.TEXT_PRIMARY : Theme428.BORDER_SUBTLE);
        c.text(font, reset, rx + 6, footY + 7, overReset ? Theme428.TEXT_PRIMARY : Theme428.TEXT_SECONDARY, false);
        hits.add(new Hit(rx, footY + 4, rw, 14, DockConfig428::showAll));
        if (overReset) hoverDesc = "Enciende todas las piezas, también Menú 428";
        String text = hoverDesc != null ? hoverDesc : "Se guarda en tu cliente y vale para todos los servidores";
        c.text(font, Theme428.ellipsize(font, text, rx - panelX - 20), panelX + 12, footY + 7,
            hoverDesc != null ? Theme428.TEXT_SECONDARY : Theme428.TEXT_MUTED, false);
    }

    private String keyButtonText() {
        return capturing ? "Pulsa una tecla…" : "Tecla: " + ScreenKeybinds.quickDockKeyName();
    }

    private int keyButtonW() {
        return font.width(keyButtonText()) + 14;
    }

    /** Botón de la cabecera con la tecla del dock: clic para cambiarla, clic derecho para volver a la de por defecto. */
    private void drawKeyButton(GuiGraphicsExtractor c, int x, int y, int mx, int my) {
        int w = keyButtonW();
        keyHit = new Hit(x, y, w, 16, () -> capturing = true);
        hits.add(keyHit);
        boolean hover = keyHit.contains(mx, my);
        String conflict = ScreenKeybinds.dockKeyConflict();
        Theme428.drawCard(c, x, y, w, 16, hover || capturing ? Theme428.CARD_HOVER : Theme428.CARD_BG,
            hover || capturing ? Theme428.TEXT_PRIMARY : Theme428.BORDER_SUBTLE);
        c.text(font, keyButtonText(), x + 7, y + 4, hover || capturing ? Theme428.TEXT_PRIMARY : Theme428.TEXT_SECONDARY, false);
        if (capturing) hoverDesc = "Tecla, botón central o lateral del ratón  ·  Esc o clic: cancelar";
        else if (conflict != null) hoverDesc = "Ojo: esa tecla también la usa «" + conflict + "»";
        else if (hover) hoverDesc = "Clic: cambiar la tecla del dock"
            + (ScreenKeybinds.isDefaultDockKey() ? "" : "  ·  clic derecho: volver a la de por defecto");
    }

    private void drawColumn(GuiGraphicsExtractor c, List<Group> groups, int x, int y, int w, int mx, int my) {
        int py = y;
        for (Group g : groups) {
            int h = cardH(g);
            Theme428.drawCard(c, x, py, w, h, Theme428.CARD_ALT_BG, Theme428.BORDER_SUBTLE);

            // Cabecera: título, cuántas están encendidas y todas/ninguna.
            int on = 0;
            for (Option o : g.options) if (DockConfig428.shows(o.key)) on++;
            c.text(font, g.title, x + 8, py + 7, Theme428.TEXT_MUTED, false);
            String count = on + "/" + g.options.size();
            c.text(font, count, x + 14 + font.width(g.title), py + 7, Theme428.BORDER_BRIGHT, false);
            boolean all = on == g.options.size();
            String link = all ? "Ninguno" : "Todos";
            int lw = font.width(link);
            int lx = x + w - 8 - lw;
            boolean overLink = mx >= lx - 3 && mx < lx + lw + 3 && my >= py + 3 && my < py + 17;
            c.text(font, link, lx, py + 7, overLink ? Theme428.TEXT_PRIMARY : Theme428.TEXT_SECONDARY, false);
            if (overLink) hoverDesc = (all ? "Oculta" : "Muestra") + " todo lo de " + g.title.toLowerCase();
            hits.add(new Hit(lx - 3, py + 3, lw + 6, 14, () -> {
                for (Option o : g.options) DockConfig428.set(o.key, !all);
            }));
            c.fill(x + 6, py + HEAD_H - 2, x + w - 6, py + HEAD_H - 1, Theme428.BORDER_SUBTLE);

            // Teclas que tendrán los apartados encendidos en el dock (1-9 y 0 para el último).
            List<String> keys = new ArrayList<>();
            if ("APARTADOS".equals(g.title)) {
                List<Option> shown = new ArrayList<>();
                for (Option o : g.options) if (DockConfig428.shows(o.key)) shown.add(o);
                for (Option o : g.options) {
                    int i = shown.indexOf(o);
                    keys.add(i < 0 ? null : i < 9 ? String.valueOf(i + 1) : i == shown.size() - 1 ? "0" : null);
                }
            }

            int ry = py + HEAD_H;
            for (int i = 0; i < g.options.size(); i++) {
                drawRow(c, g.options.get(i), keys.isEmpty() ? null : keys.get(i), x + 3, ry, w - 6, mx, my);
                ry += rowH;
            }
            py += h + CARD_GAP;
        }
    }

    private void drawRow(GuiGraphicsExtractor c, Option o, @Nullable String key, int x, int y, int w, int mx, int my) {
        boolean on = DockConfig428.shows(o.key);
        int h = rowH;
        boolean hover = mx >= x && mx < x + w && my >= y && my < y + h;
        if (hover) c.fill(x, y, x + w, y + h, Theme428.CARD_HOVER);

        c.item(o.icon, x + 4, y + (h - 16) / 2);
        int textY = y + (h - 8) / 2 + 1;
        int textColor = on ? (hover ? Theme428.TEXT_PRIMARY : Theme428.TEXT_SECONDARY) : Theme428.TEXT_MUTED;
        int swX = x + w - SW_W - 5;
        int labelMax = swX - (x + 24) - (key != null ? 18 : 4);
        c.text(font, Theme428.ellipsize(font, o.label, labelMax), x + 24, textY, textColor, false);

        // Tecla que tendrá en el dock, como en las fichas.
        if (key != null) {
            int kx = swX - 15;
            int ky = y + (h - 11) / 2;
            Theme428.drawCard(c, kx, ky, 10, 11, Theme428.INPUT_BG, Theme428.BORDER_SUBTLE);
            c.text(font, key, kx + (10 - font.width(key)) / 2 + 1, ky + 2, Theme428.TEXT_MUTED, false);
        }

        drawSwitch(c, swX, y + (h - SW_H) / 2, on, hover);
        if (hover) hoverDesc = o.desc + "  ·  clic: " + (on ? "ocultar" : "mostrar");
        hits.add(new Hit(x, y, w, h, () -> DockConfig428.toggle(o.key)));
    }

    /** Interruptor de esquinas recortadas: encendido claro con bola oscura a la derecha; apagado hueco con bola gris. */
    private static void drawSwitch(GuiGraphicsExtractor c, int x, int y, boolean on, boolean hover) {
        int outer = on ? 0xFFE6E6EC : hover ? Theme428.BORDER_BRIGHT : Theme428.INPUT_BORDER;
        pill(c, x, y, SW_W, SW_H, outer);
        if (!on) pill(c, x + 1, y + 1, SW_W - 2, SW_H - 2, Theme428.INPUT_BG);
        int k = SW_H - 4;
        int kx = on ? x + SW_W - 2 - k : x + 2;
        pill(c, kx, y + 2, k, k, on ? 0xFF16161B : hover ? Theme428.TEXT_SECONDARY : Theme428.TEXT_MUTED);
    }

    private static void pill(GuiGraphicsExtractor c, int x, int y, int w, int h, int color) {
        c.fill(x + 1, y, x + w - 1, y + h, color);
        c.fill(x, y + 1, x + 1, y + h - 1, color);
        c.fill(x + w - 1, y + 1, x + w, y + h - 1, color);
    }

    @Override
    public boolean keyPressed(KeyEvent event428) {
        if (capturing) {
            capturing = false;
            if (event428.key() != InputConstants.KEY_ESCAPE) ScreenKeybinds.setDockKey(InputConstants.getKey(event428));
            return true;
        }
        return super.keyPressed(event428);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event428, boolean doubleClick428) {
        double mx = event428.x(), my = event428.y(); int button = MouseButtons428.classic(event428);
        if (capturing) {
            capturing = false;
            if (button >= MouseButtons428.MIDDLE) ScreenKeybinds.setDockKey(MouseButtons428.key(event428));
            return true;
        }
        if (button == MouseButtons428.RIGHT && keyHit != null && keyHit.contains(mx, my) && !ScreenKeybinds.isDefaultDockKey()) {
            ScreenKeybinds.resetDockKey();
            return true;
        }
        if (button == 0) {
            if (isMenuBackHit(mx, my)) {
                onClose();
                return true;
            }
            for (Hit hit : List.copyOf(hits)) {
                if (hit.contains(mx, my)) {
                    hit.action.run();
                    return true;
                }
            }
        }
        return super.mouseClicked(event428, doubleClick428);
    }
}
