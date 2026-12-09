package smp.carpet428.client;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.EditBoxWidget;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;
import smp.carpet428.client.ui.Theme428;
import smp.carpet428.client.ui.UiButton;
import smp.carpet428.client.ui.UiScreen;
import smp.carpet428.client.ui.UiTextField;
import smp.carpet428.guides.GuideDocument;
import smp.carpet428.motd.MotdMarkup;

/**
 * Biblioteca de guías. El formato es el del MOTD (\gold, \bold…) más un poco de markdown:
 * "# título", "---", "- lista", **negrita**, `código` y una línea "@categoria: Nombre" para agruparlas.
 */
public final class GuideScreen extends UiScreen {
    private static final Gson GSON = new Gson();
    private static final Type TYPE = new TypeToken<List<GuideDocument>>() {}.getType();
    private static final int SIDEBAR_W = 160;
    private static final int SIDEBAR_ROW_H = 22;
    private static final int GROUP_ROW_H = 16;
    private static final int LINE_H = 11;
    private static final int INDEX_W = 120;
    private static final int HIGHLIGHT = 0x40FFFFFF;

    private static final Pattern CATEGORY = Pattern.compile("(?i)^\\s*@(categor[ií]a|category)\\s*:\\s*(.+?)\\s*$");
    private static final Pattern RULE = Pattern.compile("^\\s*(-{3,}|={3,}|_{3,}|—{2,})\\s*$");
    private static final Pattern HEADING = Pattern.compile("^\\s*(#{1,3})\\s+(.*)$");
    private static final Pattern BOLD_PREFIX = Pattern.compile("^(\\\\[a-z_]+)*\\\\bold");
    private static final Pattern BULLET = Pattern.compile("^(\\s*)[-*]\\s+");
    private static final Pattern MD_BOLD = Pattern.compile("\\*\\*(.+?)\\*\\*");
    private static final Pattern MD_CODE = Pattern.compile("`([^`]+)`");
    private static final Pattern TOKEN = Pattern.compile("\\\\(black|dark_blue|dark_green|dark_aqua|dark_red|dark_purple|gold|gray|dark_gray|blue|green|aqua|red|light_purple|yellow|white|bold|italic|underline|strikethrough|obfuscated|reset)");

    private List<GuideDocument> guides;
    private boolean canEdit, editing, helpOpen, dirty;
    private int selected;
    private double sidebarScroll, targetSidebarScroll;
    private double readerScroll, targetReaderScroll;
    private boolean draggingReaderScrollbar;

    private UiTextField searchField;
    private UiTextField titleField;
    private EditBoxWidget editor;
    private UiButton renameButton, refreshButton, deleteButton, helpButton;
    private UiButton esButton, enButton;
    private long saveAt, refreshEnableAt;
    private String currentLang = "es";
    private @Nullable String flash;
    private long flashUntil;

    // ---- Modelo del lector (se recalcula solo si cambia la guía, el ancho o la búsqueda) ----
    private enum Kind { TEXT, HEADING, RULE }

    private record Line(OrderedText text, Kind kind, int source, @Nullable String command, boolean match) {}

    private record Heading(String title, int line, int level) {}

    private record Model(List<Line> lines, List<Heading> headings, boolean showIndex, int firstMatch) {}

    private record Row(int guide, @Nullable String group, int y, int h, int matches) {}

    private record Hit(int x, int y, int w, int h, Runnable action, @Nullable String tip) {
        boolean contains(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }

    private @Nullable Model model;
    private @Nullable String modelKey;
    private final List<Row> rows = new ArrayList<>();
    private final List<Hit> readerHits = new ArrayList<>();
    private int sidebarContentH;

    public GuideScreen(String json, boolean canEdit, String lang) {
        super(Text.literal("Guias"));
        guides = decode(json);
        this.canEdit = canEdit;
        this.currentLang = lang;
    }

    public void replaceData(String json, boolean canEdit, String lang) {
        if (editing && dirty) return;
        if (!lang.equals(currentLang)) return;
        String selectedTitle = current() == null ? null : current().title;
        guides = decode(json);
        this.canEdit = canEdit;
        model = null;
        if (selectedTitle != null) {
            for (int i = 0; i < guides.size(); i++) {
                if (guides.get(i).title.equals(selectedTitle)) {
                    selected = i;
                    return;
                }
            }
        }
        selected = Math.min(selected, Math.max(0, guides.size() - 1));
    }

    @Override
    protected void init() {
        build();
    }

    private void layoutPanel() {
        computePanel(Math.min(720, (int) (width * 0.82)), Math.min(440, (int) (height * 0.82)));
    }

    private void build() {
        String prevFilter = searchField != null ? searchField.getText() : "";
        clearChildren();
        editor = null;
        titleField = null;
        renameButton = null;
        refreshButton = null;
        deleteButton = null;
        helpButton = null;
        model = null;

        layoutPanel();

        // Idioma junto a la ×, para que no choque con el título ni con "← Menú".
        int langX = panelX + panelW - 36 - 58;
        esButton = UiButton.secondary(langX, panelY + 11, 28, 22, "ES", b -> switchLang("es"));
        enButton = UiButton.secondary(langX + 30, panelY + 11, 28, 22, "EN", b -> switchLang("en"));
        esButton.setVariant(currentLang.equals("es") ? UiButton.Variant.PRIMARY : UiButton.Variant.SECONDARY);
        enButton.setVariant(currentLang.equals("en") ? UiButton.Variant.PRIMARY : UiButton.Variant.SECONDARY);
        addDrawableChild(esButton);
        addDrawableChild(enButton);

        searchField = new UiTextField(textRenderer, panelX + 8, panelY + 52, SIDEBAR_W - 16, 18,
            currentLang.equals("en") ? "Search guides…  ( / )" : "Buscar en guías…  ( / )");
        searchField.setMaxLength(64);
        searchField.setText(prevFilter);
        searchField.setChangedListener(s -> {
            targetSidebarScroll = 0;
            sidebarScroll = 0;
            model = null;
            jumpToFirstMatch();
        });
        addDrawableChild(searchField);

        int contentX = panelX + SIDEBAR_W + 10;
        int contentW = panelW - SIDEBAR_W - 22;
        int footerY = panelY + panelH - 28;

        if (editing && canEdit) {
            if (current() != null) {
                titleField = new UiTextField(textRenderer, contentX, panelY + 52, contentW - 30, 20, "Título de la guía");
                titleField.setText(current().title);
                titleField.setMaxLength(64);
                addDrawableChild(titleField);

                renameButton = UiButton.success(contentX + contentW - 24, panelY + 52, 24, 20, "✓", b -> {
                    if (current() != null && !titleField.getText().trim().equals(current().title)) {
                        GuideRequest.send("rename", current().title, titleField.getText().trim(), currentLang);
                    }
                });
                renameButton.active = false;
                addDrawableChild(renameButton);

                int editorH = panelH - 118;
                editor = EditBoxWidget.builder().x(contentX).y(panelY + 78).hasOverlay(false)
                    .build(textRenderer, contentW, Math.max(80, editorH), Text.literal("Texto de guia"));
                editor.setText(current().markdown);
                editor.setMaxLength(100_000);
                editor.setChangeListener(v -> {
                    dirty = true;
                    saveAt = System.currentTimeMillis() + 700;
                });
                addDrawableChild(editor);

                helpButton = UiButton.secondary(panelX + 36, footerY, 22, 20, "?", b -> helpOpen = !helpOpen);
                addDrawableChild(helpButton);

                deleteButton = UiButton.danger(panelX + 62, footerY, 22, 20, "×", b -> {
                    if (hasShiftDown() && current() != null) {
                        GuideRequest.send("delete", current().title, "", currentLang);
                    }
                });
                deleteButton.active = false;
                addDrawableChild(deleteButton);
            }

            addDrawableChild(UiButton.primary(panelX + 10, footerY, 22, 20, "+",
                b -> GuideRequest.send("create", "Guia nueva", "", currentLang)));

            addDrawableChild(UiButton.secondary(panelX + panelW - 86, footerY, 74, 20, "Leer", b -> {
                editing = false;
                helpOpen = false;
                build();
            }));
        } else if (canEdit) {
            refreshButton = UiButton.secondary(panelX + panelW - 166, footerY, 76, 20, "Refrescar", b -> {
                b.active = false;
                b.setFocused(false);
                refreshEnableAt = System.currentTimeMillis() + 150;
                GuideRequest.send("reload", "", "", currentLang);
            });
            addDrawableChild(refreshButton);
            addDrawableChild(UiButton.primary(panelX + panelW - 84, footerY, 72, 20, "Editar", b -> {
                editing = true;
                build();
            }));
        }
    }

    private void switchLang(String lang) {
        if (currentLang.equals(lang)) return;
        currentLang = lang;
        GuideRequest.send("reload", "", "", currentLang);
        build();
    }

    private GuideDocument current() {
        return guides.isEmpty() ? null : guides.get(Math.max(0, Math.min(selected, guides.size() - 1)));
    }

    private String query() {
        return searchField != null ? searchField.getText().trim().toLowerCase(Locale.ROOT) : "";
    }

    // ---- Texto: categorías, limpieza de formato y coincidencias ----

    private static @Nullable String category(GuideDocument g) {
        if (g.markdown == null) return null;
        for (String raw : g.markdown.split("\\R", 12)) {
            Matcher m = CATEGORY.matcher(raw);
            if (m.matches()) return m.group(2);
        }
        return null;
    }

    /** Texto sin tokens de formato ni marcas de markdown, para buscar y para el índice. */
    private static String plain(String raw) {
        String s = TOKEN.matcher(raw).replaceAll("");
        s = s.replace("**", "").replace("`", "");
        Matcher h = HEADING.matcher(s);
        if (h.matches()) s = h.group(2);
        return s.trim();
    }

    private static int contentMatches(GuideDocument g, String q) {
        if (q.isEmpty() || g.markdown == null) return 0;
        int n = 0;
        for (String raw : g.markdown.split("\\R")) {
            if (CATEGORY.matcher(raw).matches()) continue;
            if (plain(raw).toLowerCase(Locale.ROOT).contains(q)) n++;
        }
        return n;
    }

    private List<Integer> filteredIndices() {
        String q = query();
        List<Integer> out = new ArrayList<>();
        for (int i = 0; i < guides.size(); i++) {
            GuideDocument g = guides.get(i);
            if (q.isEmpty() || g.title.toLowerCase(Locale.ROOT).contains(q) || contentMatches(g, q) > 0) out.add(i);
        }
        return out;
    }

    /** Primer comando de la línea: `/algo` entre comillas invertidas, o la línea entera si empieza por "/". */
    private static @Nullable String command(String raw) {
        Matcher m = MD_CODE.matcher(raw);
        while (m.find()) {
            String code = TOKEN.matcher(m.group(1)).replaceAll("").trim();
            if (code.startsWith("/") && code.length() > 1) return code;
        }
        String p = plain(raw);
        if (p.startsWith("- ") || p.startsWith("* ")) p = p.substring(2).trim();
        if (p.startsWith("/") && p.length() > 1 && Character.isLetter(p.charAt(1))) {
            int cut = p.indexOf(" — ");
            if (cut < 0) cut = p.indexOf(" - ");
            return (cut > 0 ? p.substring(0, cut) : p).trim();
        }
        return null;
    }

    /** Traduce el poco markdown admitido a tokens del MOTD. */
    private static String toMarkup(String raw) {
        String s = raw;
        Matcher b = BULLET.matcher(s);
        if (b.find()) s = b.group(1) + "• " + s.substring(b.end());
        s = MD_BOLD.matcher(s).replaceAll("\\\\bold$1\\\\reset");
        s = MD_CODE.matcher(s).replaceAll("\\\\aqua$1\\\\reset");
        return s;
    }

    private int readerTextW(boolean showIndex) {
        return readerW() - 10 - (showIndex ? INDEX_W + 12 : 0);
    }

    private Model model() {
        GuideDocument g = current();
        String q = query();
        String key = (g == null ? "" : g.title + "\u0000" + g.markdown) + "\u0000" + readerW() + "\u0000" + q;
        if (model != null && key.equals(modelKey)) return model;
        modelKey = key;
        List<Line> lines = new ArrayList<>();
        List<Heading> headings = new ArrayList<>();
        int firstMatch = -1;
        if (g == null) return model = new Model(lines, headings, false, -1);

        String[] raws = g.markdown.split("\\R", -1);
        int headingCount = 0;
        for (String raw : raws) if (HEADING.matcher(raw).matches() || BOLD_PREFIX.matcher(raw.trim()).find()) headingCount++;
        boolean showIndex = headingCount >= 2 && readerW() >= 380;
        int textW = Math.max(40, readerTextW(showIndex));
        int chipW = textRenderer.getWidth("Copiar") + 10;

        for (int src = 0; src < raws.length; src++) {
            String raw = raws[src];
            if (CATEGORY.matcher(raw).matches()) continue;
            boolean match = !q.isEmpty() && plain(raw).toLowerCase(Locale.ROOT).contains(q);
            if (match && firstMatch < 0) firstMatch = lines.size();
            if (RULE.matcher(raw).matches()) {
                lines.add(new Line(OrderedText.EMPTY, Kind.RULE, src, null, false));
                continue;
            }
            Matcher h = HEADING.matcher(raw);
            if (h.matches() || BOLD_PREFIX.matcher(raw.trim()).find()) {
                int level = h.matches() ? h.group(1).length() : 2;
                String body = h.matches() ? "\\bold" + (level == 1 ? "\\white" : "") + toMarkup(h.group(2)) : toMarkup(raw);
                String title = plain(raw);
                if (!title.isEmpty()) headings.add(new Heading(title, lines.size(), level));
                for (OrderedText t : textRenderer.wrapLines(MotdMarkup.parse(body), textW)) {
                    lines.add(new Line(t, Kind.HEADING, src, null, match));
                }
                continue;
            }
            String cmd = command(raw);
            List<OrderedText> wrapped = textRenderer.wrapLines(MotdMarkup.parse(toMarkup(raw)), cmd != null ? textW - chipW - 4 : textW);
            if (wrapped.isEmpty()) {
                lines.add(new Line(OrderedText.EMPTY, Kind.TEXT, src, null, match));
                continue;
            }
            for (int i = 0; i < wrapped.size(); i++) {
                lines.add(new Line(wrapped.get(i), Kind.TEXT, src, i == 0 ? cmd : null, match));
            }
        }
        return model = new Model(lines, headings, showIndex, firstMatch);
    }

    private void jumpToFirstMatch() {
        if (editing || current() == null || query().isEmpty()) return;
        Model m = model();
        if (m.firstMatch >= 0) {
            targetReaderScroll = Math.max(0, Math.min(maxReaderScroll(), m.firstMatch - 1));
        }
    }

    @Override
    public void tick() {
        if (refreshButton != null && !refreshButton.active && System.currentTimeMillis() >= refreshEnableAt) {
            refreshButton.active = true;
        }
        if (dirty && editor != null && System.currentTimeMillis() >= saveAt && current() != null) {
            GuideRequest.send("save", current().title, editor.getText(), currentLang);
            dirty = false;
        }
    }

    private int sidebarTop() { return panelY + 76; }
    private int sidebarBottom() { return panelY + panelH - 40; }

    private int readerTop() { return panelY + 52; }
    private int readerBottom() { return panelY + panelH - 42; }
    private int readerX() { return panelX + SIDEBAR_W + 12; }
    private int readerW() { return panelW - SIDEBAR_W - 32; }

    @Override
    public void render(DrawContext c, int mx, int my, float d) {
        layoutPanel();
        renderBackground(c, mx, my, d);

        boolean en = currentLang.equals("en");
        String headerTitle = en ? "GUIDES" : "GUÍAS";
        String subTitle;
        if (current() != null) {
            String cat = category(current());
            subTitle = (cat != null ? cat + "  ›  " : "") + current().title;
        } else {
            subTitle = guides.size() + (en ? " guides" : " guías");
        }
        drawWindowFrame(c, headerTitle, Theme428.ellipsize(textRenderer, subTitle, panelW - 250));
        drawCloseButton(c, mx, my);

        // Barra lateral
        c.fill(panelX + 1, panelY + 44, panelX + SIDEBAR_W, panelY + panelH - 36, Theme428.SIDEBAR_BG);
        c.fill(panelX + SIDEBAR_W, panelY + 44, panelX + SIDEBAR_W + 1, panelY + panelH - 36, Theme428.BORDER_SUBTLE);
        renderSidebar(c, mx, my, d);

        // Lector o editor
        readerHits.clear();
        if (!editing && current() != null) renderReader(c, mx, my, d);
        else if (!editing) {
            c.drawText(textRenderer, en ? "No guides yet." : "Todavía no hay guías.", readerX(), readerTop() + 4, Theme428.TEXT_MUTED, false);
        }

        Theme428.drawFooter(c, panelX, panelY + panelH - 36, panelW, panelY + panelH);

        if (editing && canEdit) {
            if (renameButton != null && titleField != null && current() != null) {
                renameButton.active = !titleField.getText().trim().isEmpty() && !titleField.getText().trim().equals(current().title);
            }
            if (deleteButton != null) {
                deleteButton.active = hasShiftDown();
            }
            String statusText = dirty ? "Guardando…" : "Guardado";
            int statusBg = dirty ? 0xFF2D2514 : 0xFF152920;
            int statusFg = dirty ? Theme428.ACCENT_GOLD : Theme428.ACCENT_GREEN;
            Theme428.drawBadge(c, textRenderer, panelX + SIDEBAR_W + 12, panelY + panelH - 25, statusText, statusBg, statusFg);
        } else {
            String hint;
            int color = Theme428.TEXT_MUTED;
            if (flash != null && System.currentTimeMillis() < flashUntil) {
                hint = flash;
                color = Theme428.TEXT_PRIMARY;
            } else if (!query().isEmpty()) {
                int n = current() != null ? contentMatches(current(), query()) : 0;
                hint = n + (n == 1 ? " coincidencia en esta guía" : " coincidencias en esta guía") + "  ·  Enter: siguiente";
                color = Theme428.TEXT_SECONDARY;
            } else {
                hint = "Rueda o ↑↓ para leer  ·  / buscar  ·  Esc cerrar";
            }
            int maxW = (canEdit ? panelW - 190 : panelW - 24);
            c.drawText(textRenderer, Theme428.ellipsize(textRenderer, hint, maxW), panelX + 12, panelY + panelH - 22, color, false);
        }

        if (searchField != null) {
            searchField.renderBox(c, panelX + 8, panelY + 52, SIDEBAR_W - 16, 18, mx, my, d);
        }
        if (titleField != null) {
            titleField.renderBox(c, titleField.boxX(), titleField.boxY(), (panelW - SIDEBAR_W - 22) - 30, 20, mx, my, d);
        }
        super.render(c, mx, my, d);

        if (editing && canEdit && helpOpen) {
            renderHelp(c);
        }
        renderTooltips(c, mx, my);
    }

    private void renderSidebar(DrawContext c, int mx, int my, float d) {
        List<Integer> visibleIdx = filteredIndices();
        String q = query();
        int sTop = sidebarTop();
        int sBottom = sidebarBottom();

        // Filas: agrupadas por categoría si alguna guía la tiene; si no, lista plana como siempre.
        rows.clear();
        Map<String, List<Integer>> groups = new LinkedHashMap<>();
        boolean anyCategory = false;
        for (int idx : visibleIdx) {
            String cat = category(guides.get(idx));
            if (cat != null) anyCategory = true;
            groups.computeIfAbsent(cat == null ? "" : cat, k -> new ArrayList<>()).add(idx);
        }
        int y = 0;
        if (anyCategory && groups.containsKey("")) {
            List<Integer> general = groups.remove("");
            Map<String, List<Integer>> ordered = new LinkedHashMap<>();
            ordered.put("", general);
            ordered.putAll(groups);
            groups = ordered;
        }
        for (Map.Entry<String, List<Integer>> e : groups.entrySet()) {
            if (anyCategory) {
                String name = e.getKey().isEmpty() ? "General" : e.getKey();
                rows.add(new Row(-1, name.toUpperCase(Locale.ROOT), y, GROUP_ROW_H, 0));
                y += GROUP_ROW_H;
            }
            for (int idx : e.getValue()) {
                rows.add(new Row(idx, null, y, SIDEBAR_ROW_H, q.isEmpty() ? 0 : contentMatches(guides.get(idx), q)));
                y += SIDEBAR_ROW_H;
            }
        }
        sidebarContentH = y;
        int maxSidebarScroll = Math.max(0, sidebarContentH - (sBottom - sTop));
        targetSidebarScroll = Math.max(0, Math.min(targetSidebarScroll, maxSidebarScroll));
        sidebarScroll += (targetSidebarScroll - sidebarScroll) * Math.min(1.0, d * 0.45 + 0.25);

        if (guides.isEmpty()) {
            c.drawText(textRenderer, "Sin guías.", panelX + 12, sTop + 8, Theme428.TEXT_MUTED, false);
            return;
        }
        if (visibleIdx.isEmpty()) {
            c.drawText(textRenderer, "Sin coincidencias.", panelX + 12, sTop + 8, Theme428.TEXT_MUTED, false);
            return;
        }
        c.enableScissor(panelX + 2, sTop, panelX + SIDEBAR_W - 1, sBottom);
        for (Row row : rows) {
            int ry = sTop + row.y - (int) Math.round(sidebarScroll);
            if (ry + row.h < sTop || ry > sBottom) continue;
            if (row.group != null) {
                c.drawText(textRenderer, row.group, panelX + 9, ry + 6, Theme428.TEXT_MUTED, false);
                continue;
            }
            int idx = row.guide;
            boolean isSelected = idx == selected;
            boolean hover = mx >= panelX + 4 && mx < panelX + SIDEBAR_W - 4 && my >= ry && my < ry + SIDEBAR_ROW_H - 2
                && my >= sTop && my < sBottom;
            if (isSelected) {
                c.fill(panelX + 4, ry, panelX + SIDEBAR_W - 4, ry + SIDEBAR_ROW_H - 2, Theme428.CARD_SELECTED);
                c.fill(panelX + 4, ry, panelX + 7, ry + SIDEBAR_ROW_H - 2, Theme428.ACCENT_GOLD);
            } else if (hover) {
                c.fill(panelX + 4, ry, panelX + SIDEBAR_W - 4, ry + SIDEBAR_ROW_H - 2, Theme428.CARD_HOVER);
            }

            int right = panelX + SIDEBAR_W - 8;
            if (canEdit && editing) {
                int upX = panelX + SIDEBAR_W - 28;
                int dnX = panelX + SIDEBAR_W - 16;
                c.drawText(textRenderer, "▲", upX, ry + 6, idx > 0 ? Theme428.TEXT_SECONDARY : Theme428.TEXT_MUTED, false);
                c.drawText(textRenderer, "▼", dnX, ry + 6, idx < guides.size() - 1 ? Theme428.TEXT_SECONDARY : Theme428.TEXT_MUTED, false);
                right = upX - 4;
            } else if (row.matches > 0) {
                String n = String.valueOf(row.matches);
                int nw = textRenderer.getWidth(n);
                c.drawText(textRenderer, n, right - nw, ry + 6, Theme428.TEXT_MUTED, false);
                right -= nw + 6;
            }
            String title = Theme428.ellipsize(textRenderer, guides.get(idx).title, right - (panelX + 11));
            c.drawTextWithShadow(textRenderer, title, panelX + 11, ry + 6, isSelected ? Theme428.TEXT_PRIMARY : Theme428.TEXT_SECONDARY);
        }
        c.disableScissor();
        Theme428.drawScrollbar(c, panelX + SIDEBAR_W - 5, sTop, sBottom, sidebarContentH, sBottom - sTop, sidebarScroll, false);
    }

    private void renderReader(DrawContext c, int mx, int my, float d) {
        int rTop = readerTop();
        int rBottom = readerBottom();
        int rX = readerX();
        int rW = readerW();
        Model m = model();
        Theme428.drawCard(c, rX - 6, rTop - 4, rW + 12, rBottom - rTop + 8, Theme428.CARD_ALT_BG, Theme428.BORDER_SUBTLE);
        int textW = readerTextW(m.showIndex);

        int viewLines = Math.max(1, (rBottom - rTop) / LINE_H);
        int maxReaderScroll = Math.max(0, m.lines.size() - viewLines);
        targetReaderScroll = Math.max(0, Math.min(targetReaderScroll, maxReaderScroll));
        readerScroll += (targetReaderScroll - readerScroll) * Math.min(1.0, d * 0.45 + 0.25);
        readerScroll = Math.max(0, Math.min(readerScroll, maxReaderScroll));

        c.enableScissor(rX - 2, rTop, rX + textW + 4, rBottom);
        int startLine = (int) Math.floor(readerScroll);
        int fracPx = (int) Math.round((readerScroll - startLine) * LINE_H);
        for (int i = startLine; i < m.lines.size() && (i - startLine) * LINE_H - fracPx < (rBottom - rTop); i++) {
            Line line = m.lines.get(i);
            int ly = rTop + (i - startLine) * LINE_H - fracPx;
            if (line.match) c.fill(rX - 2, ly - 1, rX + textW + 2, ly + LINE_H - 1, HIGHLIGHT);
            switch (line.kind) {
                case RULE -> c.fill(rX + 2, ly + 4, rX + textW, ly + 5, Theme428.BORDER_BRIGHT);
                case HEADING -> c.drawTextWithShadow(textRenderer, line.text, rX + 2, ly, Theme428.TEXT_PRIMARY);
                default -> c.drawTextWithShadow(textRenderer, line.text, rX + 2, ly, Theme428.TEXT_PRIMARY);
            }
            if (line.command != null && ly >= rTop - 2 && ly + 9 <= rBottom) {
                String label = "Copiar";
                int cw = textRenderer.getWidth(label) + 10;
                int cx = rX + textW - cw;
                boolean hover = mx >= cx && mx < cx + cw && my >= ly - 1 && my < ly + 10;
                Theme428.drawCard(c, cx, ly - 1, cw, 11, hover ? Theme428.CARD_HOVER : Theme428.CARD_BG,
                    hover ? Theme428.BORDER_BRIGHT : Theme428.BORDER_SUBTLE);
                c.drawText(textRenderer, label, cx + 5, ly + 1, hover ? Theme428.TEXT_PRIMARY : Theme428.TEXT_SECONDARY, false);
                String cmd = line.command;
                readerHits.add(new Hit(cx, ly - 1, cw, 11, () -> copy(cmd), "Copiar " + cmd));
            }
        }
        c.disableScissor();

        int barX = m.showIndex ? rX + textW + 6 : rX + rW + 8;
        Theme428.drawScrollbar(c, barX, rTop, rBottom, m.lines.size(), viewLines, readerScroll, draggingReaderScrollbar);

        if (m.showIndex) renderIndex(c, m, rX + textW + 16, rTop, rX + rW + 4, rBottom, mx, my);
    }

    /** "En esta guía": títulos de la guía; clic para saltar, resalta la sección que estás leyendo. */
    private void renderIndex(DrawContext c, Model m, int x, int top, int right, int bottom, int mx, int my) {
        c.fill(x - 6, top - 3, x - 5, bottom + 3, Theme428.BORDER_SUBTLE);
        c.drawText(textRenderer, currentLang.equals("en") ? "IN THIS GUIDE" : "EN ESTA GUÍA", x, top, Theme428.TEXT_MUTED, false);
        int currentHeading = -1;
        for (int i = 0; i < m.headings.size(); i++) {
            if (m.headings.get(i).line <= Math.round(readerScroll) + 1) currentHeading = i;
        }
        int y = top + 14;
        for (int i = 0; i < m.headings.size() && y + 10 <= bottom; i++) {
            Heading h = m.headings.get(i);
            int indent = h.level >= 3 ? 8 : 0;
            int w = right - x - indent;
            boolean hover = mx >= x && mx < right && my >= y - 1 && my < y + 10;
            boolean cur = i == currentHeading;
            if (cur) c.fill(x - 5, y - 1, x - 3, y + 9, Theme428.TEXT_PRIMARY);
            c.drawText(textRenderer, Theme428.ellipsize(textRenderer, h.title, w), x + indent, y,
                hover || cur ? Theme428.TEXT_PRIMARY : Theme428.TEXT_SECONDARY, false);
            int target = h.line;
            readerHits.add(new Hit(x - 4, y - 1, right - x + 4, 11, () -> {
                targetReaderScroll = Math.max(0, Math.min(maxReaderScroll(), target));
            }, null));
            y += 11;
        }
    }

    private void copy(String cmd) {
        if (client == null) return;
        client.keyboard.setClipboard(cmd);
        flash = "Copiado: " + cmd;
        flashUntil = System.currentTimeMillis() + 2500;
    }

    private void renderHelp(DrawContext c) {
        int hw = 330;
        int hh = 238;
        int hx = panelX + SIDEBAR_W + (panelW - SIDEBAR_W - hw) / 2;
        int hy = panelY + (panelH - hh) / 2;
        Theme428.drawPanel(c, hx, hy, hw, hh);
        Theme428.drawHeader(c, hx, hy, hw, 28);
        c.drawTextWithShadow(textRenderer, "FORMATO DE GUÍAS", hx + 12, hy + 10, Theme428.ACCENT_GOLD);

        String[] help = {
            "Colores: \\black \\dark_blue \\dark_green \\dark_aqua",
            "\\dark_red \\dark_purple \\gold \\gray \\dark_gray",
            "\\blue \\green \\aqua \\red \\light_purple \\yellow \\white",
            "Estilos: \\bold \\italic \\underline \\strikethrough",
            "Reiniciar estilo: \\reset",
            "Ejemplo: \\gold\\boldTÍTULO\\reset  \\grayTexto normal",
            "Títulos (van al índice): # Título  ## Sección",
            "Separador: ---    Lista: - elemento",
            "**negrita**   `/comando` (botón Copiar)",
            "Categoría: @categoria: Construir"
        };
        for (int i = 0; i < help.length; i++) {
            c.drawText(textRenderer, help[i], hx + 12, hy + 38 + i * 19, Theme428.TEXT_SECONDARY, false);
        }
    }

    private void renderTooltips(DrawContext c, int mx, int my) {
        if (isCloseButtonHit(mx, my)) {
            c.drawTooltip(textRenderer, Text.literal("Cerrar"), mx, my);
        } else if (esButton != null && esButton.isMouseOver(mx, my)) {
            c.drawTooltip(textRenderer, Text.literal("Cambiar idioma a Español"), mx, my);
        } else if (enButton != null && enButton.isMouseOver(mx, my)) {
            c.drawTooltip(textRenderer, Text.literal("Switch language to English"), mx, my);
        } else if (renameButton != null && renameButton.isMouseOver(mx, my)) {
            c.drawTooltip(textRenderer, Text.literal(renameButton.active ? "Confirmar nuevo nombre" : "Escribe un nombre distinto para renombrar"), mx, my);
        } else if (helpButton != null && helpButton.isMouseOver(mx, my)) {
            c.drawTooltip(textRenderer, Text.literal("Ver sintaxis de formato"), mx, my);
        } else if (deleteButton != null && deleteButton.isMouseOver(mx, my)) {
            c.drawTooltip(textRenderer, Text.literal(hasShiftDown() ? "Eliminar esta guía" : "Mantén Shift para eliminar"), mx, my);
        } else if (refreshButton != null && refreshButton.isMouseOver(mx, my)) {
            c.drawTooltip(textRenderer, Text.literal("Recargar guías desde el servidor"), mx, my);
        } else {
            for (Hit h : readerHits) {
                if (h.tip != null && h.contains(mx, my)) {
                    c.drawTooltip(textRenderer, Text.literal(h.tip), mx, my);
                    break;
                }
            }
        }
    }

    private int maxReaderScroll() {
        if (current() == null) return 0;
        int viewLines = Math.max(1, (readerBottom() - readerTop()) / LINE_H);
        return Math.max(0, model().lines.size() - viewLines);
    }

    private void selectGuide(int idx) {
        selected = idx;
        readerScroll = 0;
        targetReaderScroll = 0;
        model = null;
        if (editing) {
            dirty = false;
            helpOpen = false;
            build();
        } else {
            jumpToFirstMatch();
            readerScroll = targetReaderScroll;
        }
    }

    @Override
    public boolean mouseClicked(double mx, double my, int b) {
        if (b == 0 && isCloseButtonHit(mx, my)) {
            client.setScreen(null);
            return true;
        }
        if (super.mouseClicked(mx, my, b)) return true;
        if (b != 0) return false;

        if (!editing) {
            for (Hit h : List.copyOf(readerHits)) {
                if (h.contains(mx, my)) {
                    h.action.run();
                    return true;
                }
            }
        }

        int rTop = readerTop();
        int rBottom = readerBottom();
        if (!editing && current() != null && maxReaderScroll() > 0) {
            Model m = model();
            int barX = m.showIndex ? readerX() + readerTextW(true) + 2 : readerX() + readerW() + 4;
            if (mx >= barX && mx <= barX + 12 && my >= rTop && my <= rBottom) {
                draggingReaderScrollbar = true;
                updateReaderScroll(my);
                return true;
            }
        }

        int sTop = sidebarTop();
        int sBottom = sidebarBottom();
        if (mx >= panelX + 2 && mx < panelX + SIDEBAR_W && my >= sTop && my < sBottom) {
            double ly = my - sTop + sidebarScroll;
            for (Row row : rows) {
                if (ly < row.y || ly >= row.y + row.h) continue;
                if (row.group != null) return true;
                int idx = row.guide;
                if (canEdit && editing && mx >= panelX + SIDEBAR_W - 30 && mx < panelX + SIDEBAR_W - 18) {
                    if (idx > 0) GuideRequest.send("move_up", guides.get(idx).title, "", currentLang);
                    return true;
                }
                if (canEdit && editing && mx >= panelX + SIDEBAR_W - 18 && mx < panelX + SIDEBAR_W - 4) {
                    if (idx < guides.size() - 1) GuideRequest.send("move_down", guides.get(idx).title, "", currentLang);
                    return true;
                }
                selectGuide(idx);
                return true;
            }
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double h, double v) {
        if (v == 0) return super.mouseScrolled(mx, my, h, v);
        if (mx >= panelX && mx < panelX + SIDEBAR_W && my >= sidebarTop() && my < sidebarBottom()) {
            int max = Math.max(0, sidebarContentH - (sidebarBottom() - sidebarTop()));
            targetSidebarScroll = Math.max(0, Math.min(max, targetSidebarScroll - v * 22));
            return true;
        }
        if (!editing && mx >= panelX + SIDEBAR_W && mx < panelX + panelW && my >= readerTop() && my < readerBottom() && current() != null) {
            targetReaderScroll = Math.max(0, Math.min(maxReaderScroll(), targetReaderScroll - v * 3));
            return true;
        }
        return super.mouseScrolled(mx, my, h, v);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (draggingReaderScrollbar && button == 0) {
            updateReaderScroll(my);
            return true;
        }
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (button == 0 && draggingReaderScrollbar) {
            draggingReaderScrollbar = false;
            return true;
        }
        return super.mouseReleased(mx, my, button);
    }

    private void updateReaderScroll(double my) {
        int max = maxReaderScroll();
        if (max == 0) return;
        int top = readerTop(), bottom = readerBottom(), track = bottom - top;
        int viewLines = Math.max(1, track / LINE_H);
        int bar = Math.max(22, track * viewLines / (max + viewLines));
        double f = (my - top - bar / 2.0) / Math.max(1, track - bar);
        targetReaderScroll = Math.max(0, Math.min(1, f)) * max;
        readerScroll = targetReaderScroll;
    }

    /** Salta a la siguiente línea que coincide con la búsqueda; al llegar al final vuelve a la primera. */
    private void nextMatch() {
        Model m = model();
        int from = (int) Math.round(targetReaderScroll) + 1;
        int found = -1;
        for (int i = 0; i < m.lines.size(); i++) {
            int at = (from + i) % Math.max(1, m.lines.size());
            Line line = m.lines.get(at);
            if (line.match && (at == 0 || m.lines.get(at - 1).source != line.source)) {
                found = at;
                break;
            }
        }
        if (found >= 0) targetReaderScroll = Math.max(0, Math.min(maxReaderScroll(), found - 1));
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (!editing && current() != null) {
            boolean inSearch = searchField != null && searchField.isFocused();
            if ((keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) && inSearch && !query().isEmpty()) {
                if (current() == null || contentMatches(current(), query()) == 0) {
                    List<Integer> idx = filteredIndices();
                    if (!idx.isEmpty()) selectGuide(idx.get(0));
                } else {
                    nextMatch();
                }
                return true;
            }
            int page = Math.max(1, (readerBottom() - readerTop()) / LINE_H - 2);
            double delta = switch (keyCode) {
                case GLFW.GLFW_KEY_DOWN -> 3;
                case GLFW.GLFW_KEY_UP -> -3;
                case GLFW.GLFW_KEY_PAGE_DOWN -> page;
                case GLFW.GLFW_KEY_PAGE_UP -> -page;
                case GLFW.GLFW_KEY_HOME -> inSearch ? 0 : -1_000_000;
                case GLFW.GLFW_KEY_END -> inSearch ? 0 : 1_000_000;
                default -> 0;
            };
            if (delta != 0) {
                targetReaderScroll = Math.max(0, Math.min(maxReaderScroll(), targetReaderScroll + delta));
                return true;
            }
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean charTyped(char chr, int modifiers) {
        if (chr == '/' && !editing && searchField != null && !searchField.isFocused()) {
            setFocused(searchField);
            searchField.setFocused(true);
            return true;
        }
        return super.charTyped(chr, modifiers);
    }

    @Override
    public void close() {
        if (editing) {
            editing = false;
            helpOpen = false;
            build();
        } else {
            client.setScreen(null);
        }
    }

    private static List<GuideDocument> decode(String json) {
        List<GuideDocument> result = GSON.fromJson(json, TYPE);
        return result == null ? new ArrayList<>() : result;
    }
}
