package smp.carpet428.client;
import smp.carpet428.finder.FinderHints;
import net.minecraft.core.BlockPos;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;

import com.google.gson.Gson;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.Nullable;
import com.mojang.blaze3d.platform.InputConstants;
import smp.carpet428.client.ui.Theme428;
import smp.carpet428.client.ui.UiTextField;
import smp.carpet428.network.FinderNetworking;
import smp.carpet428.network.FinderQueryPayload;
import smp.carpet428.network.ScreenOpenNetworking.DockState;

/**
 * Apartado Buscar del menú: ítem con autocompletado e icono, lugar (cerca, un almacén o todos)
 * y el resultado dentro de la pantalla. "Marcar cofres" lanza las partículas de /find.
 */
final class FinderScreen extends MenuSubScreen {
    private static final String NEAR_ME = FinderNetworking.NEAR_ME;
    private static final String ALL = FinderNetworking.ALL;
    private static final Gson GSON = new Gson();
    private static final int MAX_SUGGESTIONS = 6;
    private static final int SUGGEST_ROW_H = 18;
    private static final int ROW_H = 16;
    private static final int MAX_RECENT = 8;

    /** Último lugar elegido y búsquedas recientes de la sesión. */
    private static String lastPlace = NEAR_ME;
    private static final List<String> RECENT = new ArrayList<>();

    private UiTextField itemField;
    private String place = lastPlace;

    // Autocompletado
    private final List<Item> suggestions = new ArrayList<>();
    private String suggestionsFor = null;
    private String dismissedFor = null;
    private int suggestIdx = -1;
    private int ddX, ddY, ddW;

    // Resultado
    private @Nullable FinderNetworking.Result result;
    private boolean resultCount;
    private boolean pending;
    private int listScroll;
    private int listTop, listBottom, listX, listW;

    FinderScreen(@Nullable Screen parent) {
        super("Buscar", parent);
    }

    @Override
    protected void init() {
        layout();
        String prev = itemField != null ? itemField.getValue() : "";
        itemField = new UiTextField(font, panelX + 12, bodyTop() + 10, 200, 20, "Ítem: diamond, oak_log, shulker_box…");
        itemField.setMaxLength(64);
        itemField.setValue(prev);
        itemField.setResponder(t -> {
            suggestIdx = -1;
            dismissedFor = null;
        });
        addWidget(itemField);
        setInitialFocus(itemField);
        Menu428Screen.requestState();
    }

    // ---------------------------------------------------------------- acciones

    private boolean canQueryInScreen() {
        return ClientPlayNetworking.canSend(FinderQueryPayload.ID);
    }

    private void run(boolean count) {
        String item = itemField.getValue().trim();
        if (item.isEmpty()) {
            setFooter("Escribe el ítem que quieres " + (count ? "contar." : "buscar."), true);
            return;
        }
        lastPlace = place;
        if (!canQueryInScreen()) {
            // Servidor sin la versión nueva: como antes, por comando y resultado en el chat.
            String p = ALL.equals(place) ? NEAR_ME : place;
            command((count ? "count " : "find ") + p + " " + item, true);
            return;
        }
        resultCount = count;
        pending = true;
        listScroll = 0;
        dismissedFor = itemField.getValue();
        setFooter(null, false);
        ClientPlayNetworking.send(new FinderQueryPayload(place, item, false));
    }

    private void markChests() {
        if (result == null || !canQueryInScreen()) return;
        pending = true;
        ClientPlayNetworking.send(new FinderQueryPayload(result.place, result.query, true));
    }

    void acceptResult(String json) {
        pending = false;
        FinderNetworking.Result r;
        try {
            r = GSON.fromJson(json, FinderNetworking.Result.class);
        } catch (RuntimeException e) {
            setFooter("No se pudo leer el resultado del servidor.", true);
            return;
        }
        if (r == null) return;
        if (r.containers == null) r.containers = List.of();
        result = r;
        if (r.marked) setFooter("Cofres marcados en verde: sigue la ruta (30 s).", false);
        if (r.error == null || r.error.isEmpty()) {
            RECENT.remove(r.item);
            RECENT.add(0, r.item);
            while (RECENT.size() > MAX_RECENT) RECENT.remove(RECENT.size() - 1);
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
        DockState s = state();
        List<String> places = new ArrayList<>();
        places.add(NEAR_ME);
        if (s.finderPlaces != null) places.addAll(s.finderPlaces);
        boolean allOption = places.size() > 2 && canQueryInScreen();
        if (allOption) places.add(ALL);
        if (!places.contains(place)) place = NEAR_ME;

        String hint = "Enter busca  ·  Shift+Enter cuenta" + (s.isOp ? "  ·  OP: /finder scan <pos1> <pos2> <nombre> para añadir almacenes  ·  /finder list" : "");
        drawFrame(c, "BUSCAR", subtitle(), hint, mx, my);

        int x = panelX + 12;
        int w = panelW - 24;
        int py = bodyTop() + 10;

        // Fila del ítem: icono · campo · Buscar · Contar
        int contarW = font.width("Contar ⇧↵") + 16;
        int buscarW = font.width("Buscar") + 20;
        int fieldX = x + 24;
        int fieldW = w - 24 - buscarW - contarW - 8;
        Theme428.drawCard(c, x, py, 20, 20, Theme428.INPUT_BG, Theme428.INPUT_BORDER);
        Item typed = resolveTyped();
        if (typed != null) c.item(new ItemStack(typed), x + 2, py + 2);
        else c.text(font, "?", x + 8, py + 6, Theme428.TEXT_MUTED, false);
        itemField.setBoxBounds(fieldX, py, fieldW, 20);
        itemField.renderBox(c, fieldX, py, fieldW, 20, mx, my, delta);
        primaryButton(c, fieldX + fieldW + 4, py, buscarW, 20, "Buscar", mx, my, () -> run(false));
        button(c, fieldX + fieldW + 8 + buscarW, py, contarW, 20, "Contar ⇧↵", false, mx, my, () -> run(true));
        ddX = fieldX;
        ddY = py + 21;
        ddW = fieldW;
        py += 28;

        // Lugar
        label(c, "EN", x, py + 5);
        int px = x + font.width("EN") + 8;
        for (String p : places) {
            String text = NEAR_ME.equals(p) ? "Cerca (20)" : ALL.equals(p) ? "Todos" : p;
            int bw = font.width(text) + 14;
            if (px + bw > x + w) {
                px = x + font.width("EN") + 8;
                py += 20;
                if (py > bodyBottom() - 120) break;
            }
            button(c, px, py, bw, 16, text, p.equals(place), mx, my, () -> {
                place = p;
                lastPlace = p;
            });
            px += bw + 4;
        }
        py += 22;
        if (places.size() == 1) {
            c.text(font, Theme428.ellipsize(font, "Aún no hay almacenes escaneados: solo se busca a 20 bloques de ti.", w), x, py, Theme428.TEXT_SECONDARY, false);
            py += 12;
        }

        // Recientes (abajo)
        int recentY = bodyBottom() - 22;
        boolean showRecent = !RECENT.isEmpty();
        if (showRecent) drawRecent(c, x, recentY, w, mx, my);

        // Resultado
        int resultBottom = showRecent ? recentY - 18 : bodyBottom() - 6;
        py += 4;
        drawResult(c, x, py, w, resultBottom, mx, my);

        // Autocompletado encima de todo
        drawSuggestions(c, mx, my);
    }

    private String subtitle() {
        String where = NEAR_ME.equals(place) ? "a 20 bloques de ti" : ALL.equals(place) ? "en todos los almacenes" : "en " + place;
        if (result != null && result.error.isEmpty() && place.equalsIgnoreCase(result.place)) {
            where += "  ·  " + result.scanned + " contenedores revisados al buscar";
        } else if (!NEAR_ME.equals(place)) {
            where += "  ·  se vuelve a escanear en cada búsqueda";
        }
        return where;
    }

    private void primaryButton(GuiGraphicsExtractor c, int x, int y, int w, int h, String text, int mx, int my, Runnable action) {
        boolean hover = over(x, y, w, h, mx, my);
        c.fill(x, y, x + w, y + h, hover ? 0xFFE2E2EA : Theme428.TEXT_PRIMARY);
        c.text(font, text, x + (w - font.width(text)) / 2, y + (h - 7) / 2, 0xFF0D0D10, false);
        hits.add(new Hit(x, y, w, h, action));
    }

    private void drawRecent(GuiGraphicsExtractor c, int x, int y, int w, int mx, int my) {
        label(c, "RECIENTES", x, y - 12);
        int px = x;
        for (String id : RECENT) {
            Item item = itemOf(id);
            String text = id.startsWith("minecraft:") ? id.substring(10) : id;
            int bw = font.width(text) + 26;
            if (px + bw > x + w) break;
            boolean hover = over(px, y, bw, 18, mx, my);
            Theme428.drawCard(c, px, y, bw, 18, hover ? Theme428.CARD_HOVER : Theme428.CARD_BG, hover ? Theme428.BORDER_BRIGHT : Theme428.BORDER_SUBTLE);
            if (item != null) {
                c.pose().pushMatrix();
                c.pose().translate(px + 3, y + 3);
                c.pose().scale(0.75f, 0.75f);
                c.item(new ItemStack(item), 0, 0);
                c.pose().popMatrix();
            }
            c.text(font, text, px + 18, y + 5, hover ? Theme428.TEXT_PRIMARY : Theme428.TEXT_SECONDARY, false);
            hits.add(new Hit(px, y, bw, 18, () -> {
                itemField.setValue(text);
                run(false);
            }));
            px += bw + 4;
        }
    }

    private void drawResult(GuiGraphicsExtractor c, int x, int y, int w, int bottom, int mx, int my) {
        listTop = listBottom = 0;
        if (pending && result == null) {
            label(c, "RESULTADO", x, y);
            c.text(font, "Buscando…", x, y + 14, Theme428.TEXT_SECONDARY, false);
            return;
        }
        if (result == null) return;
        label(c, "RESULTADO" + (pending ? "  ·  actualizando…" : ""), x, y);
        y += 12;
        FinderNetworking.Result r = result;
        if (!r.error.isEmpty()) {
            Theme428.drawCard(c, x, y, w, 22, Theme428.CARD_BG, Theme428.BORDER_SUBTLE);
            c.text(font, Theme428.ellipsize(font, r.error, w - 16), x + 8, y + 7, Theme428.TEXT_PRIMARY, false);
            return;
        }
        Item item = itemOf(r.item);
        String name = item != null ? item.getName(item.getDefaultInstance()).getString() : r.item;
        String where = NEAR_ME.equals(r.place) ? "a 20 bloques" : ALL.equals(r.place) ? "en todos los almacenes" : "en " + r.place;

        // Tarjeta resumen
        Theme428.drawCard(c, x, y, w, 24, Theme428.CARD_BG, Theme428.BORDER_SUBTLE);
        if (item != null) c.item(new ItemStack(item), x + 4, y + 4);
        int tx = x + 24;
        int markW = 0;
        boolean canMark = r.containers.stream().anyMatch(h -> h.dist >= 0);
        if (r.matches > 0 && canMark && canQueryInScreen()) {
            String mt = r.marked ? "Marcar otra vez" : "Marcar cofres";
            markW = font.width(mt) + 14;
            button(c, x + w - markW - 4, y + 4, markW, 16, mt, false, mx, my, this::markChests);
        }
        if (r.matches == 0) {
            String txt = "No hay " + name + " " + where + "  (" + fmt(r.scanned) + " contenedores revisados)";
            c.text(font, Theme428.ellipsize(font, txt, w - 32), tx, y + 8, Theme428.TEXT_SECONDARY, false);
            return;
        }
        String amount = fmtStacks(item, r.total, true);
        String head = name + "  ·  ";
        int avail = w - 32 - markW;
        c.text(font, Theme428.ellipsize(font, head, avail), tx, y + 8, Theme428.TEXT_SECONDARY, false);
        int ax = tx + font.width(head);
        if (ax < tx + avail) {
            c.text(font, Theme428.ellipsize(font, amount, tx + avail - ax), ax, y + 8, Theme428.TEXT_PRIMARY, false);
        }
        y += 28;

        String meta = r.matches + (r.matches == 1 ? " contenedor" : " contenedores") + " " + where;
        if (resultCount) {
            c.text(font, Theme428.ellipsize(font, meta + "  ·  pulsa Buscar para ver la lista", w), x, y, Theme428.TEXT_MUTED, false);
            return;
        }
        c.text(font, Theme428.ellipsize(font, meta + (r.containers.size() < r.matches ? "  ·  se muestran los " + r.containers.size() + " más cercanos" : ""), w), x, y, Theme428.TEXT_MUTED, false);
        y += 12;

        // Lista de cofres, ordenada por distancia
        listX = x;
        listW = w;
        listTop = y;
        listBottom = bottom;
        int visible = Math.max(0, (bottom - y) / (ROW_H + 2));
        int max = Math.max(0, r.containers.size() - visible);
        listScroll = Math.max(0, Math.min(listScroll, max));
        boolean multi = ALL.equals(r.place);
        for (int i = 0; i < visible && i + listScroll < r.containers.size(); i++) {
            FinderNetworking.Hit h = r.containers.get(i + listScroll);
            int ry = y + i * (ROW_H + 2);
            // Clic en un cofre de tu dimensión: se marca solo ese y se cierra la pantalla para seguir la ruta.
            boolean here = h.dist >= 0, rowHover = here && over(x, ry, w - 8, ROW_H, mx, my);
            Theme428.drawCard(c, x, ry, w - 8, ROW_H, rowHover ? Theme428.CARD_HOVER : Theme428.CARD_ALT_BG, rowHover ? Theme428.BORDER_BRIGHT : Theme428.BORDER_SUBTLE);
            if (here) {
                BlockPos pos = new BlockPos(h.x, h.y, h.z);
                hits.add(new Hit(x, ry, w - 8, ROW_H, () -> { ChestGuide.mark(List.of(pos), FinderHints.MARK_TICKS); onClose(); }));
            }
            String left = blockName(h.block) + "  " + h.x + ", " + h.y + ", " + h.z + "  ·  " + fmtStacks(item, h.amount, false);
            String right = h.dist >= 0 ? h.dist + " m" : dimName(h.dimension);
            if (multi) right = h.place + "  ·  " + right;
            int rw = font.width(right);
            c.text(font, Theme428.ellipsize(font, left, w - 28 - rw), x + 6, ry + 4, Theme428.TEXT_SECONDARY, false);
            c.text(font, right, x + w - 14 - rw, ry + 4, Theme428.TEXT_MUTED, false);
        }
        Theme428.drawScrollbar(c, x + w - 4, y, y + visible * (ROW_H + 2), r.containers.size(), visible, listScroll, false);
    }

    private void drawSuggestions(GuiGraphicsExtractor c, int mx, int my) {
        if (!suggestionsVisible()) return;
        c.nextStratum();
        int h = suggestions.size() * SUGGEST_ROW_H + 2;
        Theme428.drawCard(c, ddX, ddY, ddW, h, Theme428.HEADER_BG, Theme428.BORDER_BRIGHT);
        for (int i = 0; i < suggestions.size(); i++) {
            Item item = suggestions.get(i);
            int ry = ddY + 1 + i * SUGGEST_ROW_H;
            boolean hover = over(ddX, ry, ddW, SUGGEST_ROW_H, mx, my);
            if (hover || i == suggestIdx) c.fill(ddX + 1, ry, ddX + ddW - 1, ry + SUGGEST_ROW_H, Theme428.CARD_SELECTED);
            c.item(new ItemStack(item), ddX + 3, ry + 1);
            String path = BuiltInRegistries.ITEM.getKey(item).getPath();
            String name = item.getName(item.getDefaultInstance()).getString();
            c.text(font, path, ddX + 23, ry + 5, Theme428.TEXT_PRIMARY, false);
            int nx = ddX + 23 + font.width(path) + 8;
            if (!normal(name).equals(normal(path.replace('_', ' '))) && nx < ddX + ddW - 20) {
                c.text(font, Theme428.ellipsize(font, name, ddX + ddW - 6 - nx), nx, ry + 5, Theme428.TEXT_MUTED, false);
            }
        }
    }

    // ---------------------------------------------------------------- autocompletado

    private boolean suggestionsVisible() {
        if (itemField == null || !itemField.isFocused()) return false;
        String text = itemField.getValue();
        if (text.isBlank() || text.equals(dismissedFor)) return false;
        refreshSuggestions(text);
        if (suggestions.isEmpty()) return false;
        return !(suggestions.size() == 1 && BuiltInRegistries.ITEM.getKey(suggestions.get(0)).getPath().equals(normal(text).replace(' ', '_')));
    }

    private void refreshSuggestions(String text) {
        if (text.equals(suggestionsFor)) return;
        suggestionsFor = text;
        suggestions.clear();
        String q = normal(text);
        String qId = q.replace(' ', '_');
        if (qId.startsWith("minecraft:")) qId = qId.substring(10);
        List<Item> starts = new ArrayList<>();
        List<Item> contains = new ArrayList<>();
        for (Item item : BuiltInRegistries.ITEM) {
            if (item == Items.AIR) continue;
            String path = BuiltInRegistries.ITEM.getKey(item).getPath();
            String name = normal(item.getName(item.getDefaultInstance()).getString());
            if (path.startsWith(qId) || name.startsWith(q)) starts.add(item);
            else if (contains.size() < MAX_SUGGESTIONS && (path.contains(qId) || name.contains(q))) contains.add(item);
        }
        starts.sort((a, b) -> Integer.compare(BuiltInRegistries.ITEM.getKey(a).getPath().length(), BuiltInRegistries.ITEM.getKey(b).getPath().length()));
        for (Item i : starts) if (suggestions.size() < MAX_SUGGESTIONS) suggestions.add(i);
        for (Item i : contains) if (suggestions.size() < MAX_SUGGESTIONS) suggestions.add(i);
    }

    private void acceptSuggestion(int idx) {
        if (idx < 0 || idx >= suggestions.size()) return;
        String path = BuiltInRegistries.ITEM.getKey(suggestions.get(idx)).getPath();
        itemField.setValue(path);
        dismissedFor = path;
        suggestIdx = -1;
    }

    /** Icono del ítem escrito: id exacto o nombre exacto en el idioma del cliente. */
    private @Nullable Item resolveTyped() {
        String text = itemField.getValue().trim();
        if (text.isEmpty()) return null;
        String q = normal(text);
        Item direct = itemOf(q.contains(":") ? q : "minecraft:" + q.replace(' ', '_'));
        if (direct != null) return direct;
        refreshSuggestions(text);
        for (Item i : suggestions) if (normal(i.getName(i.getDefaultInstance()).getString()).equals(q)) return i;
        return null;
    }

    // ---------------------------------------------------------------- formato

    private static @Nullable Item itemOf(String id) {
        if (id == null || id.isEmpty()) return null;
        Identifier ident = Identifier.tryParse(id);
        if (ident == null || !BuiltInRegistries.ITEM.containsKey(ident)) return null;
        Item item = BuiltInRegistries.ITEM.getValue(ident);
        return item == Items.AIR ? null : item;
    }

    /** "3 SB 14 st (6.040)" para el total; "27 st" o "27 st +5" por cofre. */
    private static String fmtStacks(@Nullable Item item, int amount, boolean withTotal) {
        int max = item != null ? item.getDefaultMaxStackSize() : 64;
        if (max <= 1 || amount < max) return fmt(amount) + (withTotal ? "" : (amount == 1 ? " ud" : " uds"));
        int stacks = amount / max;
        int rest = amount % max;
        int sb = stacks / 27;
        int st = stacks % 27;
        StringBuilder out = new StringBuilder();
        if (withTotal && sb > 0) out.append(sb).append(" SB");
        int shownStacks = withTotal ? st : stacks;
        if (shownStacks > 0) out.append(out.length() > 0 ? " " : "").append(shownStacks).append(" st");
        if (!withTotal && rest > 0) out.append(" +").append(rest);
        if (withTotal) out.append(" (").append(fmt(amount)).append(")");
        return out.toString();
    }

    private static String fmt(int n) {
        String s = Integer.toString(Math.abs(n));
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            if (i > 0 && (s.length() - i) % 3 == 0) out.append('.');
            out.append(s.charAt(i));
        }
        return (n < 0 ? "-" : "") + out;
    }

    private static String blockName(String block) {
        if (block == null) return "";
        if (block.endsWith("shulker_box")) return "shulker";
        return switch (block) {
            case "chest" -> "cofre";
            case "trapped_chest" -> "cofre trampa";
            case "barrel" -> "barril";
            case "dispenser" -> "dispensador";
            case "dropper" -> "soltador";
            default -> block;
        };
    }

    private static String dimName(String dim) {
        if (dim == null) return "";
        return switch (dim) {
            case "minecraft:overworld" -> "Overworld";
            case "minecraft:the_nether" -> "Nether";
            case "minecraft:the_end" -> "End";
            default -> dim.replace("minecraft:", "");
        };
    }

    private static String normal(String value) {
        String n = Normalizer.normalize(value.toLowerCase(Locale.ROOT), Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return n.trim().replaceAll("\\s+", " ");
    }

    // ---------------------------------------------------------------- entrada

    @Override
    public boolean mouseClicked(MouseButtonEvent event428, boolean doubleClick428) {
        double mx = event428.x(), my = event428.y(); int button = MouseButtons428.classic(event428);
        if (button == 0 && suggestionsVisible()) {
            int h = suggestions.size() * SUGGEST_ROW_H + 2;
            if (over(ddX, ddY, ddW, h, (int) mx, (int) my)) {
                acceptSuggestion(Math.min(suggestions.size() - 1, Math.max(0, ((int) my - ddY - 1) / SUGGEST_ROW_H)));
                return true;
            }
        }
        return super.mouseClicked(event428, doubleClick428);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double h, double v) {
        if (listBottom > listTop && mx >= listX && mx < listX + listW && my >= listTop && my < listBottom) {
            listScroll = Math.max(0, listScroll - (int) Math.signum(v) * 2);
            return true;
        }
        return super.mouseScrolled(mx, my, h, v);
    }

    @Override
    public boolean keyPressed(KeyEvent event428) {
        int keyCode = event428.key(), scanCode = event428.keycode(), modifiers = event428.modifiers();
        if (itemField.isFocused()) {
            boolean dd = suggestionsVisible();
            if (dd && keyCode == InputConstants.KEY_DOWN) {
                suggestIdx = (suggestIdx + 1) % suggestions.size();
                return true;
            }
            if (dd && keyCode == InputConstants.KEY_UP) {
                suggestIdx = suggestIdx <= 0 ? suggestions.size() - 1 : suggestIdx - 1;
                return true;
            }
            if (dd && keyCode == InputConstants.KEY_TAB) {
                acceptSuggestion(Math.max(0, suggestIdx));
                return true;
            }
            if (dd && keyCode == InputConstants.KEY_ESCAPE) {
                dismissedFor = itemField.getValue();
                return true;
            }
            if (keyCode == InputConstants.KEY_RETURN || keyCode == InputConstants.KEY_NUMPADENTER) {
                if (dd && suggestIdx >= 0) {
                    acceptSuggestion(suggestIdx);
                    return true;
                }
                run(net.minecraft.client.Minecraft.getInstance().hasShiftDown());
                return true;
            }
        }
        return super.keyPressed(event428);
    }
}
