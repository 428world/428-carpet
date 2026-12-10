package smp.carpet428.client.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

public final class UiTextField extends EditBox {
    private final String placeholder;
    private java.util.function.Predicate<String> filter = t -> true;
    public void setFilter(java.util.function.Predicate<String> filter) { this.filter = filter != null ? filter : t -> true; }
    @Override public void insertText(String text) {
        String before = getValue(); int cursor = getCursorPosition();
        super.insertText(text);
        if (!filter.test(getValue())) { setValue(before); setCursorPosition(cursor); }
    }

    public UiTextField(Font tr, int x, int y, int w, int h, String placeholder) {
        super(tr, x + 6, y + Math.max(2, (h - 8) / 2), Math.max(16, w - 12), Math.max(10, h - 4), Component.literal(placeholder));
        this.placeholder = placeholder;
        setBordered(false);
        setTextColor(Theme428.TEXT_PRIMARY);
        setTextColorUneditable(Theme428.TEXT_SECONDARY);
    }

    public int boxX() {
        return getX() - 6;
    }

    public int boxY() {
        return getY() - Math.max(2, (getHeight() + 4 - 8) / 2);
    }

    public void setBoxBounds(int x, int y, int w, int h) {
        setPosition(x + 6, y + Math.max(2, (h - 8) / 2));
        setWidth(Math.max(16, w - 12));
    }

    public void renderBox(GuiGraphicsExtractor c, int x, int y, int w, int h, int mouseX, int mouseY, float delta) {
        boolean hovered = mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
        int border = isFocused()
            ? Theme428.INPUT_FOCUS_BORDER
            : (hovered ? Theme428.BORDER_BRIGHT : Theme428.INPUT_BORDER);
        c.fill(x, y, x + w, y + h, Theme428.INPUT_BG);
        c.outline(x, y, w, h, border);
        super.extractWidgetRenderState(c, mouseX, mouseY, delta);
        if (getValue().isEmpty() && !isFocused() && placeholder != null && !placeholder.isEmpty()) {
            Font tr = Minecraft.getInstance().font;
            String shown = Theme428.ellipsize(tr, placeholder, w - 14);
            c.text(tr, shown, x + 6, y + (h - 8) / 2, Theme428.TEXT_MUTED, false);
        }
    }
}
