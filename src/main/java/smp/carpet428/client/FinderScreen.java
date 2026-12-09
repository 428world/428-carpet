package smp.carpet428.client;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;
import smp.carpet428.client.ui.Theme428;
import smp.carpet428.client.ui.UiTextField;
import smp.carpet428.network.ScreenOpenNetworking.DockState;

/** Apartado Buscar del menú: elige un almacén escaneado (o "cerca de mí") y busca o cuenta un ítem. */
final class FinderScreen extends MenuSubScreen {
    private static final String NEAR_ME = "near_me";
    /** Último lugar elegido en la sesión. */
    private static String lastPlace = NEAR_ME;

    private UiTextField itemField;
    private String place = lastPlace;

    FinderScreen(@Nullable Screen parent) {
        super("Buscar", parent);
    }

    @Override
    protected void init() {
        layout();
        itemField = new UiTextField(textRenderer, panelX + 12, bodyTop() + 10, 200, 20, "Ítem: diamond, oak_log, shulker_box…");
        itemField.setMaxLength(64);
        addSelectableChild(itemField);
        setInitialFocus(itemField);
        Menu428Screen.requestState();
    }

    private void run(boolean count) {
        String item = itemField.getText().trim();
        if (item.isEmpty()) {
            setFooter("Escribe el ítem que quieres " + (count ? "contar." : "buscar."), true);
            return;
        }
        lastPlace = place;
        command((count ? "count " : "find ") + place + " " + item, true);
    }

    @Override
    public void render(DrawContext c, int mx, int my, float delta) {
        super.render(c, mx, my, delta);
        hits.clear();
        if (client == null || client.player == null) return;
        layout();
        DockState s = state();
        List<String> places = new ArrayList<>();
        places.add(NEAR_ME);
        if (s.finderPlaces != null) places.addAll(s.finderPlaces);
        if (!places.contains(place)) place = NEAR_ME;

        drawFrame(c, "BUSCAR", "Encuentra ítems en los almacenes escaneados (/find y /count)",
            "Buscar marca los cofres con partículas  ·  Contar suma ítems y stacks  ·  el resultado sale en el chat", mx, my);

        int x = panelX + 12;
        int w = panelW - 24;
        int py = bodyTop() + 10;

        label(c, "DÓNDE", x, py);
        py += 12;
        int px = x;
        for (String p : places) {
            String text = NEAR_ME.equals(p) ? "Cerca de mí (20)" : p;
            int bw = textRenderer.getWidth(text) + 14;
            if (px + bw > x + w) {
                px = x;
                py += 22;
                if (py > bodyBottom() - 90) break;
            }
            boolean sel = p.equals(place);
            button(c, px, py, bw, 18, text, sel, mx, my, () -> place = p);
            px += bw + 4;
        }
        py += 30;

        label(c, "QUÉ", x, py);
        py += 12;
        int fieldW = Math.min(260, w - 150);
        itemField.setBoxBounds(x, py, fieldW, 20);
        itemField.renderBox(c, x, py, fieldW, 20, mx, my, delta);
        button(c, x + fieldW + 6, py, 70, 20, "Buscar", false, mx, my, () -> run(false));
        button(c, x + fieldW + 80, py, 64, 20, "Contar", false, mx, my, () -> run(true));
        py += 32;

        if (places.size() == 1) {
            c.drawText(textRenderer, Theme428.ellipsize(textRenderer, "Aún no hay almacenes escaneados: solo se busca a 20 bloques de ti.", w), x, py, Theme428.TEXT_SECONDARY, false);
            py += 12;
        }
        if (s.isOp) {
            c.drawText(textRenderer, Theme428.ellipsize(textRenderer, "OP: registra un almacén con /finder scan <pos1> <pos2> <nombre>  ·  /finder list", w), x, py, Theme428.TEXT_MUTED, false);
        }
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (itemField.isFocused() && (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER)) {
            run(Screen.hasShiftDown());
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }
}
