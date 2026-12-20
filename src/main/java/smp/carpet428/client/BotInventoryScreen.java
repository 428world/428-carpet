package smp.carpet428.client;
import net.minecraft.client.input.MouseButtonEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.util.Util;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.social.EntityPortraitWidget;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import smp.carpet428.bot.BotInventoryScreenHandler;
import smp.carpet428.client.ui.Theme428;

/**
 * Inventario de un bot, jugador conectado o cuenta offline (/viewinv), con el marco oscuro del mod.
 * Las posiciones de los slots viven en {@link BotInventoryScreenHandler}; esta clase dibuja todo lo demás.
 */
public final class BotInventoryScreen extends AbstractContainerScreen<BotInventoryScreenHandler> {
    private static final int W = 348;
    private static final int H = 298;
    private static final int HEADER_H = 30;
    private static final int HOTBAR_FIRST = 32;

    private static final int HAND_X = 66, HAND_Y = 82;
    private static final int MODE_X = 248, MODE_Y = 48, MODE_W = 92, MODE_H = 15;
    private static final int ENT_X = 8, ENT_Y = 36, ENT_W = 52, ENT_H = 64;
    private static final int ACT_X = 178, ACT_Y = 202;

    private static final int GREEN = 0xFF5FD38A, GREEN_BG = 0xFF1F3A2A, GREEN_TEXT = 0xFFC8F5D8;
    private static final int VIOLET = 0xFFB48CFF;
    private static final int RED = 0xFFE06464;
    private static final int SLOT_BG = 0xFF0E0E12;

    private static final String[] MODE_LABELS = {"Supervivencia", "Creativo", "Espectador"};

    private record Hit(int x, int y, int w, int h, Runnable action) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    private final List<Hit> hits = new ArrayList<>();
    private long kickArmedUntil;
    private @Nullable Component tooltip;
    private ItemStack tooltipStack = ItemStack.EMPTY;

    public BotInventoryScreen(BotInventoryScreenHandler handler, Inventory inventory, Component title) {
        super(handler, inventory, title, W, H);
    }

    private boolean isBot() {
        return "Bot".equals(menu.getStatusLabel());
    }

    private boolean isOffline() {
        return "Offline".equals(menu.getStatusLabel());
    }

    private void button(int id) {
        if (minecraft != null && minecraft.gameMode != null) minecraft.gameMode.handleInventoryButtonClick(menu.containerId, id);
    }

    private static boolean over(int x, int y, int w, int h, int mx, int my) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor context) {
        int mouseX = context.mouseX();
        int mouseY = context.mouseY();
        // Todo el texto se dibuja en drawBackground.
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor c) {
        int mx = c.mouseX();
        int my = c.mouseY();
        float delta = c.partialTicks();
        super.extractBackground(c);
        hits.clear();
        tooltip = null;
        tooltipStack = ItemStack.EMPTY;
        int x = this.leftPos, y = this.topPos;

        Theme428.drawPanel(c, x, y, W, H);
        Theme428.drawHeader(c, x, y, W, HEADER_H);
        drawHeader(c, x, y, mx, my);

        // Modelo
        Theme428.drawCard(c, x + ENT_X, y + ENT_Y, ENT_W, ENT_H, SLOT_BG, Theme428.BORDER_SUBTLE);
        LivingEntity bot = menu.getClientBot();
        if (bot != null && !bot.isRemoved()) {
            EntityPortraitWidget.extractEntityInInventoryFollowsMouse(c, x + ENT_X, y + ENT_Y, x + ENT_X + ENT_W, y + ENT_Y + ENT_H, 28f, 0.0625f, bot);
        } else {
            String s = isOffline() ? "Offline" : "Lejos";
            c.text(font, s, x + ENT_X + (ENT_W - font.width(s)) / 2, y + ENT_Y + ENT_H / 2 - 4, Theme428.TEXT_MUTED, false);
        }

        label(c, "ARMADURA · OFFHAND", x + 66, y + 37);
        label(c, "MANO PRINCIPAL", x + HAND_X, y + 72);
        drawMainHand(c, x, y, mx, my);
        label(c, "MODO", x + MODE_X, y + 37);
        drawModes(c, x, y, mx, my);

        label(c, "INVENTARIO", x + 8, y + 109);
        label(c, "ENDER CHEST", x + 178, y + 109);
        label(c, "TU INVENTARIO", x + 8, y + 203);

        // Huecos de todos los slots
        int selected = menu.getSelectedHotbarSlot();
        for (int i = 0; i < menu.slots.size(); i++) {
            Slot slot = menu.slots.get(i);
            boolean active = i == HOTBAR_FIRST + selected;
            Theme428.drawCard(c, x + slot.x - 1, y + slot.y - 1, 18, 18, SLOT_BG, active ? Theme428.BRAND : Theme428.BORDER_SUBTLE);
        }

        drawActions(c, x, y, mx, my);
    }

    private void label(GuiGraphicsExtractor c, String text, int x, int y) {
        c.text(font, text, x, y, Theme428.TEXT_MUTED, false);
    }

    private void drawHeader(GuiGraphicsExtractor c, int x, int y, int mx, int my) {
        String back = "← Inventarios";
        int bw = font.width(back) + 12;
        boolean hb = over(x + 6, y + 7, bw, 16, mx, my);
        Theme428.drawCard(c, x + 6, y + 7, bw, 16, hb ? Theme428.CARD_HOVER : Theme428.CARD_BG, hb ? Theme428.BORDER_BRIGHT : Theme428.BORDER_SUBTLE);
        c.text(font, back, x + 12, y + 11, hb ? Theme428.TEXT_PRIMARY : Theme428.TEXT_SECONDARY, false);
        hits.add(new Hit(x + 6, y + 7, bw, 16, this::backToList));

        int tx = x + 6 + bw + 8;
        String chip = isBot() ? "BOT" : isOffline() ? "OFFLINE" : "EN LÍNEA";
        int chipColor = isBot() ? VIOLET : isOffline() ? Theme428.BRAND : GREEN;
        int chipW = font.width(chip) + 8;
        int maxName = W - (tx - x) - chipW - 58;
        String name = Theme428.ellipsize(font, title.getString(), maxName);
        c.text(font, name, tx, y + 5, Theme428.TEXT_PRIMARY, false);
        int cx = tx + font.width(name) + 6;
        Theme428.drawCard(c, cx, y + 3, chipW, 11, 0xFF15151B, Theme428.withAlpha(chipColor & 0xFFFFFF, 0x80));
        c.text(font, chip, cx + 4, y + 5, chipColor, false);
        if (!isOffline() && menu.isTargetOp()) {
            int ox = cx + chipW + 4;
            Theme428.drawCard(c, ox, y + 3, font.width("OP") + 8, 11, 0xFF15151B, Theme428.withAlpha(Theme428.BRAND & 0xFFFFFF, 0x80));
            c.text(font, "OP", ox + 4, y + 5, Theme428.BRAND, false);
        }
        c.text(font, Theme428.ellipsize(font, subtitle(), W - (tx - x) - 26), tx, y + 18, Theme428.TEXT_MUTED, false);

        int closeX = x + W - 20;
        boolean hc = over(closeX, y + 8, 14, 14, mx, my);
        c.text(font, "×", closeX + 4, y + 11, hc ? Theme428.TEXT_PRIMARY : Theme428.TEXT_MUTED, false);
        hits.add(new Hit(closeX, y + 8, 14, 14, this::onClose));
    }

    private String subtitle() {
        if (isOffline()) return "Archivo playerdata · se guarda al cerrar";
        LivingEntity bot = menu.getClientBot();
        if (bot == null || bot.isRemoved() || minecraft == null || minecraft.level == null) return "Fuera de tu distancia de visión · cambios en vivo";
        String dim = switch (minecraft.level.dimension().identifier().getPath()) {
            case "overworld" -> "Overworld";
            case "the_nether" -> "Nether";
            case "the_end" -> "End";
            default -> minecraft.level.dimension().identifier().getPath();
        };
        return String.format(Locale.ROOT, "%s · %d, %d, %d · cambios en vivo", dim, bot.getBlockX(), bot.getBlockY(), bot.getBlockZ());
    }

    private void drawMainHand(GuiGraphicsExtractor c, int x, int y, int mx, int my) {
        int selected = menu.getSelectedHotbarSlot();
        for (int i = 0; i < 9; i++) {
            int bx = x + HAND_X + i * 18, by = y + HAND_Y;
            boolean active = i == selected;
            boolean hover = over(bx, by, 18, 18, mx, my);
            Theme428.drawCard(c, bx, by, 18, 18, active ? Theme428.BRAND_BG : hover ? Theme428.CARD_HOVER : SLOT_BG,
                active ? Theme428.BRAND : hover ? Theme428.BORDER_BRIGHT : Theme428.BORDER_SUBTLE);
            ItemStack stack = menu.getSlot(HOTBAR_FIRST + i).getItem();
            if (stack.isEmpty()) {
                String n = String.valueOf(i + 1);
                c.text(font, n, bx + (18 - font.width(n)) / 2, by + 5, active ? Theme428.BRAND : Theme428.TEXT_MUTED, false);
            } else {
                c.item(stack, bx + 1, by + 1);
                c.itemDecorations(font, stack, bx + 1, by + 1);
            }
            if (hover) {
                if (!stack.isEmpty()) tooltipStack = stack;
                else tooltip = Component.literal(active ? "Ranura " + (i + 1) + " (activa)" : "Usar la ranura " + (i + 1));
            }
            final int idx = i;
            if (!active) hits.add(new Hit(bx, by, 18, 18, () -> button(idx)));
        }
    }

    private void drawModes(GuiGraphicsExtractor c, int x, int y, int mx, int my) {
        int activeMode = menu.getGameModeCode();
        int by = y + MODE_Y;
        for (int i = 0; i < MODE_LABELS.length; i++) {
            boolean active = i == activeMode;
            // Sin permiso para creativo: el botón no aparece (salvo que ya esté en creativo).
            if (i == BotInventoryScreenHandler.MODE_CREATIVE && !menu.canSetCreative() && !active) continue;
            int bx = x + MODE_X;
            boolean hover = !active && over(bx, by, MODE_W, MODE_H, mx, my);
            Theme428.drawCard(c, bx, by, MODE_W, MODE_H, active ? GREEN_BG : hover ? Theme428.CARD_HOVER : Theme428.CARD_BG,
                active ? GREEN : hover ? Theme428.BORDER_BRIGHT : Theme428.BORDER_SUBTLE);
            String l = MODE_LABELS[i];
            c.text(font, l, bx + (MODE_W - font.width(l)) / 2, by + 4,
                active ? GREEN_TEXT : hover ? Theme428.TEXT_PRIMARY : Theme428.TEXT_SECONDARY, false);
            final int mode = i;
            if (!active) hits.add(new Hit(bx, by, MODE_W, MODE_H, () -> button(BotInventoryScreenHandler.MODE_BUTTON_BASE + mode)));
            by += MODE_H + 2;
        }
    }

    private void drawActions(GuiGraphicsExtractor c, int x, int y, int mx, int my) {
        label(c, "ESTADO", x + ACT_X, y + ACT_Y + 1);
        String note = isOffline()
            ? "Editando el archivo .dat de la cuenta. Los cambios se guardan al cerrar esta ventana."
            : "Inventario, ender chest, mano y modo se aplican al instante.";
        int ny = y + ACT_Y + 14;
        for (var line : font.split(Component.literal(note), W - ACT_X - 8)) {
            c.text(font, line, x + ACT_X, ny, Theme428.TEXT_SECONDARY, false);
            ny += 10;
        }
        if (isOffline()) return;

        int by = y + H - 8 - 16;
        int right = x + W - 8;
        boolean armed = Util.getMillis() < kickArmedUntil;
        String kick = armed ? (isBot() ? "¿Desconectar?" : "¿Expulsar?") : "Expulsar…";
        int kw = font.width(kick) + 16;
        int kx = right - kw;
        boolean hk = over(kx, by, kw, 16, mx, my);
        Theme428.drawCard(c, kx, by, kw, 16, armed ? 0xFF3A1616 : hk ? 0xFF2A1A1A : Theme428.CARD_BG, armed || hk ? RED : 0xFF5A2A2A);
        c.text(font, kick, kx + 8, by + 4, armed || hk ? 0xFFFFB0B0 : RED, false);
        hits.add(new Hit(kx, by, kw, 16, () -> {
            if (Util.getMillis() < kickArmedUntil) {
                kickArmedUntil = 0;
                button(BotInventoryScreenHandler.KICK_BUTTON_ID);
            } else {
                kickArmedUntil = Util.getMillis() + 3000;
            }
        }));
        if (hk) tooltip = Component.literal(armed ? "Clic otra vez para confirmar"
            : isBot() ? "Desconectar el bot (/player kill)" : "Expulsar al jugador del servidor");

        if (isBot()) {
            String bring = "Traer aquí";
            int tw = font.width(bring) + 16;
            int tx = kx - 6 - tw;
            boolean ht = over(tx, by, tw, 16, mx, my);
            Theme428.drawCard(c, tx, by, tw, 16, ht ? 0xFF28503A : GREEN_BG, GREEN);
            c.text(font, bring, tx + 8, by + 4, GREEN_TEXT, false);
            hits.add(new Hit(tx, by, tw, 16, () -> button(BotInventoryScreenHandler.BRING_BUTTON_ID)));
            if (ht) tooltip = Component.literal("Teletransportar el bot hasta ti");
        }
        // OP / deOP: solo si tú puedes usar /op (nivel 3).
        if (minecraft != null && minecraft.player != null && minecraft.player.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_ADMIN)) {
            boolean op = menu.isTargetOp();
            String ol = op ? "Quitar OP" : "Dar OP";
            int ow = font.width(ol) + 16;
            // Fila propia encima: con Traer aquí y Expulsar no cabe en la misma.
            int ox = right - ow, oy = by - 20;
            boolean ho = over(ox, oy, ow, 16, mx, my);
            Theme428.drawCard(c, ox, oy, ow, 16, ho ? Theme428.CARD_HOVER : Theme428.CARD_BG, op ? Theme428.BRAND : ho ? Theme428.BORDER_BRIGHT : Theme428.BORDER_SUBTLE);
            c.text(font, ol, ox + 8, oy + 4, op ? Theme428.BRAND : ho ? Theme428.TEXT_PRIMARY : Theme428.TEXT_SECONDARY, false);
            hits.add(new Hit(ox, oy, ow, 16, () -> button(BotInventoryScreenHandler.OP_BUTTON_ID)));
            if (ho) tooltip = Component.literal(op ? "/deop " + title.getString() : "/op " + title.getString());
        }
    }

    private void backToList() {
        if (minecraft == null) return;
        if (minecraft.player != null) minecraft.player.closeContainer();
        minecraft.gui.setScreen(new InventoriesScreen(new Menu428Screen(null)));
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event428, boolean doubleClick428) {
        double mx = event428.x(), my = event428.y(); int button = MouseButtons428.classic(event428);
        if (button == 0) {
            for (Hit hit : List.copyOf(hits)) {
                if (hit.contains(mx, my)) {
                    hit.action().run();
                    return true;
                }
            }
        }
        return super.mouseClicked(event428, doubleClick428);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context) {
        int mouseX = context.mouseX();
        int mouseY = context.mouseY();
        float delta = context.partialTicks();
        super.extractRenderState(context);
        if (!tooltipStack.isEmpty()) context.setTooltipForNextFrame(font, tooltipStack, mouseX, mouseY);
        else if (tooltip != null) context.setTooltipForNextFrame(font, tooltip, mouseX, mouseY);
    }
}
