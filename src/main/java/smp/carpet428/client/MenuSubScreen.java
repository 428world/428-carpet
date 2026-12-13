package smp.carpet428.client;
import net.minecraft.client.input.MouseButtonEvent;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;
import smp.carpet428.client.ui.Theme428;
import smp.carpet428.client.ui.UiScreen;
import smp.carpet428.network.ScreenOpenNetworking.DockState;

/** Base de los apartados del menú que viven solo en el cliente (Waypoints, Buscar, Inventarios). */
abstract class MenuSubScreen extends UiScreen {
    protected static final int HEADER_H = 44;
    protected static final int FOOTER_H = 20;

    protected record Hit(int x, int y, int w, int h, Runnable action) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    protected final @Nullable Screen parent;
    protected final List<Hit> hits = new ArrayList<>();
    protected @Nullable String footer;
    protected int footerColor = Theme428.TEXT_MUTED;

    protected MenuSubScreen(String title, @Nullable Screen parent) {
        super(Component.literal(title));
        this.parent = parent;
    }

    @Override
    public void onClose() {
        if (minecraft != null) minecraft.gui.setScreen(parent);
    }

    protected DockState state() {
        return DockOverlay428.state();
    }

    protected void layout() {
        computeStandardPanel();
    }

    protected int bodyTop() { return panelY + HEADER_H; }
    protected int bodyBottom() { return panelY + panelH - FOOTER_H; }

    /** Ejecuta un comando en el servidor; si leave, vuelve al juego para ver el resultado en el chat. */
    protected void command(String cmd, boolean leave) {
        if (minecraft == null || minecraft.player == null || minecraft.player.connection == null) return;
        minecraft.player.connection.sendCommand(cmd);
        if (leave) minecraft.gui.setScreen(null);
    }

    protected static boolean over(int x, int y, int w, int h, int mx, int my) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    protected void button(GuiGraphicsExtractor c, int x, int y, int w, int h, String label, boolean active, int mx, int my, @Nullable Runnable action) {
        boolean hover = action != null && over(x, y, w, h, mx, my);
        int bg = active ? Theme428.CARD_SELECTED : hover ? Theme428.CARD_HOVER : Theme428.CARD_BG;
        int border = active ? Theme428.TEXT_PRIMARY : hover ? Theme428.BORDER_BRIGHT : Theme428.BORDER_SUBTLE;
        Theme428.drawCard(c, x, y, w, h, bg, border);
        int color = action == null && !active ? Theme428.TEXT_MUTED : active || hover ? Theme428.TEXT_PRIMARY : Theme428.TEXT_SECONDARY;
        c.text(font, label, x + (w - font.width(label)) / 2, y + (h - 7) / 2, color, false);
        if (action != null) hits.add(new Hit(x, y, w, h, action));
    }

    protected void label(GuiGraphicsExtractor c, String text, int x, int y) {
        c.text(font, text, x, y, Theme428.TEXT_MUTED, false);
    }

    protected void setFooter(@Nullable String text, boolean error) {
        footer = text;
        footerColor = error ? Theme428.TEXT_PRIMARY : Theme428.TEXT_SECONDARY;
    }

    /** Marco, cabecera, × y pie comunes. Devuelve después de dibujar el marco; el contenido va entre bodyTop y bodyBottom. */
    protected void drawFrame(GuiGraphicsExtractor c, String title, String subtitle, String defaultHint, int mx, int my) {
        drawWindowFrame(c, title, subtitle);
        drawCloseButton(c, mx, my);
        hits.add(new Hit(panelX + panelW - 28, panelY + 10, 20, 20, this::onClose));
        Theme428.drawFooter(c, panelX, bodyBottom(), panelW, panelY + panelH);
        String hint = footer != null ? footer : defaultHint;
        c.text(font, Theme428.ellipsize(font, hint, panelW - 24), panelX + 12, bodyBottom() + 7,
            footer != null ? footerColor : Theme428.TEXT_MUTED, false);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event428, boolean doubleClick428) {
        double mx = event428.x(), my = event428.y(); int button = MouseButtons428.classic(event428);
        if (button == 0) {
            for (Hit hit : List.copyOf(hits)) {
                if (hit.contains(mx, my)) {
                    hit.action.run();
                    return true;
                }
            }
        }
        return super.mouseClicked(event428, doubleClick428);
    }
}
