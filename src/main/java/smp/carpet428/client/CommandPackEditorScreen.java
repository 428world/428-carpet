package smp.carpet428.client;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;

import com.mojang.brigadier.ParseResults;
import com.mojang.brigadier.StringReader;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.CommandSuggestions;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.commands.SuggestionBox;
import net.minecraft.commands.suggestions.SuggestionContext;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import org.jetbrains.annotations.Nullable;
import com.mojang.blaze3d.platform.InputConstants;
import smp.carpet428.actions.CommandPack;
import smp.carpet428.actions.CommandStep;
import smp.carpet428.client.ui.Theme428;
import smp.carpet428.client.ui.UiTextField;

/**
 * Editor de un paquete de acciones (OP) y vista de solo lectura para el resto.
 * Las esperas se pintan como un chip ⏱ entre pasos; los comandos se reordenan arrastrando el asa ⠿.
 */
final class CommandPackEditorScreen extends MenuSubScreen {
    private static final int CMD_H = 20;
    private static final int WAIT_H = 14;
    private static final int GAP = 3;
    private static final int ADD_H = 16;
    private static final int MENU_ROW_H = 16;
    private static final int MAX_STEPS = 128;
    private static final Pattern PASTE_WAIT = Pattern.compile("^(?:wait|espera|sleep|delay)\\s+(\\d{1,4})\\s*s?$", Pattern.CASE_INSENSITIVE);

    private static final int VIOLET = 0xFFB48CFF;
    private static final int BLUE = 0xFF6AA7FF;
    private static final int RED = 0xFFE0605A;
    private static final int RED_DARK = 0xFF6A2A28;

    private record MenuItem(String text, boolean danger, Runnable action) {}

    private final List<CommandPack> packs;
    private final CommandPack pack;
    private final boolean canEdit;
    private boolean isNew;

    private UiTextField name, description, stepField;
    private int editing = -1;
    /** Autocompletado del chat para el comando que se está editando (null si no se edita un comando). */
    private @Nullable CommandSuggestions suggestor;
    /** El sugeridor pinta siempre en y=72; se desplaza con la matriz hasta debajo (o encima) del campo. */
    private int suggestOffset;

    private String savedName, savedDescription;
    private List<CommandStep> savedCommands;

    private int scroll, listTop, listBottom, contentH;
    private boolean draggingBar;
    private int dragFrom = -1;
    private int dragMouseY;
    /** Posición (y relativa al contenido, alto) de cada paso del último frame. */
    private final List<int[]> itemPos = new ArrayList<>();

    private int menuFor = -1;
    private int menuX, menuY;
    private final List<Hit> menuHits = new ArrayList<>();

    private boolean confirmDelete, confirmDiscard;
    private @Nullable Hit deleteHit;
    private final Map<String, String> checkCache = new HashMap<>();

    CommandPackEditorScreen(Screen parent, List<CommandPack> packs, CommandPack pack, boolean canEdit) {
        this(parent, packs, pack, canEdit, false);
    }

    CommandPackEditorScreen(Screen parent, List<CommandPack> packs, CommandPack pack, boolean canEdit, boolean isNew) {
        super("Editar paquete", parent);
        this.packs = packs;
        this.pack = pack;
        this.canEdit = canEdit;
        this.isNew = isNew;
        captureSavedState();
    }

    @Override
    protected void init() {
        layout();
        name = new UiTextField(font, 0, 0, 100, 20, "Nombre del paquete");
        name.setMaxLength(80);
        name.setValue(nz(pack.name));
        name.setEditable(canEdit);
        name.setResponder(t -> { pack.name = t; confirmDiscard = false; });
        addWidget(name);

        description = new UiTextField(font, 0, 0, 100, 20, canEdit ? "Descripción opcional" : "Sin descripción");
        description.setMaxLength(240);
        description.setValue(nz(pack.description));
        description.setEditable(canEdit);
        description.setResponder(t -> { pack.description = t; confirmDiscard = false; });
        addWidget(description);

        stepField = new UiTextField(font, 0, 0, 100, 16, "");
        stepField.setVisible(false);
        stepField.setResponder(t -> {
            if (editing >= 0 && editing < pack.commands.size()) pack.commands.get(editing).value = t;
            confirmDiscard = false;
            if (suggestor != null) suggestor.updateCommandInfo();
        });
        addWidget(stepField);
        if (editing >= 0) startEdit(editing);
    }

    // ---------------------------------------------------------------- estado

    private static String nz(String s) {
        return s == null ? "" : s;
    }

    private static String stripSlash(String s) {
        s = nz(s).strip();
        return s.startsWith("/") ? s.substring(1) : s;
    }

    private void captureSavedState() {
        savedName = pack.name;
        savedDescription = pack.description;
        savedCommands = copySteps(pack.commands);
    }

    private void restoreSavedState() {
        pack.name = savedName;
        pack.description = savedDescription;
        pack.commands.clear();
        pack.commands.addAll(copySteps(savedCommands));
    }

    private static List<CommandStep> copySteps(List<CommandStep> source) {
        List<CommandStep> copy = new ArrayList<>();
        if (source != null) for (CommandStep s : source) if (s != null) copy.add(new CommandStep(s.type, s.value));
        return copy;
    }

    private boolean dirty() {
        if (isNew) return true;
        if (!nz(pack.name).strip().equals(nz(savedName).strip())) return true;
        if (!nz(pack.description).strip().equals(nz(savedDescription).strip())) return true;
        if (pack.commands.size() != savedCommands.size()) return true;
        for (int i = 0; i < pack.commands.size(); i++) {
            CommandStep a = pack.commands.get(i), b = savedCommands.get(i);
            if (a.type != b.type || !nz(a.value).strip().equals(nz(b.value).strip())) return true;
        }
        return false;
    }

    private int commandCount() {
        int n = 0;
        for (CommandStep s : pack.commands) if (s.type == CommandStep.Type.COMMAND) n++;
        return n;
    }

    private int totalSeconds() {
        int t = 0;
        for (CommandStep s : pack.commands) {
            if (s.type != CommandStep.Type.WAIT) continue;
            try { t += Integer.parseInt(nz(s.value).strip()); } catch (NumberFormatException ignored) { }
        }
        return t;
    }

    private static String duration(int s) {
        if (s < 60) return s + " s";
        int m = s / 60, r = s % 60;
        return r == 0 ? m + " min" : m + " min " + r + " s";
    }

    // ---------------------------------------------------------------- edición

    private void startEdit(int i) {
        if (!canEdit || i < 0 || i >= pack.commands.size()) return;
        closeMenu();
        editing = i;
        CommandStep s = pack.commands.get(i);
        boolean wait = s.type == CommandStep.Type.WAIT;
        stepField.setFilter(wait ? t -> t.matches("\\d{0,4}") : t -> true);
        stepField.setMaxLength(wait ? 4 : 2048);
        suggestor = null;
        stepField.setValue(nz(s.value));
        stepField.setVisible(true);
        if (!wait && minecraft != null) {
            suggestor = new CommandSuggestions(minecraft, this, stepField, font, true, true, 0, 7, false, 0xD0000000);
            suggestor.setAllowSuggestions(true);
            suggestor.updateCommandInfo();
        }
        setFocused(stepField);
        stepField.setFocused(true);
        stepField.moveCursorToEnd(false);
    }

    private void stopEdit() {
        if (editing < 0) return;
        editing = -1;
        suggestor = null;
        stepField.setFocused(false);
        stepField.setVisible(false);
        if (getFocused() == stepField) setFocused(null);
    }

    private boolean full() {
        if (pack.commands.size() < MAX_STEPS) return false;
        setFooter("Máximo " + MAX_STEPS + " pasos por paquete.", true);
        return true;
    }

    private void addCommand() {
        if (full()) return;
        stopEdit();
        pack.commands.add(new CommandStep(CommandStep.Type.COMMAND, ""));
        scroll = Integer.MAX_VALUE;
        startEdit(pack.commands.size() - 1);
    }

    private void addWait(int at) {
        if (full()) return;
        stopEdit();
        pack.commands.add(at, new CommandStep(CommandStep.Type.WAIT, "1"));
        if (at == pack.commands.size() - 1) scroll = Integer.MAX_VALUE;
    }

    private void pasteMany() {
        stopEdit();
        String clip = minecraft == null ? "" : nz(minecraft.keyboardHandler.getClipboard());
        int added = 0;
        for (String raw : clip.split("\\R")) {
            String line = raw.strip();
            if (line.isEmpty() || line.startsWith("#")) continue;
            if (pack.commands.size() >= MAX_STEPS) break;
            Matcher m = PASTE_WAIT.matcher(line);
            if (m.matches()) pack.commands.add(new CommandStep(CommandStep.Type.WAIT, Integer.toString(Integer.parseInt(m.group(1)))));
            else pack.commands.add(new CommandStep(CommandStep.Type.COMMAND, line));
            added++;
        }
        if (added == 0) setFooter("El portapapeles está vacío. Copia los comandos, uno por línea («espera 2» para esperar).", true);
        else {
            setFooter("Añadidos " + added + (added == 1 ? " paso" : " pasos") + " del portapapeles.", false);
            scroll = Integer.MAX_VALUE;
        }
    }

    private void move(int from, int to) {
        stopEdit();
        if (from < 0 || from >= pack.commands.size()) return;
        to = Math.max(0, Math.min(pack.commands.size() - 1, to));
        if (from == to) return;
        CommandStep s = pack.commands.remove(from);
        pack.commands.add(to, s);
    }

    private void remove(int i) {
        stopEdit();
        if (i >= 0 && i < pack.commands.size()) pack.commands.remove(i);
    }

    private void duplicate(int i) {
        if (full()) return;
        stopEdit();
        CommandStep s = pack.commands.get(i);
        pack.commands.add(i + 1, new CommandStep(s.type, s.value));
    }

    private void toggleType(int i) {
        stopEdit();
        CommandStep s = pack.commands.get(i);
        if (s.type == CommandStep.Type.COMMAND) {
            s.type = CommandStep.Type.WAIT;
            s.value = "1";
        } else {
            s.type = CommandStep.Type.COMMAND;
            s.value = "";
            startEdit(i);
        }
    }

    private void runStep(int i) {
        if (minecraft == null || minecraft.player == null) return;
        String cmd = stripSlash(pack.commands.get(i).value);
        if (cmd.isEmpty()) return;
        minecraft.player.connection.sendCommand(cmd);
        setFooter("Probado como tú: /" + cmd, false);
    }

    /** Comprueba nombre, quita comandos vacíos y valida esperas. Devuelve false (y lo dice en el pie) si no se puede guardar. */
    private boolean save() {
        stopEdit();
        String n = nz(pack.name).strip();
        if (n.isEmpty()) {
            setFooter("El paquete necesita un nombre.", true);
            return false;
        }
        for (CommandPack other : packs) {
            if (other != pack && other.name != null && other.name.strip().equalsIgnoreCase(n)) {
                setFooter("Ya existe un paquete llamado «" + other.name.strip() + "».", true);
                return false;
            }
        }
        pack.commands.removeIf(s -> s.type == CommandStep.Type.COMMAND && nz(s.value).isBlank());
        for (CommandStep s : pack.commands) {
            s.value = nz(s.value).strip();
            if (s.type == CommandStep.Type.WAIT) {
                int v;
                try { v = Integer.parseInt(s.value); } catch (NumberFormatException e) { v = -1; }
                if (v < 0 || v > 3600) {
                    setFooter("Las esperas van de 0 a 3600 segundos.", true);
                    return false;
                }
                s.value = Integer.toString(v);
            }
        }
        pack.name = n;
        pack.description = nz(pack.description).strip();
        if (!name.getValue().equals(pack.name)) name.setValue(pack.name);
        packs.sort(Comparator.comparing(p -> nz(p.name), String.CASE_INSENSITIVE_ORDER));
        CommandPacksRequest.save(packs);
        captureSavedState();
        isNew = false;
        confirmDiscard = false;
        setFooter("Guardado.", false);
        return true;
    }

    private void test() {
        if (canEdit && dirty()) {
            if (!save()) return;
            CommandPacksRequest.run(pack);
            setFooter("Guardado y ejecutando «" + pack.name + "»…", false);
        } else {
            CommandPacksRequest.run(pack);
            setFooter("Ejecutando «" + nz(pack.name) + "»…", false);
        }
    }

    private void deletePack() {
        packs.remove(pack);
        if (!isNew) CommandPacksRequest.save(packs);
        if (minecraft != null) minecraft.gui.setScreen(parent);
    }

    /** Sale a target. Con cambios sin guardar pide confirmación la primera vez. */
    private void leave(@Nullable Screen target) {
        if (canEdit && dirty() && !confirmDiscard) {
            confirmDiscard = true;
            setFooter("Hay cambios sin guardar · vuelve a pulsar para descartarlos (o Ctrl+S para guardar).", true);
            return;
        }
        if (canEdit) {
            restoreSavedState();
            if (isNew) packs.remove(pack);
        }
        if (minecraft != null) minecraft.gui.setScreen(target);
    }

    @Override
    public void onClose() {
        leave(parent);
    }

    // ---------------------------------------------------------------- validación

    /** "" si el comando parece válido para el árbol de comandos que conoce el cliente; si no, el aviso. */
    private String check(String value) {
        if (!canEdit || minecraft == null || minecraft.getConnection() == null) return "";
        String cmd = stripSlash(value);
        if (cmd.isEmpty()) return "";
        return checkCache.computeIfAbsent(cmd, k -> {
            try {
                ClientPacketListener nh = minecraft.getConnection();
                return parse(nh.commandSuggestions(), nh.getSuggestionsProvider(), k);
            } catch (RuntimeException e) {
                return "";
            }
        });
    }

    private static String parse(SuggestionBox box, SuggestionContext source, String cmd) {
        ParseResults<SuggestionContext> r = box.parse(new StringReader(cmd), source).parseResults();
        if (r.getContext().getNodes().isEmpty()) return "comando desconocido";
        if (r.getReader().canRead()) {
            String rest = r.getReader().getRemaining();
            return "no se entiende «" + (rest.length() > 14 ? rest.substring(0, 14) + "…" : rest) + "»";
        }
        if (r.getContext().getLastChild().getCommand() == null) return "comando incompleto";
        return "";
    }

    // ---------------------------------------------------------------- render

    @Override
    public void extractRenderState(GuiGraphicsExtractor c) {
        int mx = c.mouseX();
        int my = c.mouseY();
        float delta = c.partialTicks();
        super.extractRenderState(c);
        hits.clear();
        menuHits.clear();
        layout();
        if (menuFor >= pack.commands.size()) closeMenu();

        // Cabecera propia: ← Acciones · título (● si hay cambios) · resumen · ×
        Theme428.drawPanel(c, panelX, panelY, panelW, panelH);
        Theme428.drawHeader(c, panelX, panelY, panelW, HEADER_H);
        c.fill(panelX + 1, panelY + 1, panelX + 4, panelY + HEADER_H - 1, Theme428.ACCENT_GOLD);
        String back = "← Acciones";
        int bw = font.width(back) + 14;
        boolean hb = over(panelX + 10, panelY + 12, bw, 20, mx, my);
        if (hb) Theme428.drawCard(c, panelX + 10, panelY + 12, bw, 20, Theme428.CARD_HOVER, Theme428.BORDER_SUBTLE);
        c.text(font, back, panelX + 17, panelY + 18, hb ? Theme428.TEXT_PRIMARY : Theme428.TEXT_MUTED, false);
        hits.add(new Hit(panelX + 10, panelY + 12, bw, 20, () -> leave(parent)));

        boolean dirty = canEdit && dirty();
        int tx = panelX + 10 + bw + 10;
        String title = nz(pack.name).isBlank() ? "Paquete sin nombre" : pack.name.strip();
        title = Theme428.ellipsize(font, title, panelW - (tx - panelX) - 60);
        c.text(font, title, tx, panelY + 10, Theme428.TEXT_PRIMARY);
        if (dirty) c.text(font, "●", tx + font.width(title) + 5, panelY + 10, Theme428.BRAND, false);
        int cmds = commandCount();
        String sub = (!canEdit ? "Solo lectura" : dirty ? (isNew ? "Nuevo · sin guardar" : "Sin guardar") : "Guardado")
            + " · " + cmds + (cmds == 1 ? " comando" : " comandos");
        int secs = totalSeconds();
        if (secs > 0) sub += " · " + duration(secs) + " en total";
        c.text(font, sub, tx, panelY + 25, dirty ? Theme428.BRAND : Theme428.TEXT_SECONDARY, false);
        drawCloseButton(c, mx, my);
        hits.add(new Hit(panelX + panelW - 28, panelY + 10, 20, 20, () -> leave(null)));

        int x = panelX + 12;
        int w = panelW - 24;
        int py = bodyTop() + 10;

        // Nombre y descripción
        int nameW = Math.max(120, w * 2 / 5);
        name.setBoxBounds(x, py, nameW, 20);
        name.renderBox(c, x, py, nameW, 20, mx, my, delta);
        description.setBoxBounds(x + nameW + 6, py, w - nameW - 6, 20);
        description.renderBox(c, x + nameW + 6, py, w - nameW - 6, 20, mx, my, delta);
        py += 30;

        label(c, "PASOS", x + 2, py);
        String note = "CMD se ejecuta como servidor";
        c.text(font, note, x + w - font.width(note), py, Theme428.TEXT_MUTED, false);
        py += 12;

        drawFooter(c, mx, my);

        // Lista de pasos
        listTop = py;
        listBottom = bodyBottom() - 6;
        int view = listBottom - listTop;
        itemPos.clear();
        int cy = 0;
        for (CommandStep s : pack.commands) {
            int h = s.type == CommandStep.Type.WAIT ? WAIT_H : CMD_H;
            itemPos.add(new int[] {cy, h});
            cy += h + GAP;
        }
        int addY = cy;
        contentH = cy + (canEdit ? ADD_H + 2 : 0);
        if (pack.commands.isEmpty()) contentH = Math.max(contentH, 40 + (canEdit ? ADD_H : 0));

        if (dragFrom >= 0) {
            if (my < listTop + 12) scroll -= 4;
            else if (my > listBottom - 12) scroll += 4;
        }
        scroll = Math.max(0, Math.min(scroll, Math.max(0, contentH - view)));
        int rowW = contentH > view ? w - 8 : w;
        boolean inList = my >= listTop && my < listBottom;

        c.enableScissor(x, listTop, x + w, listBottom);
        int top = listTop - scroll;
        if (pack.commands.isEmpty()) {
            String msg = canEdit ? "Sin pasos · añade un comando o pega varios a la vez" : "Este paquete no tiene pasos.";
            c.centeredText(font, msg, x + w / 2, top + 14, Theme428.TEXT_SECONDARY);
            addY = 34;
        }
        for (int i = 0; i < pack.commands.size(); i++) {
            int ry = top + itemPos.get(i)[0];
            int h = itemPos.get(i)[1];
            if (ry + h <= listTop || ry >= listBottom) continue;
            boolean vis = ry >= listTop && ry + h <= listBottom;
            if (pack.commands.get(i).type == CommandStep.Type.WAIT) drawWait(c, i, x, ry, rowW, vis && inList, mx, my);
            else drawCommand(c, i, x, ry, rowW, vis && inList, mx, my, delta);
        }
        if (dragFrom >= 0) {
            int target = dropIndex(dragMouseY);
            int ly = target < itemPos.size() ? top + itemPos.get(target)[0] - 2 : top + addY - 2;
            c.fill(x, ly, x + rowW, ly + 1, Theme428.TEXT_PRIMARY);
        }
        if (canEdit) {
            int ay = top + addY;
            if (ay + ADD_H > listTop && ay < listBottom) drawAddRow(c, x, ay, mx, my, ay >= listTop && ay + ADD_H <= listBottom && inList);
        }
        c.disableScissor();
        if (contentH > view) Theme428.drawScrollbar(c, x + w - 4, listTop, listBottom, contentH, view, scroll, draggingBar);

        if (menuFor >= 0) drawMenu(c, mx, my);
        else if (suggestor != null && editing >= 0 && stepField.boxY() + 16 > listTop && stepField.boxY() < listBottom) {
            // Ventana de sugerencias debajo del campo; si no cabe, encima.
            int fieldTop = stepField.boxY();
            suggestOffset = fieldTop + 17 + 7 * 12 <= height ? fieldTop + 17 - 72 : fieldTop - 1 - 7 * 12 - 72;
            c.nextStratum();
            c.pose().pushMatrix();
            c.pose().translate(0, suggestOffset);
            suggestor.extractRenderState(c);
            c.pose().popMatrix();
        }
    }

    private void drawFooter(GuiGraphicsExtractor c, int mx, int my) {
        Theme428.drawFooter(c, panelX, bodyBottom(), panelW, panelY + panelH);
        int fy = bodyBottom() + 2;
        int fh = FOOTER_H - 4;
        int left = panelX + 12;
        int right = panelX + panelW - 12;

        if (canEdit) {
            String sv = "Guardar";
            String kb = "Ctrl S";
            int sw = font.width(sv) + 8 + font.width(kb) + 16;
            int sx = right - sw;
            boolean hover = over(sx, fy, sw, fh, mx, my) && menuFor < 0;
            Theme428.drawCard(c, sx, fy, sw, fh, hover ? 0xFF28503A : 0xFF1F3A2A, 0xFF5FD38A);
            c.text(font, sv, sx + 8, fy + (fh - 7) / 2, 0xFFC8F5D8, false);
            c.text(font, kb, sx + 8 + font.width(sv) + 8, fy + (fh - 7) / 2, 0xFF5FD38A, false);
            hits.add(new Hit(sx, fy, sw, fh, this::save));
            right = sx - 4;
        }
        String pr = "▶ Probar";
        int pw = font.width(pr) + 16;
        button(c, right - pw, fy, pw, fh, pr, false, mx, my, this::test);
        right -= pw + 8;

        if (canEdit) {
            String del = confirmDelete ? "¿Seguro? Pulsa otra vez" : "Eliminar";
            int dw = font.width(del) + 16;
            boolean hover = over(left, fy, dw, fh, mx, my) && menuFor < 0;
            Theme428.drawCard(c, left, fy, dw, fh, confirmDelete ? 0xFF5A2229 : hover ? Theme428.CARD_HOVER : Theme428.CARD_BG, RED_DARK);
            c.text(font, del, left + 8, fy + (fh - 7) / 2, 0xFFFF9B95, false);
            deleteHit = new Hit(left, fy, dw, fh, () -> {
                if (confirmDelete) deletePack();
                else confirmDelete = true;
            });
            hits.add(deleteHit);
            left += dw + 8;
        }
        String hint = footer != null ? footer
            : canEdit ? "⠿ arrastra para ordenar · clic en un paso para editarlo" : "Solo lectura · solo los OP pueden editar";
        int color = footer != null ? footerColor : Theme428.TEXT_MUTED;
        if (right - left > 20) c.text(font, Theme428.ellipsize(font, hint, right - left), left, bodyBottom() + 7, color, false);
    }

    private void drawCommand(GuiGraphicsExtractor c, int i, int x, int y, int w, boolean interactive, int mx, int my, float delta) {
        CommandStep s = pack.commands.get(i);
        String warn = editing == i ? "" : check(s.value);
        boolean dragged = dragFrom == i;
        boolean hover = interactive && menuFor < 0 && dragFrom < 0 && over(x, y, w, CMD_H, mx, my);
        int border = !warn.isEmpty() ? RED_DARK : dragged || editing == i ? Theme428.BORDER_BRIGHT : hover ? Theme428.BORDER_BRIGHT : Theme428.BORDER_SUBTLE;
        Theme428.drawCard(c, x, y, w, CMD_H, dragged ? Theme428.CARD_SELECTED : hover ? Theme428.CARD_HOVER : Theme428.CARD_BG, border);

        int ty = y + (CMD_H - 7) / 2;
        int cx = x + 6;
        // ⠿ y número (solo comandos)
        int num = 0;
        for (int k = 0; k <= i; k++) if (pack.commands.get(k).type == CommandStep.Type.COMMAND) num++;
        if (canEdit) {
            boolean hh = interactive && over(x, y, 12, CMD_H, mx, my) && menuFor < 0;
            c.text(font, "⠿", cx, ty, hh || dragged ? Theme428.TEXT_PRIMARY : Theme428.TEXT_MUTED, false);
            if (interactive) hits.add(new Hit(x, y, 14, CMD_H, () -> {
                stopEdit();
                dragFrom = i;
                dragMouseY = my;
            }));
            cx += 10;
        }
        String ns = Integer.toString(num);
        c.text(font, ns, cx, ty, Theme428.TEXT_MUTED, false);
        cx += Math.max(12, font.width(ns) + 5);
        // chip CMD
        Theme428.drawCard(c, cx, y + 4, 26, 12, 0xFF141C28, 0xFF2C4A73);
        c.text(font, "CMD", cx + 13 - font.width("CMD") / 2, y + 6, BLUE, false);
        cx += 32;

        // Botones a la derecha (OP): ▶ y ⋯
        int right = x + w - 4;
        if (canEdit) {
            int mxp = right - 16;
            boolean open = menuFor == i;
            boolean hm = interactive && over(mxp, y + 2, 16, 16, mx, my) && menuFor < 0;
            if (open || hm) Theme428.drawCard(c, mxp, y + 2, 16, 16, Theme428.CARD_HOVER, Theme428.BORDER_SUBTLE);
            c.text(font, "⋯", mxp + (16 - font.width("⋯")) / 2, y + 6, open || hm ? Theme428.TEXT_PRIMARY : Theme428.TEXT_MUTED, false);
            if (interactive) hits.add(new Hit(mxp, y + 2, 16, 16, () -> {
                if (open) closeMenu();
                else {
                    stopEdit();
                    menuFor = i;
                    menuX = mxp + 16;
                    menuY = y + 20;
                }
            }));
            int px = mxp - 4 - 20;
            if (!stripSlash(s.value).isEmpty()) {
                if (interactive) button(c, px, y + 2, 20, 16, "▶", false, mx, my, () -> runStep(i));
                else Theme428.drawCard(c, px, y + 2, 20, 16, Theme428.CARD_BG, Theme428.BORDER_SUBTLE);
            }
            right = px - 6;
        }
        if (!warn.isEmpty()) {
            String wt = "⚠ " + warn;
            int ww = Math.min(font.width(wt), (right - cx) / 2);
            c.text(font, Theme428.ellipsize(font, wt, ww), right - ww, ty, RED, false);
            right -= ww + 6;
        }

        if (editing == i) {
            stepField.setBoxBounds(cx - 4, y + 2, right - cx + 4, 16);
            stepField.renderBox(c, cx - 4, y + 2, right - cx + 4, 16, mx, my, delta);
        } else {
            String v = stripSlash(s.value);
            if (v.isEmpty()) c.text(font, canEdit ? "(vacío · clic para escribir)" : "(vacío)", cx, ty, Theme428.TEXT_MUTED, false);
            else drawHighlighted(c, "/" + v, cx, ty, right - cx);
            if (canEdit && interactive) hits.add(new Hit(cx - 4, y, right - cx + 4, CMD_H, () -> startEdit(i)));
        }
    }

    /** Raíz del comando en violeta, selectores en azul; recorta por la derecha. */
    private void drawHighlighted(GuiGraphicsExtractor c, String cmd, int x, int y, int maxW) {
        String[] parts = cmd.split(" ", -1);
        int cx = x;
        for (int k = 0; k < parts.length; k++) {
            String t = (k > 0 ? " " : "") + parts[k];
            int color = k == 0 ? VIOLET : parts[k].startsWith("@") ? BLUE : Theme428.TEXT_PRIMARY;
            int tw = font.width(t);
            if (cx + tw > x + maxW) {
                String rest = String.join(" ", java.util.Arrays.copyOfRange(parts, k, parts.length));
                c.text(font, Theme428.ellipsize(font, (k > 0 ? " " : "") + rest, x + maxW - cx), cx, y, color, false);
                return;
            }
            c.text(font, t, cx, y, color, false);
            cx += tw;
        }
    }

    /** Una espera válida va de 0 a 3600 segundos, como exige el guardado. */
    private static boolean validWait(@Nullable String value) {
        String v = nz(value).strip();
        return v.matches("\\d{1,4}") && Integer.parseInt(v) <= 3600;
    }

    private void drawWait(GuiGraphicsExtractor c, int i, int x, int y, int w, boolean interactive, int mx, int my) {
        CommandStep s = pack.commands.get(i);
        int cx = x + 34;
        if (editing == i) {
            String hint = "s · Enter para aceptar";
            boolean editValid = validWait(stepField.getValue());
            int fieldX = cx + 10, fieldW = 40, hintX = fieldX + fieldW + 6;
            // El recuadro rojo sobresale 1 px por arriba y por abajo para que el campo no tape su borde.
            if (!editValid) Theme428.drawCard(c, cx - 4, y - 1, hintX + font.width(hint) + 4 - (cx - 4), WAIT_H + 2, RED_DARK, RED);
            c.text(font, "⏱", cx, y + 3, editValid ? Theme428.BRAND : Theme428.TEXT_PRIMARY, false);
            stepField.setBoxBounds(fieldX, y, fieldW, WAIT_H);
            stepField.renderBox(c, fieldX, y, fieldW, WAIT_H, mx, my, 0);
            c.text(font, hint, hintX, y + 3, editValid ? Theme428.TEXT_MUTED : Theme428.TEXT_PRIMARY, false);
            return;
        }
        boolean valid = validWait(s.value);
        String label = "⏱ " + (valid ? duration(Integer.parseInt(s.value.strip())) : nz(s.value).strip() + " s?");
        int cw = font.width(label) + 10;
        boolean hover = interactive && menuFor < 0 && dragFrom < 0 && over(cx, y, cw, WAIT_H, mx, my);
        int bc = valid ? Theme428.BRAND_BORDER : RED;
        Theme428.drawCard(c, cx, y + 1, cw, WAIT_H - 2, !valid ? RED_DARK : hover ? Theme428.BRAND_BG : Theme428.BRAND_BG_DIM, hover ? Theme428.BRAND : bc);
        c.text(font, label, cx + 5, y + 3, valid ? Theme428.BRAND : Theme428.TEXT_PRIMARY, false);
        if (canEdit && interactive) {
            hits.add(new Hit(cx, y, cw, WAIT_H, () -> startEdit(i)));
            boolean rowHover = menuFor < 0 && dragFrom < 0 && over(x, y, w, WAIT_H, mx, my);
            if (rowHover) {
                int xx = cx + cw + 4;
                boolean hx = over(xx, y, 12, WAIT_H, mx, my);
                c.text(font, "×", xx + 3, y + 3, hx ? RED : Theme428.TEXT_MUTED, false);
                hits.add(new Hit(xx, y, 12, WAIT_H, () -> remove(i)));
            }
        }
    }

    private void drawAddRow(GuiGraphicsExtractor c, int x, int y, int mx, int my, boolean interactive) {
        int cx = x;
        String[] labels = {"+ Comando", "+ Espera"};
        Runnable[] actions = {this::addCommand, () -> addWait(pack.commands.size())};
        for (int k = 0; k < labels.length; k++) {
            int bw = font.width(labels[k]) + 14;
            button(c, cx, y, bw, ADD_H, labels[k], false, mx, my, interactive ? actions[k] : null);
            cx += bw + 4;
        }
        String paste = "Pegar varios…";
        int pw = font.width(paste) + 14;
        boolean hp = interactive && over(cx, y, pw, ADD_H, mx, my) && menuFor < 0;
        c.text(font, paste, cx + 7, y + (ADD_H - 7) / 2, hp ? Theme428.TEXT_PRIMARY : Theme428.TEXT_MUTED, false);
        if (interactive) hits.add(new Hit(cx, y, pw, ADD_H, this::pasteMany));
        if (hp) {
            String tip = "Pega del portapapeles, un comando por línea";
            c.text(font, tip, cx + pw + 4, y + (ADD_H - 7) / 2, Theme428.TEXT_MUTED, false);
        }
    }

    private List<MenuItem> menuItems(int i) {
        List<MenuItem> items = new ArrayList<>();
        CommandStep s = pack.commands.get(i);
        boolean cmd = s.type == CommandStep.Type.COMMAND;
        items.add(new MenuItem("Editar", false, () -> startEdit(i)));
        items.add(new MenuItem("Duplicar", false, () -> { closeMenu(); duplicate(i); }));
        if (i > 0) items.add(new MenuItem("Subir", false, () -> { closeMenu(); move(i, i - 1); }));
        if (i < pack.commands.size() - 1) items.add(new MenuItem("Bajar", false, () -> { closeMenu(); move(i, i + 1); }));
        items.add(new MenuItem("Añadir espera debajo", false, () -> { closeMenu(); addWait(i + 1); }));
        items.add(new MenuItem(cmd ? "Convertir en espera" : "Convertir en comando", false, () -> { closeMenu(); toggleType(i); }));
        items.add(new MenuItem("Borrar paso", true, () -> { closeMenu(); remove(i); }));
        return items;
    }

    private void drawMenu(GuiGraphicsExtractor c, int mx, int my) {
        List<MenuItem> items = menuItems(menuFor);
        int mw = 0;
        for (MenuItem it : items) mw = Math.max(mw, font.width(it.text));
        mw += 16;
        int mh = items.size() * MENU_ROW_H + 4;
        int x = Math.max(panelX + 6, menuX - mw);
        int y = menuY;
        if (y + mh > panelY + panelH - 4) y = Math.max(panelY + 4, menuY - 24 - mh);
        c.nextStratum();
        Theme428.drawCard(c, x, y, mw, mh, Theme428.HEADER_BG, Theme428.BORDER_BRIGHT);
        for (int k = 0; k < items.size(); k++) {
            MenuItem it = items.get(k);
            int ry = y + 2 + k * MENU_ROW_H;
            boolean hover = over(x, ry, mw, MENU_ROW_H, mx, my);
            if (hover) c.fill(x + 1, ry, x + mw - 1, ry + MENU_ROW_H, it.danger ? 0xFF5A2229 : Theme428.CARD_SELECTED);
            if (it.danger && k > 0) c.fill(x + 4, ry, x + mw - 4, ry + 1, Theme428.BORDER_SUBTLE);
            int color = it.danger ? 0xFFFCA5A5 : hover ? Theme428.TEXT_PRIMARY : Theme428.TEXT_SECONDARY;
            c.text(font, it.text, x + 8, ry + 4, color, false);
            menuHits.add(new Hit(x, ry, mw, MENU_ROW_H, it.action));
        }
        menuHits.add(new Hit(x, y, mw, mh, () -> {}));
    }

    private void closeMenu() {
        menuFor = -1;
    }

    /** Índice donde caería el paso arrastrado según la y del ratón. */
    private int dropIndex(int my) {
        int top = listTop - scroll;
        for (int k = 0; k < itemPos.size(); k++) {
            int[] p = itemPos.get(k);
            if (my < top + p[0] + p[1] / 2) return k;
        }
        return itemPos.size();
    }

    // ---------------------------------------------------------------- entrada

    @Override
    public boolean mouseClicked(MouseButtonEvent event428, boolean doubleClick428) {
        double mx = event428.x(), my = event428.y(); int button = MouseButtons428.classic(event428);
        if (menuFor >= 0) {
            if (button == 0) {
                for (Hit h : List.copyOf(menuHits)) {
                    if (h.contains(mx, my)) {
                        h.action().run();
                        return true;
                    }
                }
            }
            closeMenu();
            return true;
        }
        if (suggestor != null && suggestor.mouseClicked(new MouseButtonEvent(mx, my - suggestOffset, event428.buttonInfo()))) return true;
        boolean wasConfirmDelete = confirmDelete;
        confirmDelete = false;
        if (button == 0 && contentH > listBottom - listTop && mx >= panelX + panelW - 20 && mx < panelX + panelW - 6 && my >= listTop && my < listBottom) {
            draggingBar = true;
            dragTo(my);
            return true;
        }
        // Clic fuera del paso que se está editando: se cierra la edición (el valor ya está escrito).
        if (editing >= 0) {
            int bx = stepField.boxX(), by = stepField.boxY();
            boolean inside = mx >= bx && mx < bx + stepField.getWidth() + 12 && my >= by && my < by + 16;
            if (!inside) stopEdit();
            else return super.mouseClicked(event428, doubleClick428);
        }
        if (button == 0) {
            for (Hit h : List.copyOf(hits)) {
                if (h.contains(mx, my)) {
                    if (getFocused() == name || getFocused() == description) {
                        getFocused().setFocused(false);
                        setFocused(null);
                    }
                    if (h == deleteHit) confirmDelete = wasConfirmDelete; // el propio botón decide
                    h.action().run();
                    return true;
                }
            }
        }
        return super.mouseClicked(event428, doubleClick428);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event428, double dx, double dy) {
        double mx = event428.x(), my = event428.y(); int button = MouseButtons428.classic(event428);
        if (button == 0 && dragFrom >= 0) {
            dragMouseY = (int) my;
            return true;
        }
        if (draggingBar && button == 0) {
            dragTo(my);
            return true;
        }
        return super.mouseDragged(event428, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event428) {
        double mx = event428.x(), my = event428.y(); int button = MouseButtons428.classic(event428);
        if (button == 0 && dragFrom >= 0) {
            int target = dropIndex((int) my);
            int from = dragFrom;
            dragFrom = -1;
            if (target > from) target--;
            move(from, target);
            return true;
        }
        if (button == 0 && draggingBar) {
            draggingBar = false;
            return true;
        }
        return super.mouseReleased(event428);
    }

    private void dragTo(double my) {
        int view = listBottom - listTop;
        int max = Math.max(0, contentH - view);
        if (max == 0) return;
        int bar = Math.max(22, view * view / Math.max(1, contentH));
        double f = (my - listTop - bar / 2.0) / Math.max(1.0, view - bar);
        scroll = (int) Math.round(Math.max(0, Math.min(1, f)) * max);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double h, double v) {
        if (suggestor != null && suggestor.isVisible() && suggestor.mouseScrolled(v)) return true;
        if (v != 0) {
            closeMenu();
            scroll = Math.max(0, scroll - (int) Math.signum(v) * 24);
            return true;
        }
        return super.mouseScrolled(mx, my, h, v);
    }

    @Override
    public boolean keyPressed(KeyEvent event428) {
        int keyCode = event428.key(), scanCode = event428.keycode(), modifiers = event428.modifiers();
        if (suggestor != null && editing >= 0 && suggestor.keyPressed(event428)) return true;
        if (keyCode == InputConstants.KEY_ESCAPE) {
            if (menuFor >= 0) closeMenu();
            else if (editing >= 0) stopEdit();
            else if (getFocused() == name || getFocused() == description) {
                getFocused().setFocused(false);
                setFocused(null);
            } else leave(parent);
            return true;
        }
        if (canEdit && keyCode == InputConstants.KEY_S && net.minecraft.client.Minecraft.getInstance().hasControlDown()) {
            save();
            return true;
        }
        if (editing >= 0 && (keyCode == InputConstants.KEY_RETURN || keyCode == InputConstants.KEY_NUMPADENTER)) {
            stopEdit();
            return true;
        }
        return super.keyPressed(event428);
    }
}
