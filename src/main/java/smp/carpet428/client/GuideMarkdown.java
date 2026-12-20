package smp.carpet428.client;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import org.jetbrains.annotations.Nullable;
import smp.carpet428.client.ui.Theme428;

/**
 * Markdown de las guías convertido en líneas listas para dibujar.
 * Admite títulos (# a ######), negrita, cursiva, tachado, `código`, bloques ``` , citas (>) y avisos
 * (> [!NOTE]…), listas con o sin número y anidadas, casillas [ ] / [x], tablas, enlaces, imágenes (como texto)
 * y separadores. También los tokens del MOTD (\gold, \bold…) de las guías antiguas.
 * Los saltos de línea se respetan tal cual, como en los comentarios de GitHub.
 */
final class GuideMarkdown {
    static final int BODY = 0xFFE4E4EA;
    static final int MUTED = 0xFFB5B5C0;
    static final int CODE = Theme428.BRAND_LIGHT;
    static final int LINK = 0xFF8AB4F8;
    static final int INDENT = 12;
    static final int CELL_PAD = 5;

    enum Kind { TEXT, BLANK, HEADING, RULE, CODE, TABLE }

    record Seg(int x, FormattedCharSequence text) {}

    record Heading(String title, int line, int level) {}

    record Result(List<Line> lines, List<Heading> headings, int firstMatch) {}

    static final class Line {
        final Kind kind;
        final List<Seg> segs = new ArrayList<>();
        int source;
        int indent;
        int quote;
        int quoteColor = 0xFF454552;
        int level;
        boolean match, first, last, header;
        int[] cols;
        @Nullable String copy;

        Line(Kind kind, int source) {
            this.kind = kind;
            this.source = source;
        }
    }

    private static final Pattern FENCE = Pattern.compile("^\\s{0,3}(`{3,}|~{3,})\\s*([\\w+#.-]*)\\s*$");
    private static final Pattern RULE = Pattern.compile("^\\s{0,3}((\\*\\s*){3,}|(-\\s*){3,}|(_\\s*){3,}|={3,}|—{2,})$");
    private static final Pattern HEADING = Pattern.compile("^\\s{0,3}(#{1,6})\\s+(.*?)(\\s+#+)?\\s*$");
    private static final Pattern BOLD_PREFIX = Pattern.compile("^(\\\\[a-z_]+)*\\\\bold");
    private static final Pattern LIST = Pattern.compile("^(\\s*)([-*+]|\\d{1,9}[.)])\\s+(.*)$");
    private static final Pattern TASK = Pattern.compile("^\\[([ xX])]\\s+(.*)$");
    private static final Pattern QUOTE = Pattern.compile("^\\s{0,3}>\\s?(.*)$");
    private static final Pattern ALERT = Pattern.compile("(?i)^\\[!(NOTE|TIP|IMPORTANT|WARNING|CAUTION)]\\s*(.*)$");
    private static final Pattern TABLE_DELIM = Pattern.compile("^\\s*\\|?\\s*:?-{1,}:?\\s*(\\|\\s*:?-{1,}:?\\s*)*\\|?\\s*$");
    private static final Pattern TOKEN = Pattern.compile("\\\\(black|dark_blue|dark_green|dark_aqua|dark_red|dark_purple|gold|gray|dark_gray|blue|green|aqua|red|light_purple|yellow|white|bold|italic|underline|strikethrough|obfuscated|reset)");
    private static final Pattern MD_CODE = Pattern.compile("`([^`]+)`");
    private static final Pattern LINK_MD = Pattern.compile("!?\\[([^\\]]*)]\\(([^)\\s]*)(\\s+\"[^\"]*\")?\\)");
    private static final String PUNCT = "\\`*_{}[]()#+-.!|~>\"'<";

    private GuideMarkdown() {}

    // ---------------------------------------------------------------- texto plano y comandos

    /** Texto sin marcas, para buscar y para el índice. */
    static String plain(String raw) {
        String s = TOKEN.matcher(raw).replaceAll("");
        s = LINK_MD.matcher(s).replaceAll("$1");
        Matcher h = HEADING.matcher(s);
        if (h.matches()) s = h.group(2);
        s = s.replaceFirst("^\\s*(>\\s?)+", "").replaceFirst("^\\s*([-*+]|\\d{1,9}[.)])\\s+(\\[[ xX]]\\s+)?", "");
        s = s.replace("**", "").replace("__", "").replace("~~", "").replace("`", "");
        return s.trim();
    }

    static boolean isHeading(String raw) {
        return HEADING.matcher(raw).matches() || BOLD_PREFIX.matcher(raw.trim()).find();
    }

    /** Primer comando de la línea: `/algo` entre comillas invertidas, o la línea entera si empieza por "/". */
    static @Nullable String command(String raw) {
        Matcher m = MD_CODE.matcher(raw);
        while (m.find()) {
            String code = TOKEN.matcher(m.group(1)).replaceAll("").trim();
            if (code.startsWith("/") && code.length() > 1) return code;
        }
        String p = plain(raw);
        if (p.startsWith("/") && p.length() > 1 && Character.isLetter(p.charAt(1))) {
            int cut = p.indexOf(" — ");
            if (cut < 0) cut = p.indexOf(" - ");
            return (cut > 0 ? p.substring(0, cut) : p).trim();
        }
        return null;
    }

    // ---------------------------------------------------------------- bloques

    static Result render(Font tr, String markdown, int width, String query, int chipW, boolean en) {
        Builder b = new Builder(tr, width, query, chipW, en);
        b.run(markdown == null ? "" : markdown);
        return new Result(b.out, b.headings, b.firstMatch);
    }

    private static final class Builder {
        final Font tr;
        final int width, chipW;
        final String query;
        final boolean en;
        final List<Line> out = new ArrayList<>();
        final List<Heading> headings = new ArrayList<>();
        int firstMatch = -1;
        int alertColor;

        Builder(Font tr, int width, String query, int chipW, boolean en) {
            this.tr = tr;
            this.width = width;
            this.query = query;
            this.chipW = chipW;
            this.en = en;
        }

        boolean matches(String raw) {
            return !query.isEmpty() && plain(raw).toLowerCase(Locale.ROOT).contains(query);
        }

        Line add(Line line) {
            if (line.match && firstMatch < 0) firstMatch = out.size();
            out.add(line);
            return line;
        }

        void run(String markdown) {
            String[] raws = markdown.split("\\R", -1);
            for (int i = 0; i < raws.length; i++) {
                String raw = raws[i];

                Matcher fence = FENCE.matcher(raw);
                if (fence.matches()) {
                    i = codeBlock(raws, i, fence.group(1));
                    continue;
                }
                if (i + 1 < raws.length && raw.contains("|") && TABLE_DELIM.matcher(raws[i + 1]).matches() && raws[i + 1].contains("-")) {
                    i = table(raws, i);
                    continue;
                }

                int depth = 0;
                String body = raw;
                Matcher q;
                while ((q = QUOTE.matcher(body)).matches()) {
                    depth++;
                    body = q.group(1);
                }
                if (depth == 0) alertColor = 0;
                block(body, i, depth, matches(raw));
            }
        }

        /** Una línea normal (también dentro de una cita). */
        void block(String body, int src, int depth, boolean match) {
            int quoteColor = alertColor != 0 ? alertColor : 0xFF454552;
            int baseX = depth * 8;

            if (depth > 0) {
                Matcher alert = ALERT.matcher(body.trim());
                if (alert.matches()) {
                    String type = alert.group(1).toUpperCase(Locale.ROOT);
                    alertColor = alertColor(type);
                    quoteColor = alertColor;
                    MutableComponent label = Component.literal(alertIcon(type) + " " + alertLabel(type)).setStyle(Style.EMPTY.withColor(alertColor & 0xFFFFFF).withBold(true));
                    wrap(label, src, baseX, 0, Kind.TEXT, depth, quoteColor, match, null);
                    if (!alert.group(2).isBlank()) block(alert.group(2), src, depth, match);
                    return;
                }
            }

            if (body.isBlank()) {
                Line l = new Line(Kind.BLANK, src);
                l.quote = depth;
                l.quoteColor = quoteColor;
                l.indent = baseX;
                l.match = match;
                add(l);
                return;
            }
            if (RULE.matcher(body).matches()) {
                Line l = new Line(Kind.RULE, src);
                l.quote = depth;
                l.quoteColor = quoteColor;
                l.indent = baseX;
                add(l);
                return;
            }
            Matcher h = HEADING.matcher(body);
            if (h.matches() || BOLD_PREFIX.matcher(body.trim()).find()) {
                int level = h.matches() ? h.group(1).length() : 2;
                String text = h.matches() ? h.group(2) : body;
                int color = level <= 3 ? 0xFFFFFFFF : MUTED;
                Style base = Style.EMPTY.withColor(color & 0xFFFFFF).withBold(true);
                String title = plain(body);
                if (!title.isEmpty() && level <= 3) headings.add(new Heading(title, out.size(), level));
                int start = out.size();
                if (level <= 2 && start > 0 && out.get(start - 1).kind != Kind.BLANK) {
                    Line gap = new Line(Kind.BLANK, src);
                    gap.quote = depth;
                    gap.quoteColor = quoteColor;
                    add(gap);
                    if (!headings.isEmpty() && headings.get(headings.size() - 1).line == start) {
                        Heading last = headings.remove(headings.size() - 1);
                        headings.add(new Heading(last.title, start + 1, last.level));
                    }
                }
                wrap(inline(text, base), src, baseX, 0, Kind.HEADING, depth, quoteColor, match, null);
                Line last = out.get(out.size() - 1);
                last.level = level;
                last.last = true;
                return;
            }

            Style base = Style.EMPTY.withColor((depth > 0 ? MUTED : BODY) & 0xFFFFFF);
            Matcher list = LIST.matcher(body);
            if (list.matches()) {
                int lead = list.group(1).replace("\t", "    ").length();
                int level = Math.min(6, lead / 2);
                String marker = list.group(2);
                String text = list.group(3);
                String bullet;
                Matcher task = TASK.matcher(text);
                if (task.matches()) {
                    boolean done = !task.group(1).isBlank();
                    bullet = done ? "☑" : "☐";
                    text = task.group(2);
                    if (done) base = base.withColor(MUTED & 0xFFFFFF).withStrikethrough(true);
                } else if (Character.isDigit(marker.charAt(0))) {
                    bullet = marker.substring(0, marker.length() - 1) + ".";
                } else {
                    bullet = switch (level % 3) { case 0 -> "•"; case 1 -> "◦"; default -> "▪"; };
                }
                int x = baseX + level * INDENT;
                MutableComponent mark = Component.literal(bullet).setStyle(Style.EMPTY.withColor(MUTED & 0xFFFFFF));
                int hang = Math.max(tr.width(bullet) + 4, 10);
                String cmd = command(body);
                wrapWithMarker(mark, inline(text, base), src, x, hang, depth, quoteColor, match, cmd);
                return;
            }

            int lead = 0;
            while (lead < body.length() && (body.charAt(lead) == ' ' || body.charAt(lead) == '\t')) lead += 1;
            int x = baseX + Math.min(4, lead / 2) * INDENT;
            String cmd = command(body);
            wrap(inline(body.substring(lead), base), src, x, 0, Kind.TEXT, depth, quoteColor, match, cmd);
        }

        void wrap(Component text, int src, int x, int hang, Kind kind, int depth, int quoteColor, boolean match, @Nullable String cmd) {
            int avail = Math.max(30, width - x - (cmd != null ? chipW + 4 : 0));
            List<FormattedCharSequence> wrapped = tr.split(text, avail);
            if (wrapped.isEmpty()) wrapped = List.of(FormattedCharSequence.EMPTY);
            for (int i = 0; i < wrapped.size(); i++) {
                Line l = new Line(kind, src);
                l.segs.add(new Seg(x + (i == 0 ? 0 : hang), wrapped.get(i)));
                l.indent = depth * 8;
                l.quote = depth;
                l.quoteColor = quoteColor;
                l.match = match;
                l.first = i == 0;
                if (i == 0) l.copy = cmd;
                add(l);
            }
        }

        void wrapWithMarker(Component marker, Component text, int src, int x, int hang, int depth, int quoteColor, boolean match, @Nullable String cmd) {
            int avail = Math.max(30, width - x - hang - (cmd != null ? chipW + 4 : 0));
            List<FormattedCharSequence> wrapped = tr.split(text, avail);
            if (wrapped.isEmpty()) wrapped = List.of(FormattedCharSequence.EMPTY);
            for (int i = 0; i < wrapped.size(); i++) {
                Line l = new Line(Kind.TEXT, src);
                if (i == 0) l.segs.add(new Seg(x, marker.getVisualOrderText()));
                l.segs.add(new Seg(x + hang, wrapped.get(i)));
                l.indent = depth * 8;
                l.quote = depth;
                l.quoteColor = quoteColor;
                l.match = match;
                l.first = i == 0;
                if (i == 0) l.copy = cmd;
                add(l);
            }
        }

        int codeBlock(String[] raws, int start, String fence) {
            List<String> code = new ArrayList<>();
            int end = start + 1;
            for (; end < raws.length; end++) {
                String t = raws[end].trim();
                if (t.startsWith(fence.substring(0, 3)) && t.replace(String.valueOf(fence.charAt(0)), "").isEmpty() && t.length() >= fence.length()) break;
                code.add(raws[end]);
            }
            String all = String.join("\n", code);
            Style style = Style.EMPTY.withColor(CODE & 0xFFFFFF);
            int avail = Math.max(30, width - 12 - chipW - 4);
            int firstLine = out.size();
            if (code.isEmpty()) code.add("");
            for (int k = 0; k < code.size(); k++) {
                String text = code.get(k).replace("\t", "    ");
                List<FormattedCharSequence> wrapped = tr.split(Component.literal(text).setStyle(style), avail);
                if (wrapped.isEmpty()) wrapped = List.of(FormattedCharSequence.EMPTY);
                for (FormattedCharSequence t : wrapped) {
                    Line l = new Line(Kind.CODE, start + 1 + k);
                    l.segs.add(new Seg(6, t));
                    l.match = matches(code.get(k));
                    add(l);
                }
            }
            out.get(firstLine).first = true;
            out.get(firstLine).copy = all;
            out.get(out.size() - 1).last = true;
            return Math.min(end, raws.length - 1);
        }

        int table(String[] raws, int start) {
            List<String[]> rows = new ArrayList<>();
            rows.add(cells(raws[start]));
            String[] delim = cells(raws[start + 1]);
            int end = start + 2;
            for (; end < raws.length && raws[end].contains("|") && !raws[end].isBlank(); end++) rows.add(cells(raws[end]));
            int cols = rows.get(0).length;
            char[] align = new char[cols];
            for (int c = 0; c < cols; c++) {
                String d = c < delim.length ? delim[c].trim() : "";
                align[c] = d.startsWith(":") && d.endsWith(":") ? 'c' : d.endsWith(":") ? 'r' : 'l';
            }

            List<MutableComponent[]> texts = new ArrayList<>();
            int[] natural = new int[cols];
            for (int r = 0; r < rows.size(); r++) {
                MutableComponent[] row = new MutableComponent[cols];
                Style base = r == 0 ? Style.EMPTY.withColor(0xFFFFFF).withBold(true) : Style.EMPTY.withColor(BODY & 0xFFFFFF);
                for (int c = 0; c < cols; c++) {
                    String cell = c < rows.get(r).length ? rows.get(r)[c].trim() : "";
                    row[c] = inline(cell, base);
                    natural[c] = Math.max(natural[c], tr.width(row[c]));
                }
                texts.add(row);
            }

            int avail = width - 2 - cols * CELL_PAD * 2;
            int[] w = fit(natural, Math.max(cols * 20, avail));
            int[] bounds = new int[cols + 1];
            bounds[0] = 0;
            for (int c = 0; c < cols; c++) bounds[c + 1] = bounds[c] + w[c] + CELL_PAD * 2;

            for (int r = 0; r < texts.size(); r++) {
                List<List<FormattedCharSequence>> wrapped = new ArrayList<>();
                int height = 1;
                for (int c = 0; c < cols; c++) {
                    List<FormattedCharSequence> cellLines = tr.split(texts.get(r)[c], Math.max(10, w[c]));
                    wrapped.add(cellLines);
                    height = Math.max(height, cellLines.size());
                }
                int src = r == 0 ? start : start + 1 + r;
                boolean match = matches(raws[Math.min(src, raws.length - 1)]);
                for (int k = 0; k < height; k++) {
                    Line l = new Line(Kind.TABLE, src);
                    l.cols = bounds;
                    l.header = r == 0;
                    l.first = k == 0;
                    l.last = k == height - 1;
                    l.level = r == texts.size() - 1 && k == height - 1 ? 1 : 0;
                    l.match = match;
                    for (int c = 0; c < cols; c++) {
                        List<FormattedCharSequence> cellLines = wrapped.get(c);
                        if (k >= cellLines.size()) continue;
                        FormattedCharSequence t = cellLines.get(k);
                        int tw = tr.width(t);
                        int x = bounds[c] + CELL_PAD + switch (align[c]) {
                            case 'c' -> (w[c] - tw) / 2;
                            case 'r' -> w[c] - tw;
                            default -> 0;
                        };
                        l.segs.add(new Seg(x, t));
                    }
                    add(l);
                }
            }
            return end - 1;
        }
    }

    /** Reparte el ancho: las columnas cortas se quedan como están y el resto se divide entre las largas. */
    private static int[] fit(int[] natural, int avail) {
        int n = natural.length;
        int[] w = natural.clone();
        int total = 0;
        for (int v : w) total += v;
        if (total <= avail) return w;
        boolean[] fixed = new boolean[n];
        int left = avail, open = n;
        boolean changed = true;
        while (changed && open > 0) {
            changed = false;
            int share = left / open;
            for (int i = 0; i < n; i++) {
                if (!fixed[i] && natural[i] <= share) {
                    fixed[i] = true;
                    left -= natural[i];
                    open--;
                    changed = true;
                }
            }
        }
        for (int i = 0; i < n; i++) if (!fixed[i]) w[i] = Math.max(16, left / Math.max(1, open));
        return w;
    }

    private static String[] cells(String row) {
        String s = row.trim().replace("\\|", "\u0001");
        if (s.startsWith("|")) s = s.substring(1);
        if (s.endsWith("|")) s = s.substring(0, s.length() - 1);
        String[] parts = s.split("\\|", -1);
        for (int i = 0; i < parts.length; i++) parts[i] = parts[i].replace('\u0001', '|');
        return parts;
    }

    private static int alertColor(String type) {
        return switch (type) {
            case "TIP" -> 0xFF3FB950;
            case "IMPORTANT" -> 0xFFAB7DF8;
            case "WARNING" -> 0xFFD29922;
            case "CAUTION" -> 0xFFF85149;
            default -> 0xFF4493F8;
        };
    }

    private static String alertIcon(String type) {
        return switch (type) {
            case "TIP" -> "✦";
            case "IMPORTANT", "WARNING", "CAUTION" -> "⚠";
            default -> "ℹ";
        };
    }

    private static String alertLabel(String type) {
        return switch (type) {
            case "TIP" -> "Consejo";
            case "IMPORTANT" -> "Importante";
            case "WARNING" -> "Aviso";
            case "CAUTION" -> "Cuidado";
            default -> "Nota";
        };
    }

    // ---------------------------------------------------------------- en línea

    /** Negrita, cursiva, tachado, código, enlaces, imágenes, escapes y tokens del MOTD dentro de una línea. */
    static MutableComponent inline(String s, Style base) {
        return new Inline(s, base).parse();
    }

    private static final class Inline {
        final String s;
        final Style base;
        final MutableComponent out = Component.empty();
        final StringBuilder buf = new StringBuilder();
        Style motd = Style.EMPTY;
        boolean bold, italic, strike;

        Inline(String s, Style base) {
            this.s = s;
            this.base = base;
        }

        Style style() {
            Style st = motd;
            if (bold) st = st.withBold(true);
            if (italic) st = st.withItalic(true);
            if (strike) st = st.withStrikethrough(true);
            return st.applyTo(base);
        }

        void flush() {
            if (buf.isEmpty()) return;
            out.append(Component.literal(buf.toString()).setStyle(style()));
            buf.setLength(0);
        }

        boolean closes(String delim, int from) {
            int at = s.indexOf(delim, from);
            return at > from;
        }

        MutableComponent parse() {
            int i = 0;
            while (i < s.length()) {
                char c = s.charAt(i);
                char next = i + 1 < s.length() ? s.charAt(i + 1) : 0;

                if (c == '\\') {
                    Matcher t = TOKEN.matcher(s).region(i, s.length());
                    if (t.lookingAt()) {
                        flush();
                        applyToken(t.group(1));
                        i = t.end();
                        continue;
                    }
                    if (next != 0 && PUNCT.indexOf(next) >= 0) {
                        buf.append(next);
                        i += 2;
                        continue;
                    }
                }
                if (c == '`') {
                    int run = 1;
                    while (i + run < s.length() && s.charAt(i + run) == '`') run++;
                    String ticks = "`".repeat(run);
                    int close = s.indexOf(ticks, i + run);
                    if (close > i + run - 1) {
                        flush();
                        String code = s.substring(i + run, close);
                        if (code.length() > 1 && code.startsWith(" ") && code.endsWith(" ")) code = code.substring(1, code.length() - 1);
                        out.append(Component.literal(code).setStyle(Style.EMPTY.withColor(CODE & 0xFFFFFF).applyTo(style())));
                        i = close + run;
                        continue;
                    }
                }
                if ((c == '*' && next == '*') || (c == '_' && next == '_' && !intraword(i, 2))) {
                    String d = s.substring(i, i + 2);
                    if (bold || (closes(d, i + 2) && !Character.isWhitespace(at(i + 2)))) {
                        flush();
                        bold = !bold;
                        i += 2;
                        continue;
                    }
                }
                if (c == '~' && next == '~') {
                    if (strike || (closes("~~", i + 2) && !Character.isWhitespace(at(i + 2)))) {
                        flush();
                        strike = !strike;
                        i += 2;
                        continue;
                    }
                }
                if ((c == '*' || c == '_') && !(c == '_' && intraword(i, 1))) {
                    String d = String.valueOf(c);
                    if (italic ? !Character.isWhitespace(at(i - 1)) : closes(d, i + 1) && !Character.isWhitespace(at(i + 1))) {
                        flush();
                        italic = !italic;
                        i += 1;
                        continue;
                    }
                }
                if (c == '[' || (c == '!' && next == '[')) {
                    Matcher m = LINK_MD.matcher(s).region(i, s.length());
                    if (m.lookingAt()) {
                        flush();
                        boolean image = c == '!';
                        String label = m.group(1);
                        String url = m.group(2);
                        if (image) {
                            String alt = label.isBlank() ? "imagen" : label;
                            out.append(Component.literal("[" + alt + "]").setStyle(Style.EMPTY.withColor(MUTED & 0xFFFFFF).withItalic(true)
                                .applyTo(style())));
                        } else {
                            out.append(link(inline(label.isEmpty() ? url : label, style()), url));
                        }
                        i = m.end();
                        continue;
                    }
                }
                if (c == '<' && (s.startsWith("http://", i + 1) || s.startsWith("https://", i + 1))) {
                    int close = s.indexOf('>', i);
                    if (close > 0) {
                        flush();
                        String url = s.substring(i + 1, close);
                        out.append(link(Component.literal(url).setStyle(style()), url));
                        i = close + 1;
                        continue;
                    }
                }
                if ((c == 'h') && (s.startsWith("http://", i) || s.startsWith("https://", i)) && (i == 0 || Character.isWhitespace(at(i - 1)) || at(i - 1) == '(')) {
                    int end = i;
                    while (end < s.length() && !Character.isWhitespace(s.charAt(end))) end++;
                    while (end > i && ".,;:)!?".indexOf(s.charAt(end - 1)) >= 0) end--;
                    flush();
                    String url = s.substring(i, end);
                    out.append(link(Component.literal(url).setStyle(style()), url));
                    i = end;
                    continue;
                }
                buf.append(c);
                i++;
            }
            flush();
            return out;
        }

        char at(int i) {
            return i >= 0 && i < s.length() ? s.charAt(i) : ' ';
        }

        boolean intraword(int i, int len) {
            return Character.isLetterOrDigit(at(i - 1)) && Character.isLetterOrDigit(at(i + len));
        }

        void applyToken(String token) {
            switch (token) {
                case "reset" -> motd = Style.EMPTY;
                case "bold" -> motd = motd.withBold(true);
                case "italic" -> motd = motd.withItalic(true);
                case "underline" -> motd = motd.withUnderlined(true);
                case "strikethrough" -> motd = motd.withStrikethrough(true);
                case "obfuscated" -> motd = motd.withObfuscated(true);
                default -> {
                    net.minecraft.network.chat.TextColor tc = net.minecraft.network.chat.TextColor.parseColor(token).result().orElse(null);
                    if (tc != null) motd = motd.withColor(tc);
                }
            }
        }
    }

    private static MutableComponent link(MutableComponent label, String url) {
        Style st = Style.EMPTY.withColor(LINK & 0xFFFFFF).withUnderlined(true);
        try {
            URI uri = new URI(url);
            if ("http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme())) {
                st = st.withClickEvent(new ClickEvent.OpenUrl(uri)).withHoverEvent(new HoverEvent.ShowText(Component.literal(url)));
            }
        } catch (Exception ignored) {
            // Enlace no válido: se muestra como texto subrayado sin acción.
        }
        Style linkStyle = st;
        return Component.empty().append(label).withStyle(s -> linkStyle.applyTo(s));
    }
}
