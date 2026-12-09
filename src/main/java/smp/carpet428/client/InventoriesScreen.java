package smp.carpet428.client;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.PlayerSkinDrawer;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.util.math.MathHelper;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;
import smp.carpet428.client.ui.Theme428;
import smp.carpet428.client.ui.UiTextField;

/** Apartado Inventarios (OP): abre /viewinv de un jugador conectado, bot u offline. */
final class InventoriesScreen extends MenuSubScreen {
    private static final int CARD_H = 24;

    private UiTextField nameField;
    private int scroll;

    InventoriesScreen(@Nullable Screen parent) {
        super("Inventarios", parent);
    }

    @Override
    protected void init() {
        layout();
        nameField = new UiTextField(textRenderer, panelX + 12, bodyTop() + 10, 180, 20, "Jugador (también offline)");
        nameField.setMaxLength(16);
        addSelectableChild(nameField);
    }

    private void open(String name) {
        if (!name.matches("[A-Za-z0-9_.]{1,16}")) {
            setFooter("Nombre de jugador no válido.", true);
            return;
        }
        command("viewinv " + name, false);
    }

    @Override
    public void render(DrawContext c, int mx, int my, float delta) {
        super.render(c, mx, my, delta);
        hits.clear();
        if (client == null || client.player == null) return;
        layout();

        Collection<PlayerListEntry> entries = client.getNetworkHandler() != null ? client.getNetworkHandler().getPlayerList() : List.of();
        List<PlayerListEntry> players = new ArrayList<>(entries);
        players.sort(Comparator.comparing(e -> e.getProfile().getName().toLowerCase()));

        drawFrame(c, "INVENTARIOS", "Inventario, ender chest y modo de juego de jugadores y bots (/viewinv)",
            "Clic en un jugador para abrir su inventario  ·  escribe un nombre para cuentas offline", mx, my);

        int x = panelX + 12;
        int w = panelW - 24;
        int top = bodyTop() + 10;
        int fieldW = Math.min(220, w - 90);
        nameField.setBoxBounds(x, top, fieldW, 20);
        nameField.renderBox(c, x, top, fieldW, 20, mx, my, delta);
        button(c, x + fieldW + 6, top, 70, 20, "Abrir", false, mx, my, () -> open(nameField.getText().trim()));

        int gridTop = top + 30;
        label(c, "CONECTADOS  " + players.size(), x, gridTop);
        gridTop += 12;
        int gridBottom = bodyBottom() - 8;
        int cols = w >= 420 ? 3 : 2;
        int cw = (w - (cols - 1) * 5) / cols;
        int rowsVisible = Math.max(1, (gridBottom - gridTop + 5) / (CARD_H + 5));
        int rows = (players.size() + cols - 1) / cols;
        scroll = MathHelper.clamp(scroll, 0, Math.max(0, rows - rowsVisible));
        String self = client.player.getGameProfile().getName();
        for (int i = scroll * cols; i < players.size(); i++) {
            int row = i / cols - scroll;
            if (row >= rowsVisible) break;
            PlayerListEntry e = players.get(i);
            String name = e.getProfile().getName();
            int cx = x + (i % cols) * (cw + 5);
            int cy = gridTop + row * (CARD_H + 5);
            boolean hover = over(cx, cy, cw, CARD_H, mx, my);
            Theme428.drawCard(c, cx, cy, cw, CARD_H, hover ? Theme428.CARD_HOVER : Theme428.CARD_BG,
                hover ? Theme428.BORDER_BRIGHT : Theme428.BORDER_SUBTLE);
            PlayerSkinDrawer.draw(c, e.getSkinTextures(), cx + 6, cy + 4, 16);
            c.drawText(textRenderer, Theme428.ellipsize(textRenderer, name, cw - 40), cx + 28, cy + 8,
                hover ? Theme428.TEXT_PRIMARY : Theme428.TEXT_SECONDARY, false);
            if (name.equals(self)) {
                c.drawText(textRenderer, "tú", cx + cw - 6 - textRenderer.getWidth("tú"), cy + 8, Theme428.TEXT_MUTED, false);
            }
            hits.add(new Hit(cx, cy, cw, CARD_H, () -> open(name)));
        }
        Theme428.drawScrollbar(c, x + w - 4, gridTop, gridBottom, rows, rowsVisible, scroll, false);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double h, double v) {
        scroll -= (int) Math.signum(v);
        return true;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (nameField.isFocused() && (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER)) {
            open(nameField.getText().trim());
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }
}
