package smp.carpet428.client;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import java.lang.reflect.Type;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ServerData;
import org.jetbrains.annotations.Nullable;
import smp.carpet428.actions.CommandPack;
import smp.carpet428.actions.CommandStep;
import smp.carpet428.client.ui.Theme428;
import smp.carpet428.client.ui.UiTextField;

/**
 * Catálogo de paquetes de acciones. Los pares "X On" / "X Off" se agrupan en una fila con estado,
 * filtro por texto y por tipo (Granjas, Bots, ★), última ejecución y autor, y un menú ⋯ con
 * editar / duplicar / borrar (con confirmación).
 */
public final class CommandPacksScreen extends MenuSubScreen {
    private static final Gson GSON = new Gson();
    private static final Type TYPE = new TypeToken<List<CommandPack>>() {}.getType();
    private static final Pattern ON_OFF = Pattern.compile("^(.*?)[\\s_\\-]*(on|off|once|1x)$", Pattern.CASE_INSENSITIVE);

    private static final int ROW_H = 24;
    private static final int ROW_GAP = 3;
    private static final int LABEL_H = 14;
    private static final int MENU_ROW_H = 16;

    private enum Scope { ALL, FARMS, BOTS, FAV }

    /** Una fila: un paquete suelto, o un par encender/apagar (con «Once» opcional). */
    private static final class Entry {
        final String title;
        final @Nullable CommandPack single, on, off, once;

        Entry(CommandPack single) {
            this.title = name(single);
            this.single = single;
            this.on = null;
            this.off = null;
            this.once = null;
        }

        Entry(String title, CommandPack on, CommandPack off, @Nullable CommandPack once) {
            this.title = title;
            this.single = null;
            this.on = on;
            this.off = off;
            this.once = once;
        }

        boolean pair() { return single == null; }
        CommandPack main() { return single != null ? single : on; }
        List<CommandPack> packs() {
            if (single != null) return List.of(single);
            return once != null ? List.of(on, off, once) : List.of(on, off);
        }
        String key() { return main().id; }

        /** null = no se sabe; true/false según cuál de On/Off se ejecutó el último. */
        @Nullable Boolean state() {
            if (!pair() || (on.lastRun == 0 && off.lastRun == 0)) return null;
            return on.lastRun > off.lastRun;
        }

        @Nullable CommandPack lastRun() {
            CommandPack best = null;
            for (CommandPack p : packs()) if (p.lastRun > 0 && (best == null || p.lastRun > best.lastRun)) best = p;
            return best;
        }

        boolean bot() {
            for (CommandPack p : packs())
                for (CommandStep s : p.commands)
                    if (s.type == CommandStep.Type.COMMAND && stripSlash(s.value).toLowerCase(Locale.ROOT).startsWith("player ")) return true;
            return false;
        }

        boolean farm() {
            String n = title.toLowerCase(Locale.ROOT);
            return n.contains("farm") || n.contains("granja") || (pair() && !bot());
        }

        boolean matches(String q) {
            if (q.isEmpty()) return true;
            for (CommandPack p : packs()) {
                if (name(p).toLowerCase(Locale.ROOT).contains(q)) return true;
                if (p.description != null && p.description.toLowerCase(Locale.ROOT).contains(q)) return true;
            }
            return false;
        }
    }

    /** Fila de la lista ya colocada: o una etiqueta de grupo o una entrada. */
    private record Row(@Nullable String label, @Nullable Entry entry) {}

    private record MenuItem(String text, boolean danger, Runnable action) {}

    private List<CommandPack> packs;
    private boolean canEdit;
    private Scope scope = Scope.ALL;
    private UiTextField filter;
    private int scroll;
    private boolean draggingBar;
    private int listTop, listBottom, contentH;

    private @Nullable String menuFor;
    private int menuX, menuY;
    private boolean confirmDelete;
    private final List<Hit> menuHits = new ArrayList<>();

    public CommandPacksScreen(String json, boolean canEdit) {
        super("Acciones", null);
        packs = decode(json);
        this.canEdit = canEdit;
    }

    public void replaceData(String json, boolean canEdit) {
        packs = decode(json);
        this.canEdit = canEdit;
        if (menuFor != null && packs.stream().noneMatch(p -> p.id.equals(menuFor))) closeMenu();
    }

    @Override
    protected void init() {
        layout();
        String prev = filter != null ? filter.getValue() : "";
        filter = new UiTextField(font, panelX + 12, bodyTop() + 10, 200, 20, "Filtrar…");
        filter.setMaxLength(80);
        filter.setValue(prev);
        filter.setResponder(t -> scroll = 0);
        addWidget(filter);
    }

    // ---------------------------------------------------------------- datos

    private static String name(CommandPack p) {
        return p.name == null || p.name.isBlank() ? "(sin nombre)" : p.name;
    }

    private static String stripSlash(String s) {
        s = s == null ? "" : s.strip();
        return s.startsWith("/") ? s.substring(1) : s;
    }

    private static String kind(String k) {
        k = k.toLowerCase(Locale.ROOT);
        return k.equals("1x") ? "once" : k;
    }

    private static String baseKey(String base) {
        return base.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]", "");
    }

    /** Agrupa "X On" + "X Off" (+ "X Once") por nombre base sin espacios ni guiones, si están On y Off. */
    private List<Entry> entries() {
        Map<String, Map<String, CommandPack>> byBase = new LinkedHashMap<>();
        Map<String, String> titles = new LinkedHashMap<>();
        Set<String> broken = new HashSet<>();
        for (CommandPack p : packs) {
            Matcher m = ON_OFF.matcher(name(p).strip());
            if (!m.matches() || m.group(1).isBlank()) continue;
            String base = baseKey(m.group(1));
            if (base.isEmpty()) continue;
            String k = kind(m.group(2));
            Map<String, CommandPack> g = byBase.computeIfAbsent(base, x -> new LinkedHashMap<>());
            if (g.containsKey(k)) broken.add(base); // repetido: no se agrupa
            g.put(k, p);
            if (k.equals("on") || !titles.containsKey(base)) titles.put(base, m.group(1).strip());
        }
        Set<String> used = new HashSet<>();
        List<Entry> out = new ArrayList<>();
        for (CommandPack p : packs) {
            if (used.contains(p.id)) continue;
            Matcher m = ON_OFF.matcher(name(p).strip());
            if (m.matches() && !m.group(1).isBlank()) {
                String base = baseKey(m.group(1));
                Map<String, CommandPack> g = byBase.get(base);
                if (g != null && !broken.contains(base) && g.containsKey("on") && g.containsKey("off")) {
                    Entry e = new Entry(titles.get(base), g.get("on"), g.get("off"), g.get("once"));
                    for (CommandPack x : e.packs()) used.add(x.id);
                    out.add(e);
                    continue;
                }
            }
            out.add(new Entry(p));
        }
        out.sort(Comparator.comparing(e -> e.title, String.CASE_INSENSITIVE_ORDER));
        return out;
    }

    private List<Row> rows(List<Entry> all) {
        String q = filter == null ? "" : filter.getValue().strip().toLowerCase(Locale.ROOT);
        List<Entry> shown = new ArrayList<>();
        for (Entry e : all) {
            if (!e.matches(q)) continue;
            if (scope == Scope.FARMS && !e.farm()) continue;
            if (scope == Scope.BOTS && !e.bot()) continue;
            if (scope == Scope.FAV && !Favorites.has(e.key())) continue;
            shown.add(e);
        }
        List<Row> out = new ArrayList<>();
        if (scope != Scope.ALL || !q.isEmpty()) {
            for (Entry e : shown) out.add(new Row(null, e));
            return out;
        }
        // Todos y sin filtro: agrupados por tipo.
        List<Entry> fav = new ArrayList<>(), farms = new ArrayList<>(), bots = new ArrayList<>(), rest = new ArrayList<>();
        for (Entry e : shown) {
            if (Favorites.has(e.key())) fav.add(e);
            else if (e.farm()) farms.add(e);
            else if (e.bot()) bots.add(e);
            else rest.add(e);
        }
        addGroup(out, "★ FAVORITOS", fav);
        addGroup(out, "GRANJAS", farms);
        addGroup(out, "BOTS", bots);
        addGroup(out, "OTROS", rest);
        return out;
    }

    private static void addGroup(List<Row> out, @Nullable String label, List<Entry> list) {
        if (list.isEmpty()) return;
        if (label != null) out.add(new Row(label, null));
        for (Entry e : list) out.add(new Row(null, e));
    }

    private static int rowHeight(Row r) {
        return r.entry == null ? LABEL_H : ROW_H + ROW_GAP;
    }

    // ---------------------------------------------------------------- acciones

    private void run(CommandPack p) {
        CommandPacksRequest.run(p);
        setFooter("Ejecutando «" + name(p) + "»…", false);
    }

    private void edit(CommandPack p) {
        closeMenu();
        minecraft.gui.setScreen(new CommandPackEditorScreen(this, packs, p, canEdit));
    }

    private void create() {
        CommandPack p = new CommandPack();
        p.name = uniqueName("Nuevo paquete");
        packs.add(p);
        closeMenu();
        minecraft.gui.setScreen(new CommandPackEditorScreen(this, packs, p, canEdit, true));
    }

    private void duplicate(Entry e) {
        closeMenu();
        for (CommandPack src : e.packs()) {
            CommandPack copy = new CommandPack();
            copy.id = UUID.randomUUID().toString();
            copy.name = uniqueName(name(src) + " (copia)");
            copy.description = src.description;
            for (CommandStep s : src.commands) copy.commands.add(new CommandStep(s.type, s.value));
            packs.add(copy);
        }
        CommandPacksRequest.save(packs);
        setFooter("Duplicado: " + e.title, false);
    }

    private void delete(Entry e) {
        closeMenu();
        packs.removeAll(e.packs());
        Favorites.remove(e.key());
        CommandPacksRequest.save(packs);
        setFooter("Borrado: " + e.title, false);
    }

    private String uniqueName(String base) {
        if (base.length() > 70) base = base.substring(0, 70);
        Set<String> used = new HashSet<>();
        for (CommandPack p : packs) used.add(name(p).toLowerCase(Locale.ROOT));
        if (!used.contains(base.toLowerCase(Locale.ROOT))) return base;
        for (int i = 2; ; i++) {
            String n = base + " " + i;
            if (!used.contains(n.toLowerCase(Locale.ROOT))) return n;
        }
    }

    private void closeMenu() {
        menuFor = null;
        confirmDelete = false;
    }

    private List<MenuItem> menuItems(Entry e) {
        List<MenuItem> items = new ArrayList<>();
        String verb = canEdit ? "Editar" : "Ver";
        if (e.pair()) {
            items.add(new MenuItem(verb + " «" + name(e.on) + "»", false, () -> edit(e.on)));
            items.add(new MenuItem(verb + " «" + name(e.off) + "»", false, () -> edit(e.off)));
            if (e.once != null) items.add(new MenuItem(verb + " «" + name(e.once) + "»", false, () -> edit(e.once)));
        } else {
            items.add(new MenuItem(verb, false, () -> edit(e.single)));
        }
        items.add(new MenuItem(Favorites.has(e.key()) ? "Quitar de favoritos" : "Añadir a favoritos ★", false, () -> {
            Favorites.toggle(e.key());
            closeMenu();
        }));
        if (canEdit) {
            items.add(new MenuItem(e.pair() ? "Duplicar el grupo" : "Duplicar", false, () -> duplicate(e)));
            String del = e.pair() ? "Borrar el grupo" : "Borrar";
            items.add(confirmDelete
                ? new MenuItem("¿Seguro? Pulsa otra vez", true, () -> delete(e))
                : new MenuItem(del + "…", true, () -> confirmDelete = true));
        }
        return items;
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

        List<Entry> all = entries();
        int farmsOn = 0;
        for (Entry e : all) if (Boolean.TRUE.equals(e.state())) farmsOn++;
        String subtitle = packs.size() + (packs.size() == 1 ? " paquete" : " paquetes")
            + (farmsOn > 0 ? "  ·  " + farmsOn + (farmsOn == 1 ? " granja encendida" : " granjas encendidas") : "");
        String hint = canEdit ? "⋯ editar / duplicar / borrar / favorito" : "⋯ ver pasos / favorito";
        drawFrame(c, "ACCIONES", subtitle, hint, mx, my);

        int x = panelX + 12;
        int w = panelW - 24;
        int py = bodyTop() + 10;

        // Filtro + chips
        String[] chipText = {"Todos", "Granjas", "Bots", "★"};
        Scope[] chipScope = {Scope.ALL, Scope.FARMS, Scope.BOTS, Scope.FAV};
        int chipsW = 0;
        for (String t : chipText) chipsW += font.width(t) + 14 + 4;
        int fieldW = w - chipsW;
        filter.setBoxBounds(x, py, fieldW, 20);
        filter.renderBox(c, x, py, fieldW, 20, mx, my, delta);
        int cx = x + fieldW + 4;
        for (int i = 0; i < chipText.length; i++) {
            Scope s = chipScope[i];
            int bw = font.width(chipText[i]) + 14;
            button(c, cx, py + 2, bw, 16, chipText[i], scope == s, mx, my, () -> {
                scope = s;
                scroll = 0;
            });
            cx += bw + 4;
        }
        py += 28;

        // "+ Nuevo paquete" en el pie, a la derecha (solo quien puede editar)
        if (canEdit) {
            String nt = "+ Nuevo paquete";
            int nw = font.width(nt) + 16;
            int nx = panelX + panelW - 12 - nw;
            int ny = bodyBottom() + 2;
            greenButton(c, nx, ny, nw, FOOTER_H - 4, nt, mx, my, this::create);
        }

        // Lista
        listTop = py;
        listBottom = bodyBottom() - 6;
        List<Row> rows = rows(all);
        contentH = 0;
        for (Row r : rows) contentH += rowHeight(r);
        int view = listBottom - listTop;
        scroll = Math.max(0, Math.min(scroll, Math.max(0, contentH - view)));

        if (rows.isEmpty()) {
            String msg = packs.isEmpty() ? (canEdit ? "Aún no hay paquetes  ·  crea uno con «+ Nuevo paquete»" : "Aún no hay paquetes.")
                : scope == Scope.FAV && filter.getValue().isBlank() ? "Sin favoritos  ·  ⋯ › Añadir a favoritos"
                : "Nada coincide con el filtro.";
            c.centeredText(font, msg, panelX + panelW / 2, listTop + view / 2 - 4, Theme428.TEXT_SECONDARY);
        } else {
            boolean inList = my >= listTop && my < listBottom;
            int rowW = contentH > view ? w - 8 : w;
            c.enableScissor(x, listTop, x + w, listBottom);
            int ry = listTop - scroll;
            Entry menuEntry = null;
            for (Row r : rows) {
                int h = rowHeight(r);
                if (r.entry != null && r.entry.key().equals(menuFor)) menuEntry = r.entry;
                if (ry + h > listTop && ry < listBottom) {
                    if (r.label != null) label(c, r.label, x + 2, ry + 5);
                    else drawEntry(c, r.entry, x, ry, rowW, inList, mx, my);
                }
                ry += h;
            }
            c.disableScissor();
            if (contentH > view) Theme428.drawScrollbar(c, x + w - 4, listTop, listBottom, contentH, view, scroll, draggingBar);
            if (menuFor != null) {
                if (menuEntry == null) closeMenu();
                else drawMenu(c, menuEntry, mx, my);
            }
        }
    }

    private void drawEntry(GuiGraphicsExtractor c, Entry e, int x, int y, int w, boolean inList, int mx, int my) {
        boolean fullyVisible = y >= listTop && y + ROW_H <= listBottom;
        boolean hoverRow = inList && menuFor == null && over(x, y, w, ROW_H, mx, my);
        Theme428.drawCard(c, x, y, w, ROW_H, hoverRow ? Theme428.CARD_HOVER : Theme428.CARD_BG, hoverRow ? Theme428.BORDER_BRIGHT : Theme428.BORDER_SUBTLE);

        // Botones a la derecha: [▶ On] [■ Off] [1×] [⋯]  o  [▶] [⋯]
        int bh = 16;
        int by = y + (ROW_H - bh) / 2;
        int bx = x + w - 4 - 16;
        int moreX = bx;
        Boolean state = e.state();
        List<int[]> spots = new ArrayList<>();
        List<String> labels = new ArrayList<>();
        List<CommandPack> targets = new ArrayList<>();
        if (e.pair()) {
            if (e.once != null) { labels.add("1×"); targets.add(e.once); }
            labels.add("■ Off"); targets.add(e.off);
            labels.add("▶ On"); targets.add(e.on);
        } else {
            labels.add("▶"); targets.add(e.single);
        }
        bx -= 4;
        for (String l : labels) {
            int bw = l.equals("▶") ? 22 : font.width(l) + 14;
            bx -= bw;
            spots.add(new int[] {bx, bw});
            bx -= 4;
        }
        int buttonsLeft = bx;
        if (fullyVisible) {
            for (int i = 0; i < labels.size(); i++) {
                CommandPack t = targets.get(i);
                // Verde = la acción que toca: encender si está apagada (o no se sabe), apagar si está encendida.
                boolean suggested = e.pair() && (t == e.on ? !Boolean.TRUE.equals(state) : t == e.off && Boolean.TRUE.equals(state));
                if (suggested) greenButton(c, spots.get(i)[0], by, spots.get(i)[1], bh, labels.get(i), mx, my, () -> run(t));
                else button(c, spots.get(i)[0], by, spots.get(i)[1], bh, labels.get(i), false, mx, my, () -> run(t));
            }
            boolean open = e.key().equals(menuFor);
            boolean hm = over(moreX, by, 16, bh, mx, my);
            if (open || hm) Theme428.drawCard(c, moreX, by, 16, bh, Theme428.CARD_HOVER, Theme428.BORDER_SUBTLE);
            c.text(font, "⋯", moreX + (16 - font.width("⋯")) / 2, by + 4, open || hm ? Theme428.TEXT_PRIMARY : Theme428.TEXT_MUTED, false);
            hits.add(new Hit(moreX, by, 16, bh, () -> {
                if (open) closeMenu();
                else {
                    menuFor = e.key();
                    confirmDelete = false;
                    menuX = moreX + 16;
                    menuY = by + bh + 2;
                }
            }));
        }

        // Una línea: [★] Nombre [ON] · meta en gris
        int tx = x + 8;
        int ty = y + (ROW_H - 8) / 2;
        int limit = buttonsLeft - 6;
        if (Favorites.has(e.key())) {
            c.text(font, "★", tx, ty, Theme428.TEXT_PRIMARY, false);
            tx += font.width("★") + 4;
        }
        String shownTitle = Theme428.ellipsize(font, e.title, Math.max(20, (limit - tx) * 2 / 3));
        c.text(font, shownTitle, tx, ty, Theme428.TEXT_PRIMARY, true);
        tx += font.width(shownTitle) + 5;
        if (state != null) {
            String chip = state ? "ON" : "OFF";
            int cw = font.width(chip) + 8;
            if (tx + cw <= limit) {
                int bc = state ? 0xFF2F6B45 : Theme428.BORDER_BRIGHT;
                Theme428.drawCard(c, tx, ty - 2, cw, 11, state ? 0xFF16261C : Theme428.CARD_BG, bc);
                c.text(font, chip, tx + 4, ty, state ? 0xFF5FD38A : Theme428.TEXT_SECONDARY, false);
                tx += cw + 5;
            }
        }

        // Meta: primer comando (o descripción) en gris · pasos · última ejecución
        CommandPack main = e.main();
        StringBuilder meta = new StringBuilder();
        if (!e.pair()) {
            String first = main.description != null && !main.description.isBlank() ? main.description : null;
            if (first == null) {
                for (CommandStep st : main.commands) {
                    if (st.type == CommandStep.Type.COMMAND) {
                        first = "/" + stripSlash(st.value);
                        break;
                    }
                }
            }
            if (first != null) meta.append(first);
            int n = main.commands.size();
            if (meta.length() > 0) meta.append(" · ");
            meta.append(n).append(n == 1 ? " paso" : " pasos");
        } else if (main.description != null && !main.description.isBlank()) {
            meta.append(main.description);
        }
        CommandPack last = e.lastRun();
        if (last != null) {
            if (meta.length() > 0) meta.append(" · ");
            meta.append(ago(last.lastRun));
            if (last.lastBy != null && !last.lastBy.isBlank()) meta.append(" por ").append(last.lastBy);
        } else if (e.pair()) {
            if (meta.length() > 0) meta.append(" · ");
            meta.append("nunca ejecutado");
        }
        if (meta.length() > 0 && limit - tx > 20) {
            c.text(font, Theme428.ellipsize(font, meta.toString(), limit - tx), tx, ty, Theme428.TEXT_MUTED, false);
        }

        // Clic en el resto de la fila: abrir (el On en los pares)
        if (fullyVisible) hits.add(new Hit(x, y, buttonsLeft - x, ROW_H, () -> edit(e.main())));
    }

    /** Botón principal de la propuesta: fondo verde oscuro, borde y texto verdes. */
    private void greenButton(GuiGraphicsExtractor c, int x, int y, int w, int h, String text, int mx, int my, Runnable action) {
        boolean hover = over(x, y, w, h, mx, my) && menuFor == null;
        Theme428.drawCard(c, x, y, w, h, hover ? 0xFF28503A : 0xFF1F3A2A, 0xFF5FD38A);
        c.text(font, text, x + (w - font.width(text)) / 2, y + (h - 7) / 2, 0xFFC8F5D8, false);
        hits.add(new Hit(x, y, w, h, action));
    }

    private void drawMenu(GuiGraphicsExtractor c, Entry e, int mx, int my) {
        List<MenuItem> items = menuItems(e);
        int mw = 0;
        for (MenuItem it : items) mw = Math.max(mw, font.width(it.text));
        mw += 16;
        int mh = items.size() * MENU_ROW_H + 4;
        int x = Math.max(panelX + 6, menuX - mw);
        int y = menuY;
        if (y + mh > panelY + panelH - 4) y = Math.max(panelY + 4, menuY - 24 - mh);
        c.nextStratum();
        Theme428.drawCard(c, x, y, mw, mh, Theme428.HEADER_BG, Theme428.BORDER_BRIGHT);
        for (int i = 0; i < items.size(); i++) {
            MenuItem it = items.get(i);
            int ry = y + 2 + i * MENU_ROW_H;
            boolean hover = over(x, ry, mw, MENU_ROW_H, mx, my);
            if (it.danger && confirmDelete) c.fill(x + 1, ry, x + mw - 1, ry + MENU_ROW_H, 0xFF5A2229);
            else if (hover) c.fill(x + 1, ry, x + mw - 1, ry + MENU_ROW_H, Theme428.CARD_SELECTED);
            if (it.danger && i > 0) c.fill(x + 4, ry, x + mw - 4, ry + 1, Theme428.BORDER_SUBTLE);
            int color = it.danger ? 0xFFFCA5A5 : hover ? Theme428.TEXT_PRIMARY : Theme428.TEXT_SECONDARY;
            c.text(font, it.text, x + 8, ry + 4, color, false);
            menuHits.add(new Hit(x, ry, mw, MENU_ROW_H, it.action));
        }
        menuHits.add(new Hit(x, y, mw, mh, () -> {}));
    }

    private static String ago(long when) {
        long s = Math.max(0, (System.currentTimeMillis() - when) / 1000);
        if (s < 60) return "hace un momento";
        long m = s / 60;
        if (m < 60) return "hace " + m + " min";
        long h = m / 60;
        if (h < 24) return "hace " + h + " h";
        long d = h / 24;
        return d == 1 ? "hace 1 día" : "hace " + d + " días";
    }

    // ---------------------------------------------------------------- entrada

    @Override
    public boolean mouseClicked(MouseButtonEvent event428, boolean doubleClick428) {
        double mx = event428.x(), my = event428.y(); int button = MouseButtons428.classic(event428);
        if (menuFor != null) {
            if (button == 0) {
                for (Hit h : List.copyOf(menuHits)) {
                    if (h.contains(mx, my)) {
                        h.action().run();
                        return true;
                    }
                }
            }
            // Clic fuera del menú: solo lo cierra.
            closeMenu();
            return true;
        }
        if (button == 0 && contentH > listBottom - listTop && mx >= panelX + panelW - 20 && mx < panelX + panelW - 6 && my >= listTop && my < listBottom) {
            draggingBar = true;
            dragTo(my);
            return true;
        }
        return super.mouseClicked(event428, doubleClick428);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event428, double dx, double dy) {
        double mx = event428.x(), my = event428.y(); int button = MouseButtons428.classic(event428);
        if (draggingBar && button == 0) {
            dragTo(my);
            return true;
        }
        return super.mouseDragged(event428, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event428) {
        double mx = event428.x(), my = event428.y(); int button = MouseButtons428.classic(event428);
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
        if (keyCode == InputConstants.KEY_ESCAPE && menuFor != null) {
            closeMenu();
            return true;
        }
        return super.keyPressed(event428);
    }

    private static List<CommandPack> decode(String json) {
        List<CommandPack> r = GSON.fromJson(json, TYPE);
        if (r == null) r = new ArrayList<>();
        r = new ArrayList<>(r);
        r.sort(Comparator.comparing(p -> p.name == null ? "" : p.name, String.CASE_INSENSITIVE_ORDER));
        return r;
    }

    /** Paquetes favoritos, por servidor, en config/carpet428/action_favorites.json (solo en este cliente). */
    private static final class Favorites {
        private static final Path CFG = FabricLoader.getInstance().getConfigDir().resolve("carpet428/action_favorites.json");
        private static Map<String, List<String>> data;

        private static String serverKey() {
            ServerData info = Minecraft.getInstance().getCurrentServer();
            if (info != null && info.ip != null) return info.ip.toLowerCase(Locale.ROOT);
            return "local";
        }

        private static List<String> list() {
            if (data == null) {
                data = new LinkedHashMap<>();
                try {
                    if (Files.exists(CFG)) {
                        Map<String, List<String>> read = GSON.fromJson(Files.readString(CFG), new TypeToken<Map<String, List<String>>>() {}.getType());
                        if (read != null) read.forEach((k, v) -> data.put(k, new ArrayList<>(v != null ? v : List.of())));
                    }
                } catch (Exception ignored) { }
            }
            return data.computeIfAbsent(serverKey(), k -> new ArrayList<>());
        }

        static boolean has(String id) {
            return list().contains(id);
        }

        static void toggle(String id) {
            List<String> l = list();
            if (!l.remove(id)) l.add(id);
            save();
        }

        static void remove(String id) {
            if (list().remove(id)) save();
        }

        private static void save() {
            try {
                Files.createDirectories(CFG.getParent());
                Files.writeString(CFG, GSON.toJson(data));
            } catch (Exception ignored) { }
        }
    }
}
