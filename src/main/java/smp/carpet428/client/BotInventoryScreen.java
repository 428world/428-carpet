package smp.carpet428.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.client.gui.screen.ingame.InventoryScreen;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.screen.slot.Slot;
import net.minecraft.text.Text;
import net.minecraft.util.Util;
import org.jetbrains.annotations.Nullable;
import smp.carpet428.bot.BotInventoryScreenHandler;
import smp.carpet428.client.ui.Theme428;

/**
 * Inventario de un bot, jugador conectado o cuenta offline (/viewinv), con el marco oscuro del mod.
 * Las posiciones de los slots viven en {@link BotInventoryScreenHandler}; esta clase dibuja todo lo demás.
 */
public final class BotInventoryScreen extends HandledScreen<BotInventoryScreenHandler> {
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
    private static final int AMBER = 0xFFF0B44C;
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
    private @Nullable Text tooltip;
    private ItemStack tooltipStack = ItemStack.EMPTY;

    public BotInventoryScreen(BotInventoryScreenHandler handler, PlayerInventory inventory, Text title) {
        super(handler, inventory, title);
        this.backgroundWidth = W;
        this.backgroundHeight = H;
    }

    private boolean isBot() {
        return "Bot".equals(handler.getStatusLabel());
    }

    private boolean isOffline() {
        return "Offline".equals(handler.getStatusLabel());
    }

    private void button(int id) {
        if (client != null && client.interactionManager != null) client.interactionManager.clickButton(handler.syncId, id);
    }

    private static boolean over(int x, int y, int w, int h, int mx, int my) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    @Override
    protected void drawForeground(DrawContext context, int mouseX, int mouseY) {
        // Todo el texto se dibuja en drawBackground.
    }

    @Override
    protected void drawBackground(DrawContext c, float delta, int mx, int my) {
        hits.clear();
        tooltip = null;
        tooltipStack = ItemStack.EMPTY;
        int x = this.x, y = this.y;

        Theme428.drawPanel(c, x, y, W, H);
        Theme428.drawHeader(c, x, y, W, HEADER_H);
        drawHeader(c, x, y, mx, my);

        // Modelo
        Theme428.drawCard(c, x + ENT_X, y + ENT_Y, ENT_W, ENT_H, SLOT_BG, Theme428.BORDER_SUBTLE);
        LivingEntity bot = handler.getClientBot();
        if (bot != null && !bot.isRemoved()) {
            InventoryScreen.drawEntity(c, x + ENT_X, y + ENT_Y, x + ENT_X + ENT_W, y + ENT_Y + ENT_H, 28, 0.0625f, mx, my, bot);
        } else {
            String s = isOffline() ? "Offline" : "Lejos";
            c.drawText(textRenderer, s, x + ENT_X + (ENT_W - textRenderer.getWidth(s)) / 2, y + ENT_Y + ENT_H / 2 - 4, Theme428.TEXT_MUTED, false);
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
        int selected = handler.getSelectedHotbarSlot();
        for (int i = 0; i < handler.slots.size(); i++) {
            Slot slot = handler.slots.get(i);
            boolean active = i == HOTBAR_FIRST + selected;
            Theme428.drawCard(c, x + slot.x - 1, y + slot.y - 1, 18, 18, SLOT_BG, active ? AMBER : Theme428.BORDER_SUBTLE);
        }

        drawActions(c, x, y, mx, my);
    }

    private void label(DrawContext c, String text, int x, int y) {
        c.drawText(textRenderer, text, x, y, Theme428.TEXT_MUTED, false);
    }

    private void drawHeader(DrawContext c, int x, int y, int mx, int my) {
        String back = "← Inventarios";
        int bw = textRenderer.getWidth(back) + 12;
        boolean hb = over(x + 6, y + 7, bw, 16, mx, my);
        Theme428.drawCard(c, x + 6, y + 7, bw, 16, hb ? Theme428.CARD_HOVER : Theme428.CARD_BG, hb ? Theme428.BORDER_BRIGHT : Theme428.BORDER_SUBTLE);
        c.drawText(textRenderer, back, x + 12, y + 11, hb ? Theme428.TEXT_PRIMARY : Theme428.TEXT_SECONDARY, false);
        hits.add(new Hit(x + 6, y + 7, bw, 16, this::backToList));

        int tx = x + 6 + bw + 8;
        String chip = isBot() ? "BOT" : isOffline() ? "OFFLINE" : "EN LÍNEA";
        int chipColor = isBot() ? VIOLET : isOffline() ? AMBER : GREEN;
        int chipW = textRenderer.getWidth(chip) + 8;
        int maxName = W - (tx - x) - chipW - 58;
        String name = Theme428.ellipsize(textRenderer, title.getString(), maxName);
        c.drawText(textRenderer, name, tx, y + 5, Theme428.TEXT_PRIMARY, false);
        int cx = tx + textRenderer.getWidth(name) + 6;
        Theme428.drawCard(c, cx, y + 3, chipW, 11, 0xFF15151B, Theme428.withAlpha(chipColor & 0xFFFFFF, 0x80));
        c.drawText(textRenderer, chip, cx + 4, y + 5, chipColor, false);
        if (!isOffline() && handler.isTargetOp()) {
            int ox = cx + chipW + 4;
            Theme428.drawCard(c, ox, y + 3, textRenderer.getWidth("OP") + 8, 11, 0xFF15151B, Theme428.withAlpha(AMBER & 0xFFFFFF, 0x80));
            c.drawText(textRenderer, "OP", ox + 4, y + 5, AMBER, false);
        }
        c.drawText(textRenderer, Theme428.ellipsize(textRenderer, subtitle(), W - (tx - x) - 26), tx, y + 18, Theme428.TEXT_MUTED, false);

        int closeX = x + W - 20;
        boolean hc = over(closeX, y + 8, 14, 14, mx, my);
        c.drawText(textRenderer, "×", closeX + 4, y + 11, hc ? Theme428.TEXT_PRIMARY : Theme428.TEXT_MUTED, false);
        hits.add(new Hit(closeX, y + 8, 14, 14, this::close));
    }

    private String subtitle() {
        if (isOffline()) return "Archivo playerdata · se guarda al cerrar";
        LivingEntity bot = handler.getClientBot();
        if (bot == null || bot.isRemoved() || client == null || client.world == null) return "Fuera de tu distancia de visión · cambios en vivo";
        String dim = switch (client.world.getRegistryKey().getValue().getPath()) {
            case "overworld" -> "Overworld";
            case "the_nether" -> "Nether";
            case "the_end" -> "End";
            default -> client.world.getRegistryKey().getValue().getPath();
        };
        return String.format(Locale.ROOT, "%s · %d, %d, %d · cambios en vivo", dim, bot.getBlockX(), bot.getBlockY(), bot.getBlockZ());
    }

    private void drawMainHand(DrawContext c, int x, int y, int mx, int my) {
        int selected = handler.getSelectedHotbarSlot();
        for (int i = 0; i < 9; i++) {
            int bx = x + HAND_X + i * 18, by = y + HAND_Y;
            boolean active = i == selected;
            boolean hover = over(bx, by, 18, 18, mx, my);
            Theme428.drawCard(c, bx, by, 18, 18, active ? 0xFF2A2418 : hover ? Theme428.CARD_HOVER : SLOT_BG,
                active ? AMBER : hover ? Theme428.BORDER_BRIGHT : Theme428.BORDER_SUBTLE);
            ItemStack stack = handler.getSlot(HOTBAR_FIRST + i).getStack();
            if (stack.isEmpty()) {
                String n = String.valueOf(i + 1);
                c.drawText(textRenderer, n, bx + (18 - textRenderer.getWidth(n)) / 2, by + 5, active ? AMBER : Theme428.TEXT_MUTED, false);
            } else {
                c.drawItem(stack, bx + 1, by + 1);
                c.drawStackOverlay(textRenderer, stack, bx + 1, by + 1);
            }
            if (hover) {
                if (!stack.isEmpty()) tooltipStack = stack;
                else tooltip = Text.literal(active ? "Ranura " + (i + 1) + " (activa)" : "Usar la ranura " + (i + 1));
            }
            final int idx = i;
            if (!active) hits.add(new Hit(bx, by, 18, 18, () -> button(idx)));
        }
    }

    private void drawModes(DrawContext c, int x, int y, int mx, int my) {
        int activeMode = handler.getGameModeCode();
        int by = y + MODE_Y;
        for (int i = 0; i < MODE_LABELS.length; i++) {
            boolean active = i == activeMode;
            // Sin permiso para creativo: el botón no aparece (salvo que ya esté en creativo).
            if (i == BotInventoryScreenHandler.MODE_CREATIVE && !handler.canSetCreative() && !active) continue;
            int bx = x + MODE_X;
            boolean hover = !active && over(bx, by, MODE_W, MODE_H, mx, my);
            Theme428.drawCard(c, bx, by, MODE_W, MODE_H, active ? GREEN_BG : hover ? Theme428.CARD_HOVER : Theme428.CARD_BG,
                active ? GREEN : hover ? Theme428.BORDER_BRIGHT : Theme428.BORDER_SUBTLE);
            String l = MODE_LABELS[i];
            c.drawText(textRenderer, l, bx + (MODE_W - textRenderer.getWidth(l)) / 2, by + 4,
                active ? GREEN_TEXT : hover ? Theme428.TEXT_PRIMARY : Theme428.TEXT_SECONDARY, false);
            final int mode = i;
            if (!active) hits.add(new Hit(bx, by, MODE_W, MODE_H, () -> button(BotInventoryScreenHandler.MODE_BUTTON_BASE + mode)));
            by += MODE_H + 2;
        }
    }

    private void drawActions(DrawContext c, int x, int y, int mx, int my) {
        label(c, "ESTADO", x + ACT_X, y + ACT_Y + 1);
        String note = isOffline()
            ? "Editando el archivo .dat de la cuenta. Los cambios se guardan al cerrar esta ventana."
            : "Inventario, ender chest, mano y modo se aplican al instante.";
        int ny = y + ACT_Y + 14;
        for (var line : textRenderer.wrapLines(Text.literal(note), W - ACT_X - 8)) {
            c.drawText(textRenderer, line, x + ACT_X, ny, Theme428.TEXT_SECONDARY, false);
            ny += 10;
        }
        if (isOffline()) return;

        int by = y + H - 8 - 16;
        int right = x + W - 8;
        boolean armed = Util.getMeasuringTimeMs() < kickArmedUntil;
        String kick = armed ? (isBot() ? "¿Desconectar?" : "¿Expulsar?") : "Expulsar…";
        int kw = textRenderer.getWidth(kick) + 16;
        int kx = right - kw;
        boolean hk = over(kx, by, kw, 16, mx, my);
        Theme428.drawCard(c, kx, by, kw, 16, armed ? 0xFF3A1616 : hk ? 0xFF2A1A1A : Theme428.CARD_BG, armed || hk ? RED : 0xFF5A2A2A);
        c.drawText(textRenderer, kick, kx + 8, by + 4, armed || hk ? 0xFFFFB0B0 : RED, false);
        hits.add(new Hit(kx, by, kw, 16, () -> {
            if (Util.getMeasuringTimeMs() < kickArmedUntil) {
                kickArmedUntil = 0;
                button(BotInventoryScreenHandler.KICK_BUTTON_ID);
            } else {
                kickArmedUntil = Util.getMeasuringTimeMs() + 3000;
            }
        }));
        if (hk) tooltip = Text.literal(armed ? "Clic otra vez para confirmar"
            : isBot() ? "Desconectar el bot (/player kill)" : "Expulsar al jugador del servidor");

        if (isBot()) {
            String bring = "Traer aquí";
            int tw = textRenderer.getWidth(bring) + 16;
            int tx = kx - 6 - tw;
            boolean ht = over(tx, by, tw, 16, mx, my);
            Theme428.drawCard(c, tx, by, tw, 16, ht ? 0xFF28503A : GREEN_BG, GREEN);
            c.drawText(textRenderer, bring, tx + 8, by + 4, GREEN_TEXT, false);
            hits.add(new Hit(tx, by, tw, 16, () -> button(BotInventoryScreenHandler.BRING_BUTTON_ID)));
            if (ht) tooltip = Text.literal("Teletransportar el bot hasta ti");
        }
        // OP / deOP: solo si tú puedes usar /op (nivel 3).
        if (client != null && client.player != null && client.player.hasPermissionLevel(3)) {
            boolean op = handler.isTargetOp();
            String ol = op ? "Quitar OP" : "Dar OP";
            int ow = textRenderer.getWidth(ol) + 16;
            // Fila propia encima: con Traer aquí y Expulsar no cabe en la misma.
            int ox = right - ow, oy = by - 20;
            boolean ho = over(ox, oy, ow, 16, mx, my);
            Theme428.drawCard(c, ox, oy, ow, 16, ho ? Theme428.CARD_HOVER : Theme428.CARD_BG, op ? AMBER : ho ? Theme428.BORDER_BRIGHT : Theme428.BORDER_SUBTLE);
            c.drawText(textRenderer, ol, ox + 8, oy + 4, op ? AMBER : ho ? Theme428.TEXT_PRIMARY : Theme428.TEXT_SECONDARY, false);
            hits.add(new Hit(ox, oy, ow, 16, () -> button(BotInventoryScreenHandler.OP_BUTTON_ID)));
            if (ho) tooltip = Text.literal(op ? "/deop " + title.getString() : "/op " + title.getString());
        }
    }

    private void backToList() {
        if (client == null) return;
        if (client.player != null) client.player.closeHandledScreen();
        client.setScreen(new InventoriesScreen(new Menu428Screen(null)));
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button == 0) {
            for (Hit hit : List.copyOf(hits)) {
                if (hit.contains(mx, my)) {
                    hit.action().run();
                    return true;
                }
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        super.render(context, mouseX, mouseY, delta);
        this.drawMouseoverTooltip(context, mouseX, mouseY);
        if (!tooltipStack.isEmpty()) context.drawItemTooltip(textRenderer, tooltipStack, mouseX, mouseY);
        else if (tooltip != null) context.drawTooltip(textRenderer, tooltip, mouseX, mouseY);
    }
}
