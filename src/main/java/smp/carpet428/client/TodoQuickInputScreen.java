package smp.carpet428.client;

import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;
import smp.carpet428.client.ui.Theme428;
import smp.carpet428.client.ui.UiTextField;
import smp.carpet428.network.TodoActionPayload;

/**
 * Cuadro flotante para apuntar una nota personal sin salir del juego.
 * Enter guarda y cierra; Shift+Enter guarda y deja el cuadro abierto para otra. Debajo, las últimas notas.
 */
public final class TodoQuickInputScreen extends Screen {
    private static final int BOX_W = 360;
    private static final int TOP_H = 44;
    private static final int LINE_H = 12;
    private static final int SHOWN = 3;
    private static final int GREEN = 0xFF5FD38A, GREEN_BG = 0xFF1F3A2A, GREEN_TEXT = 0xFFC8F5D8;

    private UiTextField input;
    private int boxX, boxY, boxH;
    private int added;

    public TodoQuickInputScreen() {
        super(Text.literal("Nueva nota"));
    }

    @Override
    protected void init() {
        clearChildren();
        boxX = (width - BOX_W) / 2;
        String old = input != null ? input.getText() : "";
        input = new UiTextField(textRenderer, boxX + 8, 0, BOX_W - 76, 19, "Escribe una nota y pulsa Enter…");
        input.setMaxLength(140);
        input.setText(old);
        addSelectableChild(input);
        setFocused(input);
        input.setFocused(true);
        layoutBox();
    }

    private void layoutBox() {
        int lines = Math.min(SHOWN, DockOverlay428.todos().size());
        boxH = TOP_H + (lines > 0 ? 8 + lines * LINE_H : 0);
        boxY = Math.max(24, height - 52 - boxH);
    }

    private void submit(boolean another) {
        String note = input.getText().strip();
        if (!note.isEmpty()) {
            ClientPlayNetworking.send(new TodoActionPayload("add", 0, note));
            added++;
        }
        if (another && !note.isEmpty()) {
            input.setText("");
        } else {
            close();
        }
    }

    @Override
    public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) {
        // Sin oscurecer ni desenfocar: es una entrada rápida sobre el juego.
    }

    private int addX() {
        return boxX + BOX_W - 62;
    }

    @Override
    public void render(DrawContext c, int mx, int my, float d) {
        layoutBox();
        c.fill(boxX - 2, boxY + 2, boxX + BOX_W + 2, boxY + boxH + 3, 0x55000000);
        c.fill(boxX, boxY, boxX + BOX_W, boxY + boxH, 0xEE0D0D10);
        c.drawBorder(boxX, boxY, BOX_W, boxH, Theme428.BORDER_BRIGHT);

        String title = added > 0 ? "Nueva nota · " + added + (added == 1 ? " guardada" : " guardadas") : "Nueva nota";
        c.drawText(textRenderer, title, boxX + 8, boxY + 6, added > 0 ? GREEN_TEXT : Theme428.TEXT_PRIMARY, false);
        String hint = "Enter guarda · Shift+Enter otra · Esc";
        c.drawText(textRenderer, hint, boxX + BOX_W - 8 - textRenderer.getWidth(hint), boxY + 6, Theme428.TEXT_MUTED, false);

        input.setBoxBounds(boxX + 8, boxY + 18, BOX_W - 76, 19);
        input.renderBox(c, boxX + 8, boxY + 18, BOX_W - 76, 19, mx, my, d);

        int bx = addX(), by = boxY + 18;
        boolean hb = mx >= bx && mx < bx + 54 && my >= by && my < by + 19;
        Theme428.drawCard(c, bx, by, 54, 19, hb ? 0xFF28503A : GREEN_BG, GREEN);
        c.drawText(textRenderer, "Añadir", bx + (54 - textRenderer.getWidth("Añadir")) / 2, by + 6, GREEN_TEXT, false);

        List<String> todos = DockOverlay428.todos();
        int lines = Math.min(SHOWN, todos.size());
        if (lines > 0) {
            int ly = boxY + TOP_H + 2;
            c.fill(boxX + 8, ly - 2, boxX + BOX_W - 8, ly - 1, Theme428.BORDER_SUBTLE);
            String more = todos.size() > SHOWN ? "+" + (todos.size() - SHOWN) + " más" : "";
            for (int i = 0; i < lines; i++) {
                String n = todos.get(todos.size() - 1 - i);
                int maxW = BOX_W - 28 - (i == 0 && !more.isEmpty() ? textRenderer.getWidth(more) + 8 : 0);
                c.drawText(textRenderer, "•", boxX + 10, ly + 2 + i * LINE_H, Theme428.TEXT_MUTED, false);
                c.drawText(textRenderer, Theme428.ellipsize(textRenderer, n, maxW), boxX + 18, ly + 2 + i * LINE_H, Theme428.TEXT_SECONDARY, false);
            }
            if (!more.isEmpty()) c.drawText(textRenderer, more, boxX + BOX_W - 8 - textRenderer.getWidth(more), ly + 2, Theme428.TEXT_MUTED, false);
        }
        super.render(c, mx, my, d);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
            submit((modifiers & GLFW.GLFW_MOD_SHIFT) != 0);
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button == 0) {
            if (mx < boxX || mx >= boxX + BOX_W || my < boxY || my >= boxY + boxH) {
                close();
                return true;
            }
            int bx = addX(), by = boxY + 18;
            if (mx >= bx && mx < bx + 54 && my >= by && my < by + 19) {
                submit(false);
                return true;
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    @Override
    public void close() {
        client.setScreen(null);
    }
}
