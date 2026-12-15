package smp.carpet428.client.ui;

import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;

public final class UiButton extends AbstractWidget {
    public enum Variant {
        PRIMARY,
        SECONDARY,
        SUCCESS,
        DANGER,
        GHOST
    }

    private final Consumer<UiButton> onPress;
    private Variant variant;
    private float hoverAnim;
    private int customAccent = -1;

    public UiButton(int x, int y, int w, int h, String label, Variant variant, Consumer<UiButton> onPress) {
        super(x, y, w, h, Component.literal(label));
        this.variant = variant;
        this.onPress = onPress;
    }

    public static UiButton primary(int x, int y, int w, int h, String label, Consumer<UiButton> onPress) {
        return new UiButton(x, y, w, h, label, Variant.PRIMARY, onPress);
    }

    public static UiButton secondary(int x, int y, int w, int h, String label, Consumer<UiButton> onPress) {
        return new UiButton(x, y, w, h, label, Variant.SECONDARY, onPress);
    }

    public static UiButton success(int x, int y, int w, int h, String label, Consumer<UiButton> onPress) {
        return new UiButton(x, y, w, h, label, Variant.SUCCESS, onPress);
    }

    public static UiButton danger(int x, int y, int w, int h, String label, Consumer<UiButton> onPress) {
        return new UiButton(x, y, w, h, label, Variant.DANGER, onPress);
    }

    public static UiButton ghost(int x, int y, int w, int h, String label, Consumer<UiButton> onPress) {
        return new UiButton(x, y, w, h, label, Variant.GHOST, onPress);
    }

    public UiButton setVariant(Variant variant) {
        this.variant = variant;
        return this;
    }

    public UiButton setCustomAccent(int accent) {
        this.customAccent = accent;
        return this;
    }

    public void setLabel(String label) {
        setMessage(Component.literal(label));
    }

    @Override
    public void onClick(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
        if (this.active && this.isVisible() && this.onPress != null) {
            this.onPress.accept(this);
        }
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor c) {
        int mouseX = c.mouseX();
        int mouseY = c.mouseY();
        float delta = c.partialTicks();
        float target = (this.active && this.isHovered()) ? 1f : 0f;
        hoverAnim += (target - hoverAnim) * Math.min(1f, delta * 0.45f + 0.2f);

        int bg;
        int hoverBg;
        int border;
        int textColor;

        if (!this.active) {
            bg = 0xFF101014;
            hoverBg = bg;
            border = Theme428.BORDER_SUBTLE;
            textColor = Theme428.TEXT_MUTED;
        } else {
            switch (variant) {
                case PRIMARY -> {
                    int accent = customAccent != -1 ? customAccent : Theme428.ACCENT_GOLD;
                    bg = Theme428.lerpColor(0xFF1C1C22, accent, 0.16f);
                    hoverBg = Theme428.lerpColor(0xFF1C1C22, accent, 0.30f);
                    border = Theme428.withAlpha(accent, 0xCC);
                    textColor = Theme428.TEXT_PRIMARY;
                }
                case SUCCESS -> {
                    bg = 0xFF1D1D24;
                    hoverBg = 0xFF2B2B35;
                    border = 0xFFD0D0DC;
                    textColor = Theme428.TEXT_PRIMARY;
                }
                case DANGER -> {
                    bg = 0xFF18181D;
                    hoverBg = 0xFF282830;
                    border = 0xFF9898A6;
                    textColor = 0xFFE6E6EE;
                }
                case GHOST -> {
                    bg = 0x00000000;
                    hoverBg = 0x2EFFFFFF;
                    border = 0x00000000;
                    textColor = this.isHovered() ? Theme428.TEXT_PRIMARY : Theme428.TEXT_SECONDARY;
                }
                default -> {
                    bg = Theme428.CARD_BG;
                    hoverBg = Theme428.CARD_HOVER;
                    border = this.isHovered() ? Theme428.BORDER_BRIGHT : Theme428.BORDER_SUBTLE;
                    textColor = Theme428.TEXT_PRIMARY;
                }
            }
        }

        int finalBg = Theme428.lerpColor(bg, hoverBg, hoverAnim);
        int x = getX(), y = getY(), w = getWidth(), h = getHeight();
        if ((finalBg >>> 24) > 0) {
            c.fill(x, y, x + w, y + h, finalBg);
        }
        if ((border >>> 24) > 0) {
            c.outline(x, y, w, h, border);
        }

        Font tr = Minecraft.getInstance().font;
        String label = getMessage().getString();
        int tw = tr.width(label);
        int tx = x + Math.max(2, (w - tw) / 2);
        int ty = y + (h - 8) / 2;
        c.text(tr, label, tx, ty, textColor);
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput builder) {
        defaultButtonNarrationText(builder);
    }
}
