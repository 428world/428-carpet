package smp.carpet428.client;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;

import com.google.gson.Gson;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.world.level.GameType;
import org.jetbrains.annotations.Nullable;
import com.mojang.blaze3d.platform.InputConstants;
import smp.carpet428.client.ui.Theme428;
import smp.carpet428.client.ui.UiTextField;
import smp.carpet428.network.ScreenOpenRequestPayload;
import smp.carpet428.network.StatsNetworking.RegistryEntrySnapshot;
import smp.carpet428.network.StatsNetworking.StatsSnapshot;

/**
 * Apartado Inventarios (OP): abre /viewinv de un jugador conectado, bot u offline.
 * Jugadores y bots van en secciones separadas; los bots y las cuentas offline salen del Registro del servidor.
 */
final class InventoriesScreen extends MenuSubScreen {
    private static final Gson GSON = new Gson();
    private static final int CARD_H = 24;
    private static final int GAP = 5;
    private static final int LABEL_H = 14;
    private static final int CHIP_H = 16;
    private static final int VIOLET = 0xFFB48CFF;
    /** Nombres abiertos hace poco (esta sesión del juego), el más reciente primero. */
    private static final LinkedList<String> RECENT = new LinkedList<>();

    private record Card(String name, @Nullable PlayerInfo entry, String uuid) {}

    private UiTextField nameField;
    private int scroll, contentH, listTop, listBottom;
    private boolean draggingBar;
    private @Nullable String tooltip;

    /** uuid → tipo del Registro (HUMAN / BOT / UNKNOWN); vacío si el servidor no lo ha mandado. */
    private final Map<String, String> typeByUuid = new HashMap<>();
    private final Map<String, String> typeByName = new HashMap<>();
    private final List<RegistryEntrySnapshot> registry = new ArrayList<>();
    private boolean registryLoaded;

    InventoriesScreen(@Nullable Screen parent) {
        super("Inventarios", parent);
    }

    @Override
    protected void init() {
        layout();
        String old = nameField != null ? nameField.getValue() : "";
        nameField = new UiTextField(font, panelX + 12, bodyTop() + 10, 180, 20, "🔍 Filtrar o escribe un nombre offline…");
        nameField.setMaxLength(16);
        nameField.setValue(old);
        nameField.setResponder(t -> scroll = 0);
        addWidget(nameField);
        setInitialFocus(nameField);
        if (!registryLoaded && ClientPlayNetworking.canSend(ScreenOpenRequestPayload.ID)) {
            ClientPlayNetworking.send(new ScreenOpenRequestPayload("inventories"));
        }
    }

    /** Llega la instantánea del Registro (sin abrir pantalla): de ahí salen bots y cuentas offline. */
    void acceptRegistry(String json) {
        try {
            StatsSnapshot snap = GSON.fromJson(json, StatsSnapshot.class);
            if (snap == null || snap.entries == null) return;
            registry.clear();
            typeByUuid.clear();
            typeByName.clear();
            for (RegistryEntrySnapshot e : snap.entries) {
                if (e == null || e.uuid == null) continue;
                registry.add(e);
                typeByUuid.put(e.uuid, e.type);
                if (e.name != null && !e.name.isEmpty()) typeByName.put(e.name.toLowerCase(Locale.ROOT), e.type);
            }
            registryLoaded = true;
        } catch (RuntimeException ignored) {
        }
    }

    private void open(String name) {
        if (!name.matches("[A-Za-z0-9_.]{1,16}")) {
            setFooter(name.isEmpty() ? "Escribe un nombre o elige un jugador." : "Nombre de jugador no válido.", true);
            return;
        }
        RECENT.removeIf(n -> n.equalsIgnoreCase(name));
        RECENT.addFirst(name);
        while (RECENT.size() > 8) RECENT.removeLast();
        command("viewinv " + name, false);
    }

    private boolean isBot(PlayerInfo e) {
        String t = typeByUuid.get(e.getProfile().id().toString());
        if (t == null) t = typeByName.get(e.getProfile().name().toLowerCase(Locale.ROOT));
        return "BOT".equals(t);
    }

    private static String modeLetter(@Nullable GameType m) {
        if (m == null) return "";
        return switch (m) {
            case SURVIVAL -> "S";
            case CREATIVE -> "C";
            case SPECTATOR -> "E";
            case ADVENTURE -> "A";
        };
    }

    private static String modeName(@Nullable GameType m) {
        if (m == null) return "";
        return switch (m) {
            case SURVIVAL -> "Supervivencia";
            case CREATIVE -> "Creativo";
            case SPECTATOR -> "Espectador";
            case ADVENTURE -> "Aventura";
        };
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

        String filter = nameField.getValue().strip().toLowerCase(Locale.ROOT);
        List<PlayerInfo> online = minecraft.getConnection() != null ? new ArrayList<>(minecraft.getConnection().getOnlinePlayers()) : new ArrayList<>();
        online.sort(Comparator.comparing(e -> e.getProfile().name().toLowerCase(Locale.ROOT)));
        List<Card> players = new ArrayList<>(), bots = new ArrayList<>();
        Set<String> onlineNames = new HashSet<>();
        int humansOnline = 0, botsOnline = 0;
        for (PlayerInfo e : online) {
            String n = e.getProfile().name();
            onlineNames.add(n.toLowerCase(Locale.ROOT));
            boolean bot = isBot(e);
            if (bot) botsOnline++;
            else humansOnline++;
            if (!filter.isEmpty() && !n.toLowerCase(Locale.ROOT).contains(filter)) continue;
            (bot ? bots : players).add(new Card(n, e, e.getProfile().id().toString()));
        }
        // Offline: primero los abiertos hace poco, luego el resto del Registro por nombre.
        List<String> offline = new ArrayList<>();
        Set<String> seen = new HashSet<>(onlineNames);
        for (String n : RECENT) {
            if (seen.add(n.toLowerCase(Locale.ROOT)) && (filter.isEmpty() || n.toLowerCase(Locale.ROOT).contains(filter))) offline.add(n);
        }
        int recentCount = offline.size();
        List<String> rest = new ArrayList<>();
        for (RegistryEntrySnapshot e : registry) {
            if (e.name == null || e.name.isEmpty() || !e.playerdata) continue;
            if (seen.add(e.name.toLowerCase(Locale.ROOT)) && (filter.isEmpty() || e.name.toLowerCase(Locale.ROOT).contains(filter))) rest.add(e.name);
        }
        rest.sort(String.CASE_INSENSITIVE_ORDER);
        offline.addAll(rest);

        String sub = humansOnline + (humansOnline == 1 ? " jugador" : " jugadores")
            + (registryLoaded ? " · " + botsOnline + (botsOnline == 1 ? " bot" : " bots") : "") + " conectados";
        drawFrame(c, "INVENTARIOS", sub, "Clic abre /viewinv  ·  S/C/E/A = modo de juego  ·  Enter abre el primero o el nombre escrito", mx, my);

        int x = panelX + 12;
        int w = panelW - 24;
        int top = bodyTop() + 10;
        int bw = font.width("Abrir") + 24;
        int fieldW = w - bw - 6;
        nameField.setBoxBounds(x, top, fieldW, 20);
        nameField.renderBox(c, x, top, fieldW, 20, mx, my, delta);
        int bx = x + fieldW + 6;
        boolean hb = over(bx, top, bw, 20, mx, my);
        Theme428.drawCard(c, bx, top, bw, 20, hb ? 0xFF28503A : 0xFF1F3A2A, 0xFF5FD38A);
        c.text(font, "Abrir", bx + (bw - font.width("Abrir")) / 2, top + 6, 0xFFC8F5D8, false);
        hits.add(new Hit(bx, top, bw, 20, this::openTyped));

        listTop = top + 28;
        listBottom = bodyBottom() - 6;
        int view = listBottom - listTop;
        boolean bar = contentH > view;
        int cw0 = bar ? w - 8 : w;
        int cols = cw0 >= 420 ? 3 : 2;
        int cw = (cw0 - (cols - 1) * GAP) / cols;
        scroll = Math.max(0, Math.min(scroll, Math.max(0, contentH - view)));
        boolean inList = my >= listTop && my < listBottom;
        String self = minecraft.player.getGameProfile().name();

        tooltip = null;
        c.enableScissor(x, listTop, x + w, listBottom);
        int y = listTop - scroll;
        int start = y;
        if (players.isEmpty() && bots.isEmpty() && offline.isEmpty()) {
            String msg = filter.isEmpty() ? "No hay nadie conectado." : "Nadie coincide · Enter abre «" + nameField.getValue().strip() + "» offline";
            c.centeredText(font, msg, x + w / 2, y + 14, Theme428.TEXT_SECONDARY);
            y += 34;
        }
        if (!players.isEmpty()) {
            label(c, "JUGADORES  " + players.size(), x + 2, y + 2);
            y += LABEL_H;
            y = drawGrid(c, players, false, x, y, cw, cols, self, mx, my, inList);
        }
        if (!bots.isEmpty()) {
            label(c, "BOTS  " + bots.size(), x + 2, y + 2);
            y += LABEL_H;
            y = drawGrid(c, bots, true, x, y, cw, cols, self, mx, my, inList);
        }
        if (!offline.isEmpty()) {
            label(c, (recentCount > 0 && rest.isEmpty() ? "RECIENTES OFFLINE  " : "OFFLINE  ") + offline.size(), x + 2, y + 2);
            y += LABEL_H;
            int cx = x;
            for (int i = 0; i < offline.size(); i++) {
                String n = offline.get(i);
                int chipW = font.width(n) + 14 + (i < recentCount ? 10 : 0);
                if (cx + chipW > x + cw0 && cx > x) {
                    cx = x;
                    y += CHIP_H + 4;
                }
                boolean vis = inList && y >= listTop - CHIP_H && y < listBottom;
                boolean hover = vis && over(cx, y, chipW, CHIP_H, mx, my);
                Theme428.drawCard(c, cx, y, chipW, CHIP_H, hover ? Theme428.CARD_HOVER : Theme428.CARD_BG, hover ? Theme428.BORDER_BRIGHT : Theme428.BORDER_SUBTLE);
                int tx = cx + 7;
                if (i < recentCount) {
                    c.text(font, "↺", tx, y + 4, Theme428.TEXT_MUTED, false);
                    tx += 10;
                }
                c.text(font, n, tx, y + 4, hover ? Theme428.TEXT_PRIMARY : Theme428.TEXT_SECONDARY, false);
                if (vis) hits.add(new Hit(cx, y, chipW, CHIP_H, () -> open(n)));
                cx += chipW + 4;
            }
            y += CHIP_H + 4;
        } else if (!registryLoaded && filter.isEmpty()) {
            label(c, "OFFLINE", x + 2, y + 2);
            y += LABEL_H;
            c.text(font, "Escribe el nombre exacto y pulsa Abrir.", x + 2, y + 2, Theme428.TEXT_MUTED, false);
            y += 14;
        }
        c.disableScissor();
        contentH = y - start;
        if (contentH > view) Theme428.drawScrollbar(c, x + w - 4, listTop, listBottom, contentH, view, scroll, draggingBar);
        if (tooltip != null) c.setTooltipForNextFrame(font, net.minecraft.network.chat.Component.literal(tooltip), mx, my);
    }

    private int drawGrid(GuiGraphicsExtractor c, List<Card> cards, boolean bots, int x, int y, int cw, int cols, String self, int mx, int my, boolean inList) {
        for (int i = 0; i < cards.size(); i++) {
            Card card = cards.get(i);
            int cx = x + (i % cols) * (cw + GAP);
            int cy = y + (i / cols) * (CARD_H + GAP);
            if (cy + CARD_H < listTop || cy > listBottom) continue;
            boolean vis = inList && cy + CARD_H > listTop && cy < listBottom;
            boolean hover = vis && over(cx, cy, cw, CARD_H, mx, my);
            Theme428.drawCard(c, cx, cy, cw, CARD_H, hover ? Theme428.CARD_HOVER : Theme428.CARD_BG,
                hover ? Theme428.BORDER_BRIGHT : Theme428.BORDER_SUBTLE);
            if (card.entry() != null) PlayerFaceExtractor.extractRenderState(c, card.entry().getSkin(), cx + 6, cy + 4, 16);
            int right = cx + cw - 6;
            GameType gm = card.entry() != null ? card.entry().getGameMode() : null;
            String mode = modeLetter(gm);
            if (!mode.isEmpty()) {
                int mw = font.width(mode) + 8;
                right -= mw;
                boolean creative = gm == GameType.CREATIVE;
                Theme428.drawCard(c, right, cy + 6, mw, 12, 0xFF141820, creative ? Theme428.BRAND_BORDER : Theme428.BORDER_SUBTLE);
                c.text(font, mode, right + 4, cy + 8, creative ? Theme428.BRAND : Theme428.TEXT_SECONDARY, false);
                if (hover && over(right, cy + 6, mw, 12, mx, my)) tooltip = modeName(gm);
                right -= 4;
            }
            if (bots) {
                int bw = font.width("BOT") + 8;
                right -= bw;
                Theme428.drawCard(c, right, cy + 6, bw, 12, 0xFF1C1628, 0xFF4A3A6E);
                c.text(font, "BOT", right + 4, cy + 8, VIOLET, false);
                right -= 4;
            }
            if (card.name().equals(self)) {
                right -= font.width("tú");
                c.text(font, "tú", right, cy + 8, Theme428.TEXT_MUTED, false);
                right -= 4;
            }
            c.text(font, Theme428.ellipsize(font, card.name(), right - (cx + 28)), cx + 28, cy + 8,
                hover ? Theme428.TEXT_PRIMARY : Theme428.TEXT_SECONDARY, false);
            if (vis) hits.add(new Hit(cx, cy, cw, CARD_H, () -> open(card.name())));
        }
        int rows = (cards.size() + cols - 1) / cols;
        return y + rows * (CARD_H + GAP) + 3;
    }

    /** Enter / Abrir: coincidencia exacta, si no la primera que coincide, si no el nombre escrito (offline). */
    private void openTyped() {
        String typed = nameField.getValue().strip();
        if (typed.isEmpty()) {
            setFooter("Escribe un nombre o elige un jugador.", true);
            return;
        }
        String lower = typed.toLowerCase(Locale.ROOT);
        String first = null;
        List<String> candidates = new ArrayList<>();
        if (minecraft != null && minecraft.getConnection() != null) {
            List<PlayerInfo> online = new ArrayList<>(minecraft.getConnection().getOnlinePlayers());
            online.sort(Comparator.comparing(e -> e.getProfile().name().toLowerCase(Locale.ROOT)));
            for (PlayerInfo e : online) candidates.add(e.getProfile().name());
        }
        candidates.addAll(RECENT);
        for (RegistryEntrySnapshot e : registry) if (e.name != null && !e.name.isEmpty()) candidates.add(e.name);
        for (String n : candidates) {
            if (n.equalsIgnoreCase(typed)) {
                open(n);
                return;
            }
            if (first == null && n.toLowerCase(Locale.ROOT).contains(lower)) first = n;
        }
        open(first != null ? first : typed);
    }

    // ---------------------------------------------------------------- entrada

    @Override
    public boolean mouseClicked(MouseButtonEvent event428, boolean doubleClick428) {
        double mx = event428.x(), my = event428.y(); int button = MouseButtons428.classic(event428);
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
        scroll = Math.max(0, scroll - (int) Math.signum(v) * 24);
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event428) {
        int keyCode = event428.key(), scanCode = event428.keycode(), modifiers = event428.modifiers();
        if (nameField.isFocused() && (keyCode == InputConstants.KEY_RETURN || keyCode == InputConstants.KEY_NUMPADENTER)) {
            openTyped();
            return true;
        }
        return super.keyPressed(event428);
    }
}
