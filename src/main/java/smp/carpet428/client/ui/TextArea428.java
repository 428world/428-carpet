package smp.carpet428.client.ui;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * Caja de texto de varias líneas: parte las líneas al ancho, con cursor, selección, ratón y
 * portapapeles. Quien la usa decide qué hace Enter; aquí solo se escribe.
 */
public final class TextArea428 {
    public static final int LINE_H = 10;
    public static final int PAD = 6;

    private final Font font;
    private String value = "";
    private int cursor;
    /** Otro extremo de la selección; -1 si no hay. */
    private int anchor = -1;
    private int maxLength = 4000;
    private String placeholder = "";
    private long lastInput;
    private int x, y, w, h;
    private boolean dragging;

    private record Row(int start, int end) {}

    public TextArea428(Font font) {
        this.font = font;
    }

    public String value() { return value; }

    public void selectAll() {
        anchor = 0;
        cursor = value.length();
    }

    public void setValue(String v) {
        value = v.length() > maxLength ? v.substring(0, maxLength) : v;
        cursor = value.length();
        anchor = -1;
        lastInput = System.currentTimeMillis();
    }

    public void setMaxLength(int max) { maxLength = max; }

    public void setPlaceholder(String p) { placeholder = p; }

    /** Alto de la caja para este ancho, con al menos {@code minRows} líneas. */
    public int height(int width, int minRows) {
        return Math.max(minRows, rows(width - PAD * 2).size()) * LINE_H + PAD * 2 - 2;
    }

    public boolean contains(double mx, double my) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    /** Dónde quedó el cursor en pantalla en el último frame, para que se vea al hacer scroll. */
    public int cursorScreenY() {
        List<Row> rows = rows(w - PAD * 2);
        return y + PAD + rowOf(rows, cursor) * LINE_H;
    }

    // ---------------------------------------------------------------- pintar

    public void draw(GuiGraphicsExtractor c, int x, int y, int w, int minRows, int focusColor) {
        int tw = w - PAD * 2;
        List<Row> rows = rows(tw);
        int h = Math.max(minRows, rows.size()) * LINE_H + PAD * 2 - 2;
        this.x = x;
        this.y = y;
        this.w = w;
        this.h = h;
        c.fill(x, y, x + w, y + h, 0xFF111116);
        c.outline(x, y, w, h, focusColor);
        int tx = x + PAD, ty = y + PAD;
        if (value.isEmpty() && !placeholder.isEmpty()) {
            c.text(font, Theme428.ellipsize(font, placeholder, tw), tx, ty, Theme428.TEXT_MUTED, false);
        }
        int s0 = Math.min(cursor, selEnd()), s1 = Math.max(cursor, selEnd());
        boolean sel = anchor >= 0 && anchor != cursor;
        for (int i = 0; i < rows.size(); i++) {
            Row r = rows.get(i);
            int ry = ty + i * LINE_H;
            if (sel && s0 < Math.max(r.end(), r.start() + 1) && s1 > r.start()) {
                int a = Math.max(s0, r.start()), b = Math.min(s1, r.end());
                int ax = tx + font.width(value.substring(r.start(), a));
                int bx = tx + font.width(value.substring(r.start(), b)) + (s1 > r.end() ? 3 : 0);
                c.fill(ax, ry - 1, Math.max(bx, ax + 2), ry + LINE_H - 1, 0xFF2F5A9E);
            }
            c.text(font, visible(r), tx, ry, Theme428.TEXT_PRIMARY, false);
        }
        if ((System.currentTimeMillis() - lastInput) % 1000 < 550) {
            int ri = rowOf(rows, cursor);
            Row r = rows.get(ri);
            int cx = tx + font.width(value.substring(r.start(), Math.min(cursor, r.end())));
            c.fill(cx, ty + ri * LINE_H - 1, cx + 1, ty + ri * LINE_H + 8, Theme428.TEXT_PRIMARY);
        }
    }

    private String visible(Row r) {
        String s = value.substring(r.start(), r.end());
        return s.endsWith("\n") ? s.substring(0, s.length() - 1) : s;
    }

    private int selEnd() { return anchor < 0 ? cursor : anchor; }

    /** Parte el texto en líneas: por cada salto y, si no cabe, por el último espacio. */
    private List<Row> rows(int width) {
        List<Row> out = new ArrayList<>();
        int n = value.length(), start = 0;
        width = Math.max(10, width);
        while (start <= n) {
            int nl = value.indexOf('\n', start);
            int paraEnd = nl < 0 ? n : nl;
            int px = 0, i = start, lastSpace = -1;
            while (i < paraEnd) {
                int cw = font.width(String.valueOf(value.charAt(i)));
                if (px + cw > width && i > start) break;
                if (value.charAt(i) == ' ') lastSpace = i;
                px += cw;
                i++;
            }
            if (i < paraEnd) {
                int end = lastSpace > start ? lastSpace + 1 : i;
                out.add(new Row(start, end));
                start = end;
                continue;
            }
            out.add(new Row(start, paraEnd));
            if (nl < 0) break;
            start = nl + 1;
        }
        return out;
    }

    private static int rowOf(List<Row> rows, int pos) {
        int r = 0;
        for (int i = 0; i < rows.size(); i++) if (rows.get(i).start() <= pos) r = i;
        return r;
    }

    private int indexAt(List<Row> rows, int row, int px) {
        Row r = rows.get(Math.max(0, Math.min(rows.size() - 1, row)));
        String s = visible(r);
        int acc = 0;
        for (int i = 0; i < s.length(); i++) {
            int cw = font.width(String.valueOf(s.charAt(i)));
            if (acc + cw / 2 >= px) return r.start() + i;
            acc += cw;
        }
        // Al final de una línea partida, el cursor va antes del espacio que la corta.
        boolean wrapped = r.end() < value.length() && value.charAt(r.end()) != '\n' && r.end() > r.start();
        return wrapped ? Math.max(r.start(), r.end() - 1) : r.start() + s.length();
    }

    // ---------------------------------------------------------------- ratón

    public void click(double mx, double my, boolean shift) {
        int pos = posAt(mx, my);
        if (shift) {
            if (anchor < 0) anchor = cursor;
        } else {
            anchor = pos;
        }
        cursor = pos;
        dragging = true;
        lastInput = System.currentTimeMillis();
    }

    public boolean drag(double mx, double my) {
        if (!dragging) return false;
        cursor = posAt(mx, my);
        lastInput = System.currentTimeMillis();
        return true;
    }

    public void release() {
        dragging = false;
        if (anchor == cursor) anchor = -1;
    }

    private int posAt(double mx, double my) {
        List<Row> rows = rows(w - PAD * 2);
        int row = (int) Math.floor((my - y - PAD + 1) / LINE_H);
        return indexAt(rows, row, (int) mx - x - PAD);
    }

    // ---------------------------------------------------------------- teclado

    public void charTyped(int codepoint) {
        if (codepoint < 32 || codepoint == 127) return;
        insert(new String(Character.toChars(codepoint)));
    }

    public void insert(String text) {
        text = text.replace("\r\n", "\n").replace('\r', '\n').replace('\t', ' ');
        StringBuilder clean = new StringBuilder();
        text.codePoints().filter(cp -> cp == '\n' || cp >= 32 && cp != 127).forEach(clean::appendCodePoint);
        int a = Math.min(cursor, selEnd()), b = Math.max(cursor, selEnd());
        int room = maxLength - (value.length() - (b - a));
        String add = clean.length() > room ? clean.substring(0, Math.max(0, room)) : clean.toString();
        value = value.substring(0, a) + add + value.substring(b);
        cursor = a + add.length();
        anchor = -1;
        lastInput = System.currentTimeMillis();
    }

    /** Teclas de edición y movimiento; Enter y Esc los decide quien usa la caja. */
    public void keyPressed(int key) {
        Minecraft mc = Minecraft.getInstance();
        boolean ctrl = mc.hasControlDown(), shift = mc.hasShiftDown();
        lastInput = System.currentTimeMillis();
        int a = Math.min(cursor, selEnd()), b = Math.max(cursor, selEnd());
        boolean sel = a != b;
        if (ctrl) {
            switch (key) {
                case InputConstants.KEY_A -> { anchor = 0; cursor = value.length(); }
                case InputConstants.KEY_C -> { if (sel) mc.keyboardHandler.setClipboard(value.substring(a, b)); }
                case InputConstants.KEY_X -> {
                    if (sel) {
                        mc.keyboardHandler.setClipboard(value.substring(a, b));
                        insert("");
                    }
                }
                case InputConstants.KEY_V -> {
                    String clip = mc.keyboardHandler.getClipboard();
                    if (clip != null) insert(clip);
                }
                default -> { }
            }
            if (key == InputConstants.KEY_A || key == InputConstants.KEY_C || key == InputConstants.KEY_X || key == InputConstants.KEY_V) return;
        }
        switch (key) {
            case InputConstants.KEY_BACKSPACE -> {
                if (sel) insert("");
                else if (cursor > 0) {
                    int from = ctrl ? wordLeft(cursor) : cursor - 1;
                    value = value.substring(0, from) + value.substring(cursor);
                    cursor = from;
                }
            }
            case InputConstants.KEY_DELETE -> {
                if (sel) insert("");
                else if (cursor < value.length()) value = value.substring(0, cursor) + value.substring(cursor + 1);
            }
            case InputConstants.KEY_LEFT -> move(!shift && sel ? a : ctrl ? wordLeft(cursor) : Math.max(0, cursor - 1), shift);
            case InputConstants.KEY_RIGHT -> move(!shift && sel ? b : ctrl ? wordRight(cursor) : Math.min(value.length(), cursor + 1), shift);
            case InputConstants.KEY_UP, InputConstants.KEY_DOWN -> {
                List<Row> rows = rows(w - PAD * 2);
                int ri = rowOf(rows, cursor);
                int px = font.width(value.substring(rows.get(ri).start(), cursor));
                int target = key == InputConstants.KEY_UP ? ri - 1 : ri + 1;
                if (target < 0) move(0, shift);
                else if (target >= rows.size()) move(value.length(), shift);
                else move(indexAt(rows, target, px), shift);
            }
            case InputConstants.KEY_HOME -> {
                List<Row> rows = rows(w - PAD * 2);
                move(ctrl ? 0 : rows.get(rowOf(rows, cursor)).start(), shift);
            }
            case InputConstants.KEY_END -> {
                List<Row> rows = rows(w - PAD * 2);
                Row r = rows.get(rowOf(rows, cursor));
                move(ctrl ? value.length() : r.start() + visible(r).length(), shift);
            }
            default -> { }
        }
    }

    private void move(int to, boolean shift) {
        if (shift) {
            if (anchor < 0) anchor = cursor;
        } else {
            anchor = -1;
        }
        cursor = Math.max(0, Math.min(value.length(), to));
    }

    private int wordLeft(int i) {
        while (i > 0 && Character.isWhitespace(value.charAt(i - 1))) i--;
        while (i > 0 && !Character.isWhitespace(value.charAt(i - 1))) i--;
        return i;
    }

    private int wordRight(int i) {
        int n = value.length();
        while (i < n && !Character.isWhitespace(value.charAt(i))) i++;
        while (i < n && Character.isWhitespace(value.charAt(i))) i++;
        return i;
    }
}
