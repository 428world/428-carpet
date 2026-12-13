package smp.carpet428.client.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public abstract class UiScreen extends Screen {
    protected int panelX;
    protected int panelY;
    protected int panelW;
    protected int panelH;
    /** Zona del botón "← Menú" del último frame (ancho 0 si no se dibujó). */
    private int backX, backY, backW, backH;

    protected UiScreen(Component title) {
        super(title);
    }

    /** Tamaño de todas las ventanas del menú 428, para que no cambie al ir de una a otra. */
    protected static final int PANEL_W = 780;
    protected static final int PANEL_H = 470;

    /** Panel estándar: 780×470 como mucho, y si la ventana es pequeña, el 88 % del ancho y el 85 % del alto. */
    protected void computeStandardPanel() {
        computePanel(Math.min(PANEL_W, (int) (width * 0.88)), Math.min(PANEL_H, (int) (height * 0.85)));
    }

    protected void computePanel(int preferredW, int preferredH) {
        panelW = Math.min(Math.max(420, preferredW), Math.max(320, width - 28));
        panelH = Math.min(Math.max(280, preferredH), Math.max(220, height - 28));
        panelX = (width - panelW) / 2;
        panelY = (height - panelH) / 2;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        try {
            extractBlurredBackground(context);
        } catch (RuntimeException ignored) {
        }
        context.fillGradient(0, 0, width, height, Theme428.BACKDROP_TOP, Theme428.BACKDROP_BOTTOM);
    }

    protected void drawWindowFrame(GuiGraphicsExtractor c, String title, String subtitle) {
        Theme428.drawPanel(c, panelX, panelY, panelW, panelH);
        Theme428.drawHeader(c, panelX, panelY, panelW, 44);
        c.fill(panelX + 1, panelY + 1, panelX + 4, panelY + 43, Theme428.ACCENT_GOLD);
        int tx = panelX + 14;
        backW = 0;
        if (smp.carpet428.client.Menu428Screen.isMenuChild(this)) {
            String label = "← Menú";
            backX = panelX + 10;
            backY = panelY + 12;
            backW = font.width(label) + 14;
            backH = 20;
            Minecraft mc = Minecraft.getInstance();
            double mx = mc.mouseHandler.xpos() * mc.getWindow().getGuiScaledWidth() / Math.max(1, mc.getWindow().getScreenWidth());
            double my = mc.mouseHandler.ypos() * mc.getWindow().getGuiScaledHeight() / Math.max(1, mc.getWindow().getScreenHeight());
            boolean hover = isMenuBackHit(mx, my);
            Theme428.drawCard(c, backX, backY, backW, backH, hover ? Theme428.CARD_HOVER : Theme428.CARD_BG,
                hover ? Theme428.BORDER_BRIGHT : Theme428.BORDER_SUBTLE);
            c.text(font, label, backX + 7, backY + 6, hover ? Theme428.TEXT_PRIMARY : Theme428.TEXT_SECONDARY, false);
            tx = backX + backW + 10;
        }
        c.text(font, title, tx, panelY + 10, Theme428.TEXT_PRIMARY);
        if (subtitle != null && !subtitle.isEmpty()) {
            c.text(font, subtitle, tx, panelY + 25, Theme428.TEXT_SECONDARY, false);
        }
    }

    /** true si el punto cae sobre el botón "← Menú" dibujado en la cabecera. */
    public boolean isMenuBackHit(double mouseX, double mouseY) {
        return backW > 0 && mouseX >= backX && mouseX < backX + backW && mouseY >= backY && mouseY < backY + backH;
    }

    protected void drawCloseButton(GuiGraphicsExtractor c, int mouseX, int mouseY) {
        int bx = panelX + panelW - 28;
        int by = panelY + 10;
        boolean hover = mouseX >= bx && mouseX < bx + 20 && mouseY >= by && mouseY < by + 20;
        if (hover) {
            c.fill(bx, by, bx + 20, by + 20, 0x40E55353);
            c.outline(bx, by, 20, 20, Theme428.withAlpha(Theme428.ACCENT_RED, 0x90));
        }
        c.text(font, "\u00D7", bx + 7, by + 6, hover ? Theme428.TEXT_PRIMARY : Theme428.TEXT_SECONDARY);
    }

    protected boolean isCloseButtonHit(double mouseX, double mouseY) {
        int bx = panelX + panelW - 28;
        int by = panelY + 10;
        return mouseX >= bx && mouseX < bx + 20 && mouseY >= by && mouseY < by + 20;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
