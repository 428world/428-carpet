package smp.carpet428.client;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.Nullable;
import com.mojang.blaze3d.platform.InputConstants;
import smp.carpet428.client.ui.Theme428;
import smp.carpet428.client.ui.UiTextField;
import smp.carpet428.network.ScreenOpenNetworking.DockState;
import smp.carpet428.network.ScreenOpenNetworking.WaypointInfo;

/**
 * Apartado Waypoints del menú. Lista los puntos globales agrupados por dimensión (la actual primero), ordenados por
 * cercanía o A-Z. Un único campo busca y, con "+ Aquí", guarda un punto con ese nombre (y abre el selector de icono).
 * Cada fila: icono (clic = icono y color), Dock, Copiar, Ir (creativo/espectador), renombrar y borrar.
 */
final class WaypointsScreen extends MenuSubScreen {
    private static final int ROW_H = 30;
    private static final int GROUP_H = 16;
    private static final int ICON_STRIDE = 22;
    private static final String OVERWORLD = "minecraft:overworld";
    private static final String NETHER = "minecraft:the_nether";
    private static final String END = "minecraft:the_end";
    /** Mismo orden que WaypointStore.COLORS en el servidor. */
    private static final List<String> COLOR_NAMES = List.of("azul", "verde", "ambar", "rojo", "morado", "cian", "rosa", "gris");
    private static final int[] COLOR_RGB = {0xFF5B9BF0, 0xFF5FCB7A, 0xFFF0B44B, 0xFFE5605A, 0xFFA77BEA, 0xFF4FC9D6, 0xFFE77FB6, 0xFF9A9AA6};

    private UiTextField field;
    private UiTextField renameField;
    private int scroll;
    private boolean byDistance = true;
    private String lastQuery = "";
    private boolean overwriteArmed;

    /** Waypoint cuyo botón de borrar ya pidió confirmación. */
    private @Nullable String deleteArmed;

    /** Waypoint que se está renombrando en su propia fila. */
    private @Nullable String renaming;
    /** Waypoint cuyo icono se está eligiendo (selector de bloques sobre la lista). */
    private @Nullable String iconFor;
    /** El selector se abrió justo después de crear el punto: muestra "Omitir" y no se cierra aunque aún no esté en la lista. */
    private boolean iconForNew;
    private UiTextField iconSearch;
    private int iconScroll;
    private int ovX;
    private int ovY;
    private int ovW;
    private int ovH;
    private @Nullable String firstIconMatch;
    private final List<Hit> iconHits = new ArrayList<>();
    private record BlockIcon(ItemStack stack, String id, String search) {}
    private static List<BlockIcon> blockIcons;

    private int renameX;
    private int renameY;
    private int renameW;
    private int renameH;

    WaypointsScreen(@Nullable Screen parent) {
        super("Waypoints", parent);
    }

    @Override
    protected void init() {
        layout();
        String prevField = field != null ? field.getValue() : "";
        String prevRename = renameField != null ? renameField.getValue() : "";
        field = new UiTextField(font, panelX + 12, bodyTop() + 10, 200, 20, "Buscar o escribe un nombre para guardar aquí…");
        field.setMaxLength(32);
        field.setValue(prevField);
        addWidget(field);
        renameField = new UiTextField(font, -500, -500, 100, 16, "Nuevo nombre");
        renameField.setMaxLength(32);
        renameField.setValue(prevRename);
        addWidget(renameField);
        String prevIcon = iconSearch != null ? iconSearch.getValue() : "";
        iconSearch = new UiTextField(font, -500, -500, 100, 16, "Buscar bloque u objeto…");
        iconSearch.setMaxLength(40);
        iconSearch.setValue(prevIcon);
        addWidget(iconSearch);
        if (iconFor != null) setFocused(iconSearch);
        else if (renaming != null) setFocused(renameField);
        else setInitialFocus(field);
        Menu428Screen.requestState();
    }

    // ---------------------------------------------------------------- acciones

    private List<WaypointInfo> all() {
        DockState s = state();
        return s.waypointList != null ? s.waypointList : List.of();
    }

    private static @Nullable WaypointInfo find(List<WaypointInfo> list, String name) {
        for (WaypointInfo wp : list) {
            if (wp.name.equalsIgnoreCase(name)) return wp;
        }
        return null;
    }

    private static boolean validName(String name) {
        return name.matches("[A-Za-z0-9_-]{1,32}");
    }

    private void save() {
        String name = field.getValue().trim();
        if (!validName(name)) {
            setFooter("Nombre inválido: solo letras, números, '-' o '_' (máx. 32).", true);
            return;
        }
        WaypointInfo existing = find(all(), name);
        if (existing != null && !overwriteArmed) {
            overwriteArmed = true;
            setFooter("\"" + existing.name + "\" ya existe: pulsa otra vez para moverlo a tu posición.", true);
            return;
        }
        overwriteArmed = false;
        command("waypoints add " + name, false);
        field.setValue("");
        setFooter(existing != null ? "\"" + name + "\" movido a tu posición." : "\"" + name + "\" guardado: elige su icono.", false);
        Menu428Screen.requestState();
        if (existing == null) {
            openIconPicker(name);
            iconForNew = true;
        }
    }

    private void copy(WaypointInfo wp) {
        if (minecraft == null) return;
        String text = wp.x + " " + wp.y + " " + wp.z;
        minecraft.keyboardHandler.setClipboard(text);
        setFooter("Copiado: " + text, false);
    }

    private void startRename(String name) {
        deleteArmed = null;
        renaming = name;
        renameField.setValue(name);
        setFocused(renameField);
    }

    private void cancelRename() {
        if (renaming == null) return;
        renaming = null;
        renameField.setBoxBounds(-500, -500, 1, 1);
        setFocused(field);
    }

    private void confirmRename() {
        String old = renaming;
        if (old == null) return;
        String next = renameField.getValue().trim();
        if (next.equals(old)) {
            cancelRename();
            return;
        }
        if (!validName(next)) {
            setFooter("Nombre inválido: solo letras, números, '-' o '_' (máx. 32).", true);
            return;
        }
        WaypointInfo clash = find(all(), next);
        if (clash != null && !clash.name.equalsIgnoreCase(old)) {
            setFooter("Ya existe un waypoint llamado \"" + clash.name + "\".", true);
            return;
        }
        command("waypoints rename " + old + " " + next, false);
        WaypointDock.rename(old, next);
        setFooter("\"" + old + "\" ahora se llama \"" + next + "\".", false);
        cancelRename();
        Menu428Screen.requestState();
    }

    private void setColor(String name, String color) {
        command("waypoints color " + name + " " + color, false);
        WaypointInfo wp = find(all(), name);
        if (wp != null) wp.color = color;
        Menu428Screen.requestState();
    }

    private void delete(WaypointInfo wp) {
        if (!wp.name.equals(deleteArmed)) {
            deleteArmed = wp.name;
            setFooter("Pulsa otra vez para borrar \"" + wp.name + "\".", true);
            return;
        }
        deleteArmed = null;
        command("waypoints del " + wp.name, false);
        if (WaypointDock.isPinned(wp.name)) WaypointDock.toggle(wp.name);
        setFooter("Waypoint \"" + wp.name + "\" borrado.", false);
        Menu428Screen.requestState();
    }

    private void togglePin(WaypointInfo wp) {
        WaypointDock.toggle(wp.name);
        setFooter(WaypointDock.isPinned(wp.name) ? "\"" + wp.name + "\" fijado en el dock (" + ScreenKeybinds.quickDockKeyName() + ")." : "\"" + wp.name + "\" quitado del dock.", false);
    }

    private void openIconPicker(String name) {
        cancelRename();
        deleteArmed = null;
        iconFor = name;
        iconForNew = false;
        iconSearch.setValue("");
        iconScroll = 0;
        setFocused(iconSearch);
    }

    private void closeIconPicker() {
        iconFor = null;
        iconForNew = false;
        iconSearch.setBoxBounds(-500, -500, 1, 1);
        setFocused(field);
    }

    private void setIcon(String name, String id) {
        command("waypoints icon " + name + " " + id, false);
        boolean clear = "minecraft:air".equals(id);
        WaypointInfo wp = find(all(), name);
        if (wp != null) wp.icon = clear ? "" : id;
        setFooter(clear ? "\"" + name + "\" sin icono." : "Icono de \"" + name + "\" guardado.", false);
        closeIconPicker();
        Menu428Screen.requestState();
    }

    private static List<BlockIcon> blockIcons() {
        if (blockIcons == null) {
            List<BlockIcon> out = new ArrayList<>();
            BuiltInRegistries.ITEM.stream()
                .filter(i -> i != Items.AIR)
                .forEach(i -> {
                    ItemStack st = new ItemStack(i);
                    String id = BuiltInRegistries.ITEM.getKey(i).toString();
                    out.add(new BlockIcon(st, id, (id + " " + st.getHoverName().getString()).toLowerCase(Locale.ROOT)));
                });
            blockIcons = out;
        }
        return blockIcons;
    }

    // ---------------------------------------------------------------- utilidades

    private String dimHere() {
        return minecraft.player.level().dimension().identifier().toString();
    }

    static String dimName(String dim) {
        if (dim == null) return "?";
        return switch (dim) {
            case OVERWORLD -> "Overworld";
            case NETHER -> "Nether";
            case END -> "End";
            default -> dim.contains(":") ? dim.substring(dim.indexOf(':') + 1) : dim;
        };
    }

    private static int dimOrder(String dim) {
        if (OVERWORLD.equals(dim)) return 0;
        if (NETHER.equals(dim)) return 1;
        if (END.equals(dim)) return 2;
        return 3;
    }

    static int colorOf(WaypointInfo wp) {
        int i = wp.color != null ? COLOR_NAMES.indexOf(wp.color) : -1;
        if (i < 0) i = Math.floorMod(wp.name.toLowerCase(Locale.ROOT).hashCode(), COLOR_RGB.length - 1);
        return COLOR_RGB[i];
    }

    /** Posición x/z del waypoint vista desde la dimensión del jugador (Nether ↔ Overworld ×8), o null si no se puede comparar. */
    private static double @Nullable [] projected(WaypointInfo wp, String here) {
        double x = wp.x + 0.5;
        double z = wp.z + 0.5;
        if (here.equals(wp.dimension)) return new double[] {x, z};
        if (OVERWORLD.equals(here) && NETHER.equals(wp.dimension)) return new double[] {x * 8, z * 8};
        if (NETHER.equals(here) && OVERWORLD.equals(wp.dimension)) return new double[] {x / 8, z / 8};
        return null;
    }

    private double distance(WaypointInfo wp, String here) {
        double[] p = projected(wp, here);
        if (p == null) return Double.MAX_VALUE;
        double dx = p[0] - minecraft.player.getX();
        double dz = p[1] - minecraft.player.getZ();
        return Math.sqrt(dx * dx + dz * dz);
    }

    private static String formatDistance(double d) {
        if (d < 1000) return Math.round(d) + " m";
        return String.format(Locale.ROOT, "%.1f km", d / 1000);
    }

    /** "≙ OW x, z" para un punto del Nether, "≙ Nether x, z" para uno del Overworld visto desde el Nether. */
    private static @Nullable String equivalence(WaypointInfo wp, String here) {
        if (NETHER.equals(wp.dimension)) return "≙ OW " + wp.x * 8 + ", " + wp.z * 8;
        if (OVERWORLD.equals(wp.dimension) && NETHER.equals(here)) return "≙ Nether " + Math.floorDiv(wp.x, 8) + ", " + Math.floorDiv(wp.z, 8);
        return null;
    }

    private void primaryButton(GuiGraphicsExtractor c, int x, int y, int w, int h, String label, int mx, int my, Runnable action) {
        boolean hover = over(x, y, w, h, mx, my);
        int accent = Theme428.ACCENT_GOLD;
        c.fill(x, y, x + w, y + h, Theme428.lerpColor(0xFF1C1C22, accent, hover ? 0.30f : 0.16f));
        c.outline(x, y, w, h, Theme428.withAlpha(accent, 0xCC));
        c.text(font, label, x + (w - font.width(label)) / 2, y + (h - 8) / 2, Theme428.TEXT_PRIMARY);
        hits.add(new Hit(x, y, w, h, action));
    }

    private record Row(@Nullable String group, @Nullable WaypointInfo wp) {
        int height() {
            return wp != null ? ROW_H : GROUP_H;
        }
    }

    // ---------------------------------------------------------------- render

    @Override
    public void extractRenderState(GuiGraphicsExtractor c) {
        int mx = c.mouseX();
        int my = c.mouseY();
        float delta = c.partialTicks();
        super.extractRenderState(c);
        hits.clear();
        if (minecraft == null || minecraft.player == null) return;
        layout();
        List<WaypointInfo> list = all();
        boolean canTp = minecraft.player.isCreative() || minecraft.player.isSpectator();
        String here = dimHere();
        boolean picking = iconFor != null;
        int pmx = picking ? -9999 : mx;
        int pmy = picking ? -9999 : my;

        String q = field.getValue().trim();
        if (!q.equals(lastQuery)) {
            lastQuery = q;
            overwriteArmed = false;
            scroll = 0;
        }
        boolean valid = validName(q);
        WaypointInfo exact = valid ? find(list, q) : null;

        String coordsHere = minecraft.player.getBlockX() + ", " + minecraft.player.getBlockY() + ", " + minecraft.player.getBlockZ();
        String hint;
        if (picking) hint = "Enter elige el primer objeto  ·  Esc cierra";
        else if (renaming != null) hint = "Enter guarda el nuevo nombre  ·  Esc cancela";
        else if (!q.isEmpty() && !valid) hint = "Para guardar: solo letras, números, '-' o '_' (máx. 32)";
        else hint = "Tus coords: " + coordsHere + "  ·  clic en el icono para cambiarlo";
        int n = list.size();
        drawFrame(c, "Waypoints", n + (n == 1 ? " punto" : " puntos") + " · compartidos", hint, pmx, pmy);

        // Orden, a la izquierda del ×.
        int sortY = panelY + 12;
        int azX = panelX + panelW - 28 - 6 - 30;
        int nearX = azX - 4 - 42;
        button(c, nearX, sortY, 42, 18, "Cerca", byDistance, pmx, pmy, () -> { byDistance = true; scroll = 0; });
        button(c, azX, sortY, 30, 18, "A-Z", !byDistance, pmx, pmy, () -> { byDistance = false; scroll = 0; });

        // Campo único: busca y, si el nombre es válido, "+ Aquí" lo guarda.
        int x = panelX + 12;
        int w = panelW - 24;
        int top = bodyTop() + 10;
        int addW = valid ? 70 : 0;
        int fw = w - (valid ? addW + 6 : 0);
        field.setBoxBounds(x, top, fw, 20);
        field.renderBox(c, x, top, fw, 20, pmx, pmy, delta);
        if (valid) {
            String label = exact == null ? "+ Aquí" : overwriteArmed ? "¿Mover?" : "↻ Aquí";
            primaryButton(c, x + fw + 6, top, addW, 20, label, pmx, pmy, this::save);
        }

        int listTop = top + 28;
        int listBottom = bodyBottom() - 6;
        String tooltip = null;
        if (list.isEmpty()) {
            c.text(font, "Todavía no hay waypoints. Escribe un nombre y pulsa + Aquí.", x, listTop + 4, Theme428.TEXT_SECONDARY, false);
        } else {
            tooltip = drawList(c, list, q, valid, here, canTp, x, w, listTop, listBottom, pmx, pmy, delta);
        }

        if (picking) {
            WaypointInfo wp = find(list, iconFor);
            if (wp == null && !iconForNew) {
                closeIconPicker();
            } else {
                hits.clear();
                iconHits.clear();
                drawIconPicker(c, iconFor, wp, mx, my, delta);
                iconHits.addAll(hits);
                hits.clear();
                return;
            }
        }
        if (tooltip != null) c.setTooltipForNextFrame(font, Component.literal(tooltip), mx, my);
    }

    /** Dibuja la lista agrupada; devuelve el tooltip que toque mostrar, si hay. */
    private @Nullable String drawList(GuiGraphicsExtractor c, List<WaypointInfo> list, String q, boolean valid, String here, boolean canTp,
                                      int x, int w, int listTop, int listBottom, int mx, int my, float delta) {
        // Filtra, agrupa por dimensión (la actual primero) y ordena.
        String needle = q.toLowerCase(Locale.ROOT);
        Map<String, List<WaypointInfo>> groups = new LinkedHashMap<>();
        list.stream()
            .filter(wp -> needle.isEmpty() || wp.name.toLowerCase(Locale.ROOT).contains(needle))
            .sorted(Comparator.<WaypointInfo>comparingInt(wp -> here.equals(wp.dimension) ? -1 : dimOrder(wp.dimension))
                .thenComparing(wp -> wp.dimension == null ? "" : wp.dimension))
            .forEach(wp -> groups.computeIfAbsent(wp.dimension == null ? "?" : wp.dimension, k -> new ArrayList<>()).add(wp));
        if (groups.isEmpty()) {
            String msg = "Ningún waypoint coincide con \"" + q + "\"." + (valid ? " Pulsa + Aquí o Enter para guardarlo." : "");
            c.text(font, Theme428.ellipsize(font, msg, w), x, listTop + 4, Theme428.TEXT_SECONDARY, false);
            return null;
        }
        Comparator<WaypointInfo> byName = Comparator.comparing(wp -> wp.name, String.CASE_INSENSITIVE_ORDER);
        List<Row> rows = new ArrayList<>();
        for (Map.Entry<String, List<WaypointInfo>> e : groups.entrySet()) {
            List<WaypointInfo> g = e.getValue();
            g.sort(byDistance ? Comparator.<WaypointInfo>comparingDouble(wp -> distance(wp, here)).thenComparing(byName) : byName);
            String label = dimName(e.getKey()).toUpperCase(Locale.ROOT) + (here.equals(e.getKey()) ? " · AQUÍ" : "") + " · " + g.size();
            rows.add(new Row(label, null));
            for (WaypointInfo wp : g) rows.add(new Row(null, wp));
        }

        int total = rows.stream().mapToInt(Row::height).sum();
        int maxScroll = Math.max(0, total - (listBottom - listTop));
        scroll = Math.clamp(scroll, 0, maxScroll);
        int rw = w - (maxScroll > 0 ? 8 : 0);
        int firstHit = hits.size();
        boolean renameVisible = false;
        boolean inList = my >= listTop && my < listBottom;
        String tooltip = null;

        c.enableScissor(x, listTop, x + w, listBottom);
        int y = listTop - scroll;
        for (Row row : rows) {
            int h = row.height();
            if (y + h <= listTop || y >= listBottom) {
                y += h;
                continue;
            }
            if (row.wp == null) {
                label(c, row.group, x + 2, y + 5);
                y += h;
                continue;
            }
            WaypointInfo wp = row.wp;
            int ry = y;
            int ch = ROW_H - 3;
            boolean editing = wp.name.equals(renaming);
            boolean armed = wp.name.equals(deleteArmed);
            boolean hover = over(x, ry, rw, ch, mx, my);
            Theme428.drawCard(c, x, ry, rw, ch, editing || armed ? Theme428.CARD_SELECTED : hover ? Theme428.CARD_HOVER : Theme428.CARD_BG,
                editing || armed ? Theme428.BORDER_BRIGHT : Theme428.BORDER_SUBTLE);

            // Icono: clic para elegir icono y color.
            int ix = x + 4;
            int iy = ry + (ch - 20) / 2;
            boolean iconHover = inList && over(ix, iy, 20, 20, mx, my);
            Theme428.drawCard(c, ix, iy, 20, 20, iconHover ? Theme428.CARD_HOVER : 0xFF141418, iconHover ? Theme428.BORDER_BRIGHT : Theme428.BORDER_SUBTLE);
            if (WaypointDock.hasIcon(wp)) {
                c.item(WaypointDock.icon(wp), ix + 2, iy + 2);
            } else {
                c.fill(ix + 6, iy + 6, ix + 14, iy + 14, colorOf(wp));
            }
            hits.add(new Hit(ix, iy, 20, 20, () -> openIconPicker(wp.name)));
            if (iconHover) tooltip = "Icono y color";

            // Botones a la derecha: borrar, renombrar, Ir, Copiar, Dock.
            int by = ry + (ch - 16) / 2;
            int right = x + rw - 4;
            if (armed) {
                int dw = font.width("¿Borrar?") + 12;
                right -= dw;
                button(c, right, by, dw, 16, "¿Borrar?", true, mx, my, () -> delete(wp));
            } else {
                right -= 16;
                button(c, right, by, 16, 16, "×", false, mx, my, () -> delete(wp));
                if (inList && over(right, by, 16, 16, mx, my)) tooltip = "Borrar";
            }
            right -= 3;
            right -= 16;
            button(c, right, by, 16, 16, "✎", editing, mx, my, () -> { if (editing) cancelRename(); else startRename(wp.name); });
            if (inList && over(right, by, 16, 16, mx, my)) tooltip = "Renombrar";
            right -= 3;
            if (canTp) {
                right -= 22;
                button(c, right, by, 22, 16, "Ir", false, mx, my, () -> command("waypoints tp " + wp.name, true));
                right -= 3;
            }
            right -= 40;
            button(c, right, by, 40, 16, "Copiar", false, mx, my, () -> copy(wp));
            right -= 3;
            boolean pinned = WaypointDock.isPinned(wp.name);
            right -= 16;
            button(c, right, by, 16, 16, "", pinned, mx, my, () -> togglePin(wp));
            boolean pinHover = inList && over(right, by, 16, 16, mx, my);
            DockOverlay428.drawPin(c, right + 2, by + 2, pinned || pinHover ? Theme428.TEXT_PRIMARY : Theme428.TEXT_SECONDARY);
            if (pinHover) tooltip = (pinned ? "Quitar del dock (" : "Fijar en el dock (") + ScreenKeybinds.quickDockKeyName() + ")";
            right -= 6;

            // Dos líneas: nombre (+ distancia) y coordenadas.
            int nx = ix + 26;
            int avail = right - nx;
            int line1 = ry + 5;
            int line2 = ry + 16;
            if (editing) {
                renameVisible = true;
                int fwr = Math.max(60, avail);
                renameField.setBoxBounds(nx, ry + (ch - 16) / 2, fwr, 16);
                renameX = nx;
                renameY = ry + (ch - 16) / 2;
                renameW = fwr;
                renameH = 16;
                renameField.renderBox(c, nx, renameY, fwr, 16, mx, my, delta);
            } else {
                String dist = null;
                int arrow = -1;
                if (here.equals(wp.dimension)) {
                    double d = distance(wp, here);
                    dist = d < 2 ? "aquí" : formatDistance(d);
                    if (d >= 2) arrow = WaypointArrow.index(minecraft.player, wp);
                }
                int arrowW = arrow >= 0 ? WaypointArrow.SIZE + 3 : 0;
                int distW = dist != null ? font.width(dist) + 6 + arrowW : 0;
                String name = Theme428.ellipsize(font, wp.name, Math.max(20, avail - distW));
                c.text(font, name, nx, line1, Theme428.TEXT_PRIMARY, false);
                if (dist != null) {
                    int dx = nx + font.width(name) + 6;
                    if (arrow >= 0) WaypointArrow.draw(c, arrow, dx, line1, Theme428.ACCENT_GOLD);
                    c.text(font, dist, dx + arrowW, line1, Theme428.ACCENT_GOLD, false);
                }
                if (wp.createdBy != null && !wp.createdBy.isEmpty() && inList && over(nx, ry, font.width(name), ch, mx, my)) {
                    tooltip = "Guardado por " + wp.createdBy;
                }
                String coords = wp.x + ", " + wp.y + ", " + wp.z;
                String eq = equivalence(wp, here);
                String sub = eq != null ? coords + "  " + eq : coords;
                c.text(font, Theme428.ellipsize(font, sub, avail), nx, line2, Theme428.TEXT_MUTED, false);
            }
            y += h;
        }
        c.disableScissor();
        if (maxScroll > 0) {
            Theme428.drawScrollbar(c, x + w - 4, listTop, listBottom, total, listBottom - listTop, scroll, false);
        }
        // Los botones de filas cortadas por el borde de la lista no deben responder fuera de ella.
        for (int i = hits.size() - 1; i >= firstHit; i--) {
            Hit hit = hits.get(i);
            if (hit.y() < listTop || hit.y() + hit.h() > listBottom) hits.remove(i);
        }
        if (renaming != null && !renameVisible) {
            renameField.setBoxBounds(-500, -500, 1, 1);
            renameW = 0;
        }
        return tooltip;
    }

    private void drawIconPicker(GuiGraphicsExtractor c, String name, @Nullable WaypointInfo wp, int mx, int my, float delta) {
        c.fill(panelX + 1, bodyTop(), panelX + panelW - 1, bodyBottom(), 0xB0000000);
        ovW = Math.min(460, panelW - 24);
        ovH = bodyBottom() - bodyTop() - 16;
        ovX = panelX + (panelW - ovW) / 2;
        ovY = bodyTop() + 8;
        String currentIcon = wp != null && wp.icon != null ? wp.icon : "";
        Theme428.drawCard(c, ovX, ovY, ovW, ovH, 0xFF16161B, Theme428.BORDER_BRIGHT);
        int bx = ovX + ovW - 6 - 18;
        button(c, bx, ovY + 4, 18, 16, "×", false, mx, my, this::closeIconPicker);
        int titleMax = bx - 8 - (ovX + 8);
        if (iconForNew) {
            int sw = font.width("Omitir") + 12;
            button(c, bx - 4 - sw, ovY + 4, sw, 16, "Omitir", false, mx, my, this::closeIconPicker);
            titleMax -= sw + 4;
        } else if (!currentIcon.isEmpty()) {
            int sw = font.width("Sin icono") + 12;
            button(c, bx - 4 - sw, ovY + 4, sw, 16, "Sin icono", false, mx, my, () -> setIcon(name, "minecraft:air"));
            titleMax -= sw + 4;
        }
        c.text(font, Theme428.ellipsize(font, "ICONO DE " + name.toUpperCase(Locale.ROOT), titleMax), ovX + 8, ovY + 9, Theme428.TEXT_MUTED, false);

        // Color: se usa cuando no hay icono (y en el futuro como acento).
        int cy0 = ovY + 26;
        c.text(font, "COLOR", ovX + 8, cy0 + 3, Theme428.TEXT_MUTED, false);
        int current = wp != null && wp.color != null ? COLOR_NAMES.indexOf(wp.color) : -1;
        for (int i = 0; i < COLOR_RGB.length; i++) {
            int sx = ovX + 48 + i * 17;
            boolean hover = over(sx, cy0, 13, 13, mx, my);
            if (i == current || hover) c.outline(sx - 2, cy0 - 2, 17, 17, i == current ? Theme428.TEXT_PRIMARY : Theme428.BORDER_BRIGHT);
            c.fill(sx, cy0, sx + 13, cy0 + 13, COLOR_RGB[i]);
            String color = COLOR_NAMES.get(i);
            hits.add(new Hit(sx - 2, cy0 - 2, 17, 17, () -> setColor(name, color)));
        }

        int fy = cy0 + 20;
        iconSearch.setBoxBounds(ovX + 8, fy, ovW - 16, 18);
        iconSearch.renderBox(c, ovX + 8, fy, ovW - 16, 18, mx, my, delta);

        String q = iconSearch.getValue().trim().toLowerCase(Locale.ROOT);
        List<BlockIcon> items = q.isEmpty() ? blockIcons() : blockIcons().stream().filter(b -> b.search.contains(q)).toList();
        firstIconMatch = items.isEmpty() ? null : items.get(0).id;
        int gx = ovX + 8;
        int gy = fy + 24;
        int gw = ovW - 16 - 6;
        int gh = ovY + ovH - 6 - gy;
        if (items.isEmpty()) {
            c.text(font, "Ningún objeto coincide con \"" + q + "\".", gx, gy + 4, Theme428.TEXT_SECONDARY, false);
            return;
        }
        int cols = Math.max(1, (gw + 2) / ICON_STRIDE);
        int rows = (items.size() + cols - 1) / cols;
        int total = rows * ICON_STRIDE;
        int maxScroll = Math.max(0, total - gh);
        iconScroll = Math.clamp(iconScroll, 0, maxScroll);
        String tip = null;
        c.enableScissor(gx, gy, gx + gw, gy + gh);
        for (int r = iconScroll / ICON_STRIDE; r < rows; r++) {
            int cy = gy + r * ICON_STRIDE - iconScroll;
            if (cy >= gy + gh) break;
            for (int col = 0; col < cols; col++) {
                int idx = r * cols + col;
                if (idx >= items.size()) break;
                BlockIcon b = items.get(idx);
                int cx = gx + col * ICON_STRIDE;
                boolean inView = my >= gy && my < gy + gh;
                boolean hover = inView && over(cx, cy, 20, 20, mx, my);
                boolean sel = b.id.equals(currentIcon);
                Theme428.drawCard(c, cx, cy, 20, 20, sel ? Theme428.CARD_SELECTED : hover ? Theme428.CARD_HOVER : Theme428.CARD_BG,
                    sel ? Theme428.TEXT_PRIMARY : hover ? Theme428.BORDER_BRIGHT : Theme428.BORDER_SUBTLE);
                c.item(b.stack, cx + 2, cy + 2);
                if (hover) tip = b.stack.getHoverName().getString();
                int y0 = Math.max(cy, gy);
                int y1 = Math.min(cy + 20, gy + gh);
                if (y1 > y0) hits.add(new Hit(cx, y0, 20, y1 - y0, () -> setIcon(name, b.id)));
            }
        }
        c.disableScissor();
        if (maxScroll > 0) Theme428.drawScrollbar(c, gx + gw + 2, gy, gy + gh, total, gh, iconScroll, false);
        if (tip != null) c.setTooltipForNextFrame(font, Component.literal(tip), mx, my);
    }

    // ---------------------------------------------------------------- entrada

    @Override
    public boolean mouseClicked(MouseButtonEvent event428, boolean doubleClick428) {
        double mx = event428.x(), my = event428.y(); int button = MouseButtons428.classic(event428);
        if (iconFor != null) {
            if (button == 0) {
                for (Hit hit : List.copyOf(iconHits)) {
                    if (hit.contains(mx, my)) {
                        hit.action().run();
                        return true;
                    }
                }
            }
            boolean inside = mx >= ovX && mx < ovX + ovW && my >= ovY && my < ovY + ovH;
            if (!inside) {
                closeIconPicker();
                return true;
            }
            return super.mouseClicked(event428, doubleClick428);
        }
        if (renaming != null) {
            if (!over(renameX, renameY, renameW, renameH, (int) mx, (int) my)) cancelRename();
        }
        if (deleteArmed != null) {
            String armed = deleteArmed;
            boolean result = super.mouseClicked(event428, doubleClick428);
            if (armed.equals(deleteArmed)) deleteArmed = null; // clic en otro sitio: se desarma
            return result;
        }
        return super.mouseClicked(event428, doubleClick428);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double h, double v) {
        if (iconFor != null) {
            iconScroll -= (int) Math.signum(v) * ICON_STRIDE;
            return true;
        }
        scroll -= (int) Math.signum(v) * ROW_H;
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event428) {
        int keyCode = event428.key(), scanCode = event428.keycode(), modifiers = event428.modifiers();
        boolean enter = keyCode == InputConstants.KEY_RETURN || keyCode == InputConstants.KEY_NUMPADENTER;
        if (iconFor != null) {
            if (keyCode == InputConstants.KEY_ESCAPE) {
                closeIconPicker();
                return true;
            }
            if (enter) {
                if (firstIconMatch != null) setIcon(iconFor, firstIconMatch);
                return true;
            }
            return super.keyPressed(event428);
        }
        if (renaming != null) {
            if (enter) {
                confirmRename();
                return true;
            }
            if (keyCode == InputConstants.KEY_ESCAPE) {
                cancelRename();
                return true;
            }
        }
        if (deleteArmed != null && keyCode == InputConstants.KEY_ESCAPE) {
            deleteArmed = null;
            return true;
        }
        if (field.isFocused() && enter) {
            save();
            return true;
        }
        return super.keyPressed(event428);
    }
}
