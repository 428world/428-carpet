package smp.carpet428.client;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;

import com.google.gson.Gson;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.util.Util;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.jetbrains.annotations.Nullable;
import com.mojang.blaze3d.platform.InputConstants;
import smp.carpet428.client.ui.Theme428;
import smp.carpet428.client.ui.UiTextField;
import smp.carpet428.motd.MotdMarkup;
import smp.carpet428.network.MotdTasksSavePayload;

/**
 * Tareas del MOTD: vista previa del banner tal y como lo ven los jugadores, lista reordenable con arrastre
 * y botones de formato que escriben el markup (\gold, \bold…) por ti.
 */
public final class MotdTasksScreen extends MenuSubScreen {
    private static final Gson GSON = new Gson();
    private static final int MAX_TASKS = 64;
    private static final int SHOWN_IN_BANNER = 3;
    private static final int ROW_H = 22;
    private static final int GREEN = 0xFF5FD38A, GREEN_BG = 0xFF1F3A2A, GREEN_TEXT = 0xFFC8F5D8;
    private static final int AMBER = 0xFFF0B44C;

    private record Swatch(String code, ChatFormatting fmt) {}

    private static final Swatch[] COLORS = {
        new Swatch("white", ChatFormatting.WHITE), new Swatch("gray", ChatFormatting.GRAY), new Swatch("dark_gray", ChatFormatting.DARK_GRAY),
        new Swatch("red", ChatFormatting.RED), new Swatch("dark_red", ChatFormatting.DARK_RED), new Swatch("gold", ChatFormatting.GOLD),
        new Swatch("yellow", ChatFormatting.YELLOW), new Swatch("green", ChatFormatting.GREEN), new Swatch("dark_green", ChatFormatting.DARK_GREEN),
        new Swatch("aqua", ChatFormatting.AQUA), new Swatch("dark_aqua", ChatFormatting.DARK_AQUA), new Swatch("blue", ChatFormatting.BLUE),
        new Swatch("light_purple", ChatFormatting.LIGHT_PURPLE), new Swatch("dark_purple", ChatFormatting.DARK_PURPLE)
    };
    private static final String[][] STYLES = {{"B", "bold", "Negrita"}, {"I", "italic", "Cursiva"}, {"U", "underline", "Subrayado"}, {"S", "strikethrough", "Tachado"}};

    private final boolean canEdit;
    private final List<String> tasks = new ArrayList<>();
    private boolean dirty;
    private int editing = -1;
    private @Nullable UiTextField field;
    private int scroll, contentH, listTop, listBottom;
    private int dragFrom = -1, dragTo = -1;
    private long leaveArmedUntil;
    private @Nullable String tooltip;

    public MotdTasksScreen(@Nullable Screen parent, List<String> initialTasks, boolean canEdit) {
        super("Tareas del MOTD", parent);
        this.canEdit = canEdit;
        load(initialTasks);
    }

    private void load(@Nullable List<String> list) {
        tasks.clear();
        if (list == null) return;
        for (String t : list) if (t != null && !t.isBlank() && tasks.size() < MAX_TASKS) tasks.add(t.strip());
    }

    /** El servidor manda las tareas nuevas; si estás editando no se pisan tus cambios. */
    public void syncFromServer(List<String> updated) {
        if (dirty || editing >= 0) return;
        load(updated);
    }

    @Override
    protected void init() {
        layout();
        if (editing >= 0 && field != null) addWidget(field);
    }

    // ---------------------------------------------------------------- edición

    private void startEdit(int i) {
        stopEdit();
        if (!canEdit || i < 0 || i >= tasks.size()) return;
        editing = i;
        field = new UiTextField(font, 0, 0, 100, 18, "Texto de la tarea…");
        field.setMaxLength(180);
        field.setValue(tasks.get(i));
        field.setResponder(v -> {
            if (editing >= 0 && editing < tasks.size() && !v.equals(tasks.get(editing))) {
                tasks.set(editing, v);
                dirty = true;
            }
        });
        addWidget(field);
        setFocused(field);
        field.setFocused(true);
    }

    private void stopEdit() {
        if (field != null) removeWidget(field);
        field = null;
        if (editing >= 0 && editing < tasks.size() && tasks.get(editing).isBlank()) {
            tasks.remove(editing);
            dirty = true;
        }
        editing = -1;
    }

    private void addTask() {
        if (tasks.size() >= MAX_TASKS) return;
        stopEdit();
        tasks.add("");
        dirty = true;
        scroll = Integer.MAX_VALUE;
        startEdit(tasks.size() - 1);
    }

    private void removeTask(int i) {
        if (editing == i) {
            if (field != null) removeWidget(field);
            field = null;
            editing = -1;
        } else if (editing > i) {
            editing--;
        }
        tasks.remove(i);
        dirty = true;
    }

    private void insertCode(String code) {
        if (field == null) return;
        String sel = field.getHighlighted();
        field.insertText(sel.isEmpty() ? "\\" + code : "\\" + code + sel + "\\reset");
        setFocused(field);
        field.setFocused(true);
    }

    private void save() {
        stopEdit();
        List<String> cleaned = new ArrayList<>();
        for (String t : tasks) if (t != null && !t.isBlank() && cleaned.size() < MAX_TASKS) cleaned.add(t.strip());
        load(cleaned);
        ClientPlayNetworking.send(new MotdTasksSavePayload(GSON.toJson(cleaned)));
        dirty = false;
        setFooter("Guardado y sincronizado.", false);
    }

    // ---------------------------------------------------------------- render

    @Override
    public void extractRenderState(GuiGraphicsExtractor c) {
        int mx = c.mouseX();
        int my = c.mouseY();
        float delta = c.partialTicks();
        super.extractRenderState(c);
        hits.clear();
        tooltip = null;
        layout();
        String sub = tasks.size() + (tasks.size() == 1 ? " tarea" : " tareas") + " · las " + SHOWN_IN_BANNER + " primeras salen en el banner"
            + (dirty ? " · sin guardar" : "");
        String hint = !canEdit ? "Solo lectura: necesitas ser OP para editar"
            : editing >= 0 ? "Enter termina · Esc cancela la edición · selecciona texto y pulsa un color para aplicarlo solo ahí"
            : "Clic en una tarea para editarla · arrastra ⠿ para reordenar · Ctrl+S guarda";
        drawFrame(c, "TAREAS DEL MOTD", sub, hint, mx, my);

        int x = panelX + 12, w = panelW - 24;
        int y = bodyTop() + 8;
        y = drawPreview(c, x, y, w) + 8;
        if (canEdit) y = drawToolbar(c, x, y, w, mx, my) + 6;

        // Pie del cuerpo: + Nueva tarea y Guardar
        int actionsY = bodyBottom() - 26;
        listTop = y;
        listBottom = actionsY - 6;
        drawList(c, x, w, mx, my, delta);
        if (canEdit) drawActions(c, x, actionsY, w, mx, my);
        if (tooltip != null) c.setTooltipForNextFrame(font, Component.literal(tooltip), mx, my);
    }

    private int drawPreview(GuiGraphicsExtractor c, int x, int y, int w) {
        int shown = 0;
        for (String t : tasks) if (!t.isBlank() && shown < SHOWN_IN_BANNER) shown++;
        int h = 18 + Math.max(1, shown) * 12 + 4;
        Theme428.drawCard(c, x, y, w, h, 0xE60D0D10, Theme428.BORDER_BRIGHT);
        label(c, "VISTA PREVIA DEL BANNER", x + 8, y + 5);
        int ty = y + 18;
        if (shown == 0) {
            c.text(font, "Sin tareas: el banner solo muestra el saludo.", x + 10, ty, Theme428.TEXT_MUTED, false);
        }
        int n = 0;
        for (String t : tasks) {
            if (t.isBlank() || n >= SHOWN_IN_BANNER) continue;
            String prefix = "[" + (n + 1) + "] ";
            c.text(font, prefix, x + 10, ty, Theme428.TEXT_MUTED, false);
            List<FormattedCharSequence> lines = font.split(MotdMarkup.parse(t), w - 30 - font.width(prefix));
            if (!lines.isEmpty()) c.text(font, lines.get(0), x + 10 + font.width(prefix), ty, Theme428.TEXT_PRIMARY);
            ty += 12;
            n++;
        }
        return y + h;
    }

    private int drawToolbar(GuiGraphicsExtractor c, int x, int y, int w, int mx, int my) {
        if (editing < 0) {
            c.text(font, "Edita una tarea para darle color o formato.", x + 2, y + 4, Theme428.TEXT_MUTED, false);
            return y + 14;
        }
        int bx = x;
        for (Swatch s : COLORS) {
            boolean h = over(bx, y, 14, 14, mx, my);
            Theme428.drawCard(c, bx, y, 14, 14, 0xFF101014, h ? Theme428.TEXT_PRIMARY : Theme428.BORDER_SUBTLE);
            net.minecraft.network.chat.TextColor tcol = net.minecraft.network.chat.TextColor.fromLegacyFormat(s.fmt());
            Integer col = tcol != null ? tcol.getValue() : null;
            c.fill(bx + 3, y + 3, bx + 11, y + 11, 0xFF000000 | (col != null ? col : 0xFFFFFF));
            hits.add(new Hit(bx, y, 14, 14, () -> insertCode(s.code())));
            if (h) tooltip = "\\" + s.code();
            bx += 16;
        }
        bx += 6;
        for (String[] st : STYLES) {
            boolean h = over(bx, y, 14, 14, mx, my);
            Theme428.drawCard(c, bx, y, 14, 14, h ? Theme428.CARD_HOVER : Theme428.CARD_BG, h ? Theme428.BORDER_BRIGHT : Theme428.BORDER_SUBTLE);
            c.text(font, Component.literal(st[0]).withStyle(switch (st[1]) {
                case "bold" -> ChatFormatting.BOLD;
                case "italic" -> ChatFormatting.ITALIC;
                case "underline" -> ChatFormatting.UNDERLINE;
                default -> ChatFormatting.STRIKETHROUGH;
            }), bx + (14 - font.width(st[0])) / 2, y + 3, Theme428.TEXT_PRIMARY, false);
            hits.add(new Hit(bx, y, 14, 14, () -> insertCode(st[1])));
            if (h) tooltip = st[2] + "  (\\" + st[1] + ")";
            bx += 16;
        }
        String reset = "Quitar formato";
        int rw = font.width(reset) + 10;
        if (bx + 6 + rw <= x + w) {
            bx += 6;
            boolean h = over(bx, y, rw, 14, mx, my);
            Theme428.drawCard(c, bx, y, rw, 14, h ? Theme428.CARD_HOVER : Theme428.CARD_BG, h ? Theme428.BORDER_BRIGHT : Theme428.BORDER_SUBTLE);
            c.text(font, reset, bx + 5, y + 3, h ? Theme428.TEXT_PRIMARY : Theme428.TEXT_SECONDARY, false);
            hits.add(new Hit(bx, y, rw, 14, () -> insertCode("reset")));
            if (h) tooltip = "\\reset: vuelve al texto normal";
        }
        return y + 14;
    }

    private void drawList(GuiGraphicsExtractor c, int x, int w, int mx, int my, float delta) {
        int view = listBottom - listTop;
        contentH = tasks.size() * ROW_H;
        scroll = Math.max(0, Math.min(scroll, Math.max(0, contentH - view)));
        boolean bar = contentH > view;
        int rw = bar ? w - 8 : w;
        boolean inList = my >= listTop && my < listBottom;

        if (tasks.isEmpty()) {
            c.centeredText(font, canEdit ? "No hay tareas. Pulsa «+ Nueva tarea» para añadir la primera." : "No hay tareas.",
                x + w / 2, listTop + 12, Theme428.TEXT_MUTED);
            return;
        }
        c.enableScissor(x, listTop, x + w, listBottom);
        for (int i = 0; i < tasks.size(); i++) {
            int ry = listTop + i * ROW_H - scroll;
            if (ry + ROW_H < listTop || ry > listBottom) {
                if (i == editing && field != null) field.setBoxBounds(-1000, -1000, 0, 0);
                continue;
            }
            boolean edit = i == editing;
            boolean hover = inList && over(x, ry, rw, ROW_H - 2, mx, my) && dragFrom < 0;
            boolean dragged = i == dragFrom;
            Theme428.drawCard(c, x, ry, rw, ROW_H - 2, edit ? Theme428.CARD_SELECTED : dragged ? Theme428.CARD_ALT_BG : hover ? Theme428.CARD_HOVER : Theme428.CARD_BG,
                edit ? Theme428.BORDER_BRIGHT : Theme428.BORDER_SUBTLE);
            int cx = x + 6;
            if (canEdit) {
                boolean hh = hover && over(x, ry, 14, ROW_H - 2, mx, my);
                c.text(font, "⠿", x + 5, ry + 6, hh ? Theme428.TEXT_PRIMARY : Theme428.TEXT_MUTED, false);
                cx = x + 16;
            }
            String num = String.valueOf(i + 1);
            c.text(font, num, cx, ry + 6, i < SHOWN_IN_BANNER ? AMBER : Theme428.TEXT_MUTED, false);
            int tx = cx + 16;
            int right = x + rw - 6;
            if (canEdit && (hover || edit)) {
                int dx = right - 12;
                boolean hd = over(dx, ry + 3, 12, 14, mx, my);
                c.text(font, "×", dx + 3, ry + 6, hd ? 0xFFE06464 : Theme428.TEXT_MUTED, false);
                final int idx = i;
                hits.add(new Hit(dx, ry + 3, 12, 14, () -> removeTask(idx)));
                if (hd) tooltip = "Eliminar tarea";
                right = dx - 4;
            }
            if (edit && field != null) {
                field.setBoxBounds(tx - 2, ry + 1, right - tx + 2, 18);
                field.renderBox(c, tx - 2, ry + 1, right - tx + 2, 18, mx, my, delta);
            } else {
                List<FormattedCharSequence> lines = font.split(MotdMarkup.parse(tasks.get(i)), right - tx);
                if (!lines.isEmpty()) c.text(font, lines.get(0), tx, ry + 6, Theme428.TEXT_PRIMARY);
                if (canEdit && inList) {
                    final int idx = i;
                    // El asa ⠿ se gestiona en mouseClicked (arrastre); el resto de la fila edita.
                    hits.add(new Hit(cx, ry, right - cx, ROW_H - 2, () -> startEdit(idx)));
                }
            }
        }
        if (dragFrom >= 0 && dragTo >= 0) {
            int ly = listTop + dragTo * ROW_H - scroll - 2;
            c.fill(x, ly, x + rw, ly + 2, AMBER);
        }
        c.disableScissor();
        if (bar) Theme428.drawScrollbar(c, x + w - 4, listTop, listBottom, contentH, view, scroll, false);
    }

    private void drawActions(GuiGraphicsExtractor c, int x, int y, int w, int mx, int my) {
        if (tasks.size() < MAX_TASKS) {
            String add = "+ Nueva tarea";
            int aw = font.width(add) + 16;
            button(c, x, y, aw, 20, add, false, mx, my, this::addTask);
        }
        String count = tasks.size() + " / " + MAX_TASKS;
        c.text(font, count, x + w / 2 - font.width(count) / 2, y + 6, Theme428.TEXT_MUTED, false);
        if (dirty) {
            String s = "Guardar  Ctrl S";
            int sw = font.width(s) + 20;
            int sx = x + w - sw;
            boolean h = over(sx, y, sw, 20, mx, my);
            Theme428.drawCard(c, sx, y, sw, 20, h ? 0xFF28503A : GREEN_BG, GREEN);
            c.text(font, s, sx + 10, y + 6, GREEN_TEXT, false);
            hits.add(new Hit(sx, y, sw, 20, this::save));
        }
    }

    // ---------------------------------------------------------------- entrada

    private int rowAt(double my) {
        if (my < listTop || my >= listBottom) return -1;
        int i = (int) ((my - listTop + scroll) / ROW_H);
        return i >= 0 && i < tasks.size() ? i : -1;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event428, boolean doubleClick428) {
        double mx = event428.x(), my = event428.y(); int button = MouseButtons428.classic(event428);
        int x = panelX + 12;
        if (button == 0 && canEdit && mx >= x && mx < x + 14) {
            int row = rowAt(my);
            if (row >= 0) {
                stopEdit();
                row = Math.min(row, tasks.size() - 1);
                if (row >= 0) {
                    dragFrom = row;
                    dragTo = row;
                }
                return true;
            }
        }
        boolean handled = super.mouseClicked(event428, doubleClick428);
        if (!handled && button == 0 && editing >= 0 && field != null && !field.isMouseOver(mx, my)) stopEdit();
        return handled;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event428, double dx, double dy) {
        double mx = event428.x(), my = event428.y(); int button = MouseButtons428.classic(event428);
        if (dragFrom >= 0 && button == 0) {
            double rel = my - listTop + scroll + ROW_H / 2.0;
            dragTo = Math.max(0, Math.min(tasks.size(), (int) (rel / ROW_H)));
            if (my < listTop + 8) scroll = Math.max(0, scroll - 4);
            if (my > listBottom - 8) scroll += 4;
            return true;
        }
        return super.mouseDragged(event428, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event428) {
        double mx = event428.x(), my = event428.y(); int button = MouseButtons428.classic(event428);
        if (dragFrom >= 0 && button == 0) {
            int to = dragTo > dragFrom ? dragTo - 1 : dragTo;
            if (to != dragFrom && to >= 0 && to < tasks.size()) {
                tasks.add(to, tasks.remove(dragFrom));
                dirty = true;
            }
            dragFrom = dragTo = -1;
            return true;
        }
        return super.mouseReleased(event428);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double h, double v) {
        scroll = Math.max(0, scroll - (int) Math.signum(v) * ROW_H);
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event428) {
        int keyCode = event428.key(), scanCode = event428.keycode(), modifiers = event428.modifiers();
        boolean ctrl = (modifiers & InputConstants.MOD_CONTROL) != 0;
        if (canEdit && ctrl && keyCode == InputConstants.KEY_S) {
            if (dirty || editing >= 0) save();
            return true;
        }
        if (editing >= 0) {
            if (keyCode == InputConstants.KEY_RETURN || keyCode == InputConstants.KEY_NUMPADENTER || keyCode == InputConstants.KEY_ESCAPE) {
                stopEdit();
                return true;
            }
            return super.keyPressed(event428);
        }
        if (keyCode == InputConstants.KEY_ESCAPE && dirty && Util.getMillis() > leaveArmedUntil) {
            leaveArmedUntil = Util.getMillis() + 3000;
            setFooter("Hay cambios sin guardar · Esc otra vez para salir sin guardar, Ctrl+S para guardar", true);
            return true;
        }
        return super.keyPressed(event428);
    }
}
