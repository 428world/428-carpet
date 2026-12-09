package smp.carpet428.client;

import java.util.List;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.util.math.MathHelper;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;
import smp.carpet428.client.ui.Theme428;
import smp.carpet428.client.ui.UiTextField;
import smp.carpet428.network.ScreenOpenNetworking.DockState;
import smp.carpet428.network.ScreenOpenNetworking.WaypointInfo;

/** Apartado Waypoints del menú: lista los puntos globales, permite guardar uno aquí, ir (creativo) y borrar. */
final class WaypointsScreen extends MenuSubScreen {
    private static final int ROW_H = 24;

    private UiTextField nameField;
    private int scroll;
    private @Nullable String pendingDelete;

    WaypointsScreen(@Nullable Screen parent) {
        super("Waypoints", parent);
    }

    @Override
    protected void init() {
        layout();
        nameField = new UiTextField(textRenderer, panelX + 12, bodyTop() + 10, 180, 20, "Nombre del waypoint");
        nameField.setMaxLength(32);
        addSelectableChild(nameField);
        Menu428Screen.requestState();
    }

    private void add() {
        String name = nameField.getText().trim();
        if (!name.matches("[A-Za-z0-9_-]{1,32}")) {
            setFooter("Nombre inválido: solo letras, números, '-' o '_' (máx. 32).", true);
            return;
        }
        command("waypoints add " + name, false);
        nameField.setText("");
        setFooter("Waypoint \"" + name + "\" guardado en tu posición.", false);
        Menu428Screen.requestState();
    }

    private void delete(String name) {
        if (!name.equals(pendingDelete)) {
            pendingDelete = name;
            setFooter("Pulsa × otra vez para borrar \"" + name + "\".", true);
            return;
        }
        pendingDelete = null;
        command("waypoints del " + name, false);
        setFooter("Waypoint \"" + name + "\" borrado.", false);
        Menu428Screen.requestState();
    }

    private static String shortDim(String dim) {
        if (dim == null) return "?";
        return switch (dim) {
            case "minecraft:overworld" -> "Overworld";
            case "minecraft:the_nether" -> "Nether";
            case "minecraft:the_end" -> "End";
            default -> dim.contains(":") ? dim.substring(dim.indexOf(':') + 1) : dim;
        };
    }

    @Override
    public void render(DrawContext c, int mx, int my, float delta) {
        super.render(c, mx, my, delta);
        hits.clear();
        if (client == null || client.player == null) return;
        layout();
        DockState s = state();
        List<WaypointInfo> list = s.waypointList != null ? s.waypointList : List.of();
        boolean creative = client.player.isCreative();

        drawFrame(c, "WAYPOINTS", list.size() + (list.size() == 1 ? " punto guardado" : " puntos guardados") + " · compartidos por todo el servidor",
            creative ? "Ir teletransporta al waypoint  ·  × borra (dos clics)" : "Ir solo funciona en creativo  ·  × borra (dos clics)", mx, my);

        int x = panelX + 12;
        int w = panelW - 24;
        int top = bodyTop() + 10;

        // Barra para guardar uno nuevo.
        int fieldW = Math.min(220, w - 140);
        nameField.setBoxBounds(x, top, fieldW, 20);
        nameField.renderBox(c, x, top, fieldW, 20, mx, my, delta);
        button(c, x + fieldW + 6, top, 120, 20, "Guardar aquí", false, mx, my, this::add);
        String here = String.format("%d, %d, %d", client.player.getBlockX(), client.player.getBlockY(), client.player.getBlockZ());
        c.drawText(textRenderer, here, x + w - textRenderer.getWidth(here), top + 6, Theme428.TEXT_MUTED, false);

        int listTop = top + 30;
        int listBottom = bodyBottom() - 8;
        label(c, "GUARDADOS", x, listTop);
        listTop += 12;
        if (list.isEmpty()) {
            c.drawText(textRenderer, "Todavía no hay waypoints. Escribe un nombre y pulsa Guardar aquí.", x, listTop + 4, Theme428.TEXT_SECONDARY, false);
            return;
        }

        int visible = Math.max(1, (listBottom - listTop) / ROW_H);
        int maxScroll = Math.max(0, list.size() - visible);
        scroll = MathHelper.clamp(scroll, 0, maxScroll);
        String dimHere = client.player.getWorld().getRegistryKey().getValue().toString();
        c.enableScissor(x, listTop, x + w, listBottom);
        for (int i = scroll; i < Math.min(list.size(), scroll + visible); i++) {
            WaypointInfo wp = list.get(i);
            int ry = listTop + (i - scroll) * ROW_H;
            int rw = w - (maxScroll > 0 ? 8 : 0);
            boolean hover = over(x, ry, rw, ROW_H - 3, mx, my);
            Theme428.drawCard(c, x, ry, rw, ROW_H - 3, hover ? Theme428.CARD_HOVER : Theme428.CARD_BG, Theme428.BORDER_SUBTLE);
            int ty = ry + (ROW_H - 3 - 8) / 2 + 1;
            c.drawText(textRenderer, Theme428.ellipsize(textRenderer, wp.name, 140), x + 8, ty, Theme428.TEXT_PRIMARY, false);
            int bx = x + 156;
            bx += Theme428.drawBadge(c, textRenderer, bx, ty - 2, shortDim(wp.dimension), Theme428.CARD_SELECTED, Theme428.TEXT_SECONDARY) + 6;
            String coords = wp.x + ", " + wp.y + ", " + wp.z;
            c.drawText(textRenderer, coords, bx, ty, Theme428.TEXT_SECONDARY, false);
            bx += textRenderer.getWidth(coords) + 8;
            if (wp.dimension != null && wp.dimension.equals(dimHere)) {
                double dx = wp.x + 0.5 - client.player.getX();
                double dz = wp.z + 0.5 - client.player.getZ();
                String dist = Math.round(Math.sqrt(dx * dx + dz * dz)) + " m";
                c.drawText(textRenderer, dist, bx, ty, Theme428.TEXT_MUTED, false);
            }
            int right = x + rw - 4;
            boolean confirm = wp.name.equals(pendingDelete);
            int delW = confirm ? 54 : 18;
            button(c, right - delW, ry + 2, delW, ROW_H - 7, confirm ? "¿Borrar?" : "×", confirm, mx, my, () -> delete(wp.name));
            right -= delW + 4;
            button(c, right - 34, ry + 2, 34, ROW_H - 7, "Ir", false, mx, my,
                creative ? () -> command("waypoints tp " + wp.name, true) : null);
        }
        c.disableScissor();
        if (maxScroll > 0) {
            Theme428.drawScrollbar(c, x + w - 4, listTop, listBottom, list.size(), visible, scroll, false);
        }
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double h, double v) {
        scroll -= (int) Math.signum(v);
        return true;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (nameField.isFocused() && (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER)) {
            add();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }
}
