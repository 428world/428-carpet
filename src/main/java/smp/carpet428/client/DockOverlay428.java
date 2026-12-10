package smp.carpet428.client;

import smp.carpet428.network.ScreenOpenNetworking.WaypointInfo;

import com.google.gson.Gson;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import smp.carpet428.Carpet428;
import smp.carpet428.client.ui.Theme428;
import smp.carpet428.motd.MotdMarkup;
import smp.carpet428.network.ScreenOpenNetworking.DockState;
import smp.carpet428.network.ScreenOpenRequestPayload;
import smp.carpet428.network.TodoActionPayload;

public final class DockOverlay428 {
    private static final Gson GSON = new Gson();
    private static final Identifier LOGO_TEX = Carpet428.id("textures/gui/carpet428_logo.png");
    private static final String[] SERVERS = {"SMP", "CMP", "MMP", "PMP"};
    private static final long JOIN_BANNER_DURATION_MS = 5_000L;
    private static final int TILE_W = 62;
    private static final int TILE_H = 42;
    private static final int PIN_STRIDE = 16 + 3; // DIM_TILE_W + DIM_TILE_GAP
    private static final int PIN_MAX_COLS = 12;
    private static final int TILE_GAP = 6;
    private static final int EDIT_BTN_W = 48;
    private static final int EDIT_BTN_H = 18;
    private static final int TODO_MAX_H = 220;
    private static final int TODO_LINE_H = 10;
    private static final int TODO_ITEM_GAP = 4;
    private static final int TODO_PILL_H = 18;
    private static final int DIM_TILE_W = 16;
    private static final int DIM_TILE_H = 16;
    private static final int DIM_TILE_GAP = 3;
    private static final int DIM_OFFSET_Y = 4;
    private static final int MICRO_SEP_W = 7;
    private static final ItemStack CS_ICON = new ItemStack(Items.ENDER_EYE);
    private static final ItemStack CB_ICON = new ItemStack(Items.DIAMOND_PICKAXE);
    private static final DimButton[] DIMENSIONS = {
        new DimButton("Overworld", "minecraft:overworld", "overworld", Carpet428.id("textures/gui/dim_overworld.png"), Theme428.TEXT_PRIMARY),
        new DimButton("Nether", "minecraft:the_nether", "nether", Carpet428.id("textures/gui/dim_nether.png"), 0xFFD452FF),
        new DimButton("End", "minecraft:the_end", "end", Carpet428.id("textures/gui/dim_end.png"), 0xFFE3E59C)
    };

    private static DockState cachedState = new DockState();

    /** Notas personales tal y como las mandó el servidor la última vez (vacío si no hay). */
    static java.util.List<String> todos() {
        return cachedState.todos != null ? cachedState.todos : java.util.List.of();
    }
    private static boolean visible;
    private static boolean suppressUntilRelease;
    private static float openAnim;
    /** Abierto desde el botón del logo: se queda visible sin mantener Tab hasta Esc o elegir una opción. */
    private static boolean pinned;
    /** Tras abrirse, el dock ignora clics y hover este tiempo, para no activar nada sin querer. */
    private static final long INPUT_GRACE_MS = 150L;
    private static long openedAtMs;
    /** Tab sigue pulsado desde que se eligió una opción: se ignora hasta soltarlo. */
    private static boolean ignoreHeldKey;
    private static long joinBannerStartedMs;
    private static long joinBannerUntilMs;
    private static double todoScroll;

    private DockOverlay428() {}

    public static void updateState(String json) {
        try {
            DockState decoded = GSON.fromJson(json, DockState.class);
            if (decoded == null) return;
            cachedState = decoded;
            if (!decoded.joinMotd) {
                joinBannerUntilMs = 0L;
            } else if (decoded.showJoinBanner) {
                long now = System.currentTimeMillis();
                joinBannerStartedMs = now;
                joinBannerUntilMs = now + JOIN_BANNER_DURATION_MS;
            }
            if (!anySectionEnabled(MinecraftClient.getInstance()) && visible) {
                visible = false;
                openAnim = 0f;
                MinecraftClient client = MinecraftClient.getInstance();
                if (client.currentScreen == null) client.mouse.lockCursor();
            }
        } catch (Exception ignored) {
        }
    }

    public static void clearState() {
        cachedState = new DockState();
        visible = false;
        suppressUntilRelease = false;
        openAnim = 0f;
        joinBannerStartedMs = 0L;
        joinBannerUntilMs = 0L;
    }

    public static void onWorldChange(MinecraftClient client) {
        clearState();
        if (client != null && client.player != null && client.getNetworkHandler() != null
            && ClientPlayNetworking.canSend(ScreenOpenRequestPayload.ID)) {
            ClientPlayNetworking.send(new ScreenOpenRequestPayload("dock"));
        }
    }

    private static boolean canShowCamera(MinecraftClient client) {
        return client != null
            && client.player != null
            && cachedState.cameraMode != null
            && !"off".equals(cachedState.cameraMode);
    }

    private static boolean canShowCarefulBreak(MinecraftClient client) {
        return client != null && client.player != null && cachedState.carefulBreak;
    }

    private static boolean canShowDimensions(MinecraftClient client) {
        return cachedState.dimension
            && client != null
            && client.player != null
            && (client.player.isCreative() || client.player.isSpectator());
    }

    private static boolean anySectionEnabled(MinecraftClient client) {
        return cachedState.joinMotd
            || cachedState.quickDock
            || cachedState.todoList
            || canShowCamera(client)
            || canShowCarefulBreak(client)
            || canShowDimensions(client);
    }

    /** True ONLY while Tab is held and cursor is unlocked for interactive clicks. */
    public static boolean isVisible() {
        MinecraftClient client = MinecraftClient.getInstance();
        return visible
            && anySectionEnabled(client)
            && client.currentScreen == null
            && client.player != null;
    }

    private static boolean isJoinBannerVisible() {
        MinecraftClient client = MinecraftClient.getInstance();
        return !visible
            && cachedState.joinMotd
            && System.currentTimeMillis() < joinBannerUntilMs
            && client.currentScreen == null
            && client.player != null;
    }

    private static boolean isPinnedTodoVisible() {
        MinecraftClient client = MinecraftClient.getInstance();
        return !visible
            && MaterialsHudOverlay.todoPinned
            && cachedState.todoList
            && cachedState.todos != null
            && !cachedState.todos.isEmpty()
            && client.currentScreen == null
            && client.player != null;
    }

    public static void tick(MinecraftClient client, boolean keyHeld) {
        if (client.player == null || client.getNetworkHandler() == null) {
            visible = false;
            suppressUntilRelease = false;
            joinBannerUntilMs = 0L;
            return;
        }
        if (client.currentScreen != null || !anySectionEnabled(client)) {
            pinned = false;
            if (visible) {
                visible = false;
                openAnim = 0f;
                if (client.currentScreen == null) client.mouse.lockCursor();
            }
            if (!keyHeld) suppressUntilRelease = false;
            return;
        }
        if (pinned) {
            if (!keyHeld) return;
            pinned = false; // al pulsar Tab pasa al modo normal: se cierra al soltar
            suppressUntilRelease = false;
            return;
        }
        if (!keyHeld) {
            suppressUntilRelease = false;
            if (visible) {
                visible = false;
                openAnim = 0f;
                client.mouse.lockCursor();
            }
            return;
        }
        if (!suppressUntilRelease && !visible) {
            openedAtMs = System.currentTimeMillis();
            visible = true;
            openAnim = 0f;
            joinBannerUntilMs = 0L;
            ClientPlayNetworking.send(new ScreenOpenRequestPayload("dock"));
            client.mouse.unlockCursor();
        }
    }

    private static List<DockAction> buildActions() {
        List<DockAction> out = new ArrayList<>();
        DockState s = cachedState;
        if (s.actions) out.add(new DockAction("Acciones", "actions", new ItemStack(Items.COMPARATOR)));
        if (s.guide) out.add(new DockAction("Guías", "guide", new ItemStack(Items.BOOKSHELF)));
        if (s.projects) out.add(new DockAction("Proyectos", "projects", new ItemStack(Items.SHULKER_BOX)));
        if (s.perimeters) out.add(new DockAction("Perímetros", "perimeters", new ItemStack(Items.TNT)));
        if (s.exploration) out.add(new DockAction("Mapa", "exploration", new ItemStack(Items.FILLED_MAP)));
        if (s.stats && s.isOp) out.add(new DockAction("Stats", "stats", new ItemStack(Items.WRITABLE_BOOK)));
        if (s.stats && s.isOp) out.add(new DockAction("Registro", "registry", new ItemStack(Items.NAME_TAG)));
        if (s.isOp) out.add(new DockAction("Rules", "rules", new ItemStack(Items.COMMAND_BLOCK)));
        return out;
    }

    private static List<MicroItem> buildMicroToolbar(MinecraftClient client) {
        boolean showCs = canShowCamera(client);
        boolean showCb = canShowCarefulBreak(client);
        boolean showDim = canShowDimensions(client);
        List<MicroItem> items = new ArrayList<>();
        int cursor = 0;

        if (showCs) {
            boolean active = client.player != null && client.player.isSpectator();
            items.add(new MicroItem(false, cursor, DIM_TILE_W, "cs", null, null, CS_ICON, 0xFF3FD8FF, active));
            cursor += DIM_TILE_W;
        }

        if (showCb) {
            if (!items.isEmpty()) {
                items.add(new MicroItem(true, cursor, MICRO_SEP_W, null, null, null, ItemStack.EMPTY, 0, false));
                cursor += MICRO_SEP_W;
            }
            String mode = cachedState.carefulBreakMode == null ? "off" : cachedState.carefulBreakMode;
            int accent = switch (mode) {
                case "sneak" -> 0xFFF6E66D;
                case "always" -> 0xFFE69A28;
                default -> 0;
            };
            boolean active = !"off".equals(mode);
            String nextMode = switch (mode) {
                case "off" -> "sneak";
                case "sneak" -> "always";
                default -> "off";
            };
            items.add(new MicroItem(false, cursor, DIM_TILE_W, "cb:" + nextMode, null, null, CB_ICON, accent, active));
            cursor += DIM_TILE_W;
        }

        if (showDim && client.player != null) {
            if (!items.isEmpty()) {
                items.add(new MicroItem(true, cursor, MICRO_SEP_W, null, null, null, ItemStack.EMPTY, 0, false));
                cursor += MICRO_SEP_W;
            }
            String currentDim = client.player.getWorld().getRegistryKey().getValue().toString();
            for (int i = 0; i < DIMENSIONS.length; i++) {
                DimButton dim = DIMENSIONS[i];
                if (i > 0) cursor += DIM_TILE_GAP;
                boolean current = dim.worldId.equals(currentDim);
                items.add(new MicroItem(false, cursor, DIM_TILE_W, "dim:" + dim.command, dim.worldId, dim.texture, ItemStack.EMPTY, dim.accent, current));
                cursor += DIM_TILE_W;
            }
        }
        return items;
    }

    private static int microToolbarWidth(List<MicroItem> items) {
        if (items.isEmpty()) return 0;
        MicroItem last = items.get(items.size() - 1);
        return last.xOffset + last.width;
    }

    private static Layout resolveLayout(TextRenderer tr, int width, int height, List<MicroItem> microItems, boolean showMotd, boolean showDock, boolean showTodo, int slideOffset, List<DockAction> actions) {
        boolean showMicro = !microItems.isEmpty();
        int microW = microToolbarWidth(microItems);

        int dockRowW = actions.isEmpty() ? 220 : actions.size() * TILE_W + (actions.size() - 1) * TILE_GAP;
        int dockBoxW = showDock ? (dockRowW + 20) : 0;
        int dockBoxH = showDock ? TILE_H + 14 : 0;

        List<String> tasks = cachedState.tasks != null ? cachedState.tasks : List.of();
        int shownTasks = Math.min(3, tasks.size());
        int motdH = showMotd ? 44 + (shownTasks > 0 ? 12 + shownTasks * 12 : 0) : 0;
        int motdW = showMotd ? (showDock ? Math.max(dockBoxW, 420) : 420) : 0;

        int centerW = Math.max(microW, Math.max(motdW, dockBoxW));
        boolean centerActive = showMicro || showMotd || showDock;

        List<String> todos = cachedState.todos != null ? cachedState.todos : List.of();
        boolean todoCompact = todos.isEmpty() || MaterialsHudOverlay.todoCollapsed;
        String compactLabel = todos.isEmpty() ? "+ Nota" : ("Notas (" + todos.size() + ")");

        int todoW = 0;
        boolean todoOnSide = false;
        if (showTodo) {
            if (todoCompact) {
                todoW = Math.max(54, tr.getWidth(compactLabel) + 16);
                todoOnSide = centerActive && width >= centerW + todoW + 24;
            } else if (centerActive && width >= centerW + 208) {
                todoOnSide = true;
                todoW = Math.min(240, Math.max(196, width - centerW - 24));
            } else if (centerActive) {
                // Narrow screen fallback: dock/motd stays centered, todo stacks above them.
                todoOnSide = false;
                todoW = Math.max(280, Math.min(centerW, 380));
            } else {
                todoOnSide = false;
                todoW = Math.min(340, width - 24);
            }
        }

        int baseBottom = height - 48 + slideOffset;
        int centerX = (width - centerW) / 2;
        if (todoOnSide && centerX + centerW + 8 + todoW > width - 8) {
            centerX = Math.max(8, width - 8 - todoW - 8 - centerW);
        }

        int dockX = centerX + (centerW - dockBoxW) / 2;
        int dockY = baseBottom - dockBoxH;
        int motdX = centerX + (centerW - motdW) / 2;
        int motdY = showDock ? (dockY - 8 - motdH) : (baseBottom - motdH);

        int dimX = showMotd ? motdX : (showDock ? dockX : (centerX + (centerW - microW) / 2));
        int dimAnchorBottom = showMotd ? (motdY - DIM_OFFSET_Y) : (showDock ? (dockY - DIM_OFFSET_Y) : baseBottom);
        int dimY = dimAnchorBottom - (showMicro ? DIM_TILE_H : 0);

        int stackTop = showMicro ? dimY : (showMotd ? motdY : dockY);

        // Waypoints fijados: a la derecha de la barra pequeña, alineados al borde derecho, filas hacia arriba.
        List<WaypointInfo> pins = isVisible() && centerActive ? WaypointDock.resolve(cachedState) : List.of();
        int pinRight = showMotd ? motdX + motdW : (showDock ? dockX + dockBoxW : centerX + centerW);
        int pinLeftEdge = showMotd ? motdX : (showDock ? dockX : centerX);
        int pinBaseY = dimAnchorBottom - DIM_TILE_H;
        int pinCols = 0;
        if (!pins.isEmpty()) {
            int fromMicro = showMicro ? (pinRight - (dimX + microW + 12) + DIM_TILE_GAP) / PIN_STRIDE : 0;
            if (showMicro && fromMicro >= 4) {
                pinCols = Math.min(PIN_MAX_COLS, fromMicro);
            } else {
                if (showMicro) pinBaseY -= PIN_STRIDE;
                pinCols = Math.max(1, Math.min(PIN_MAX_COLS, (pinRight - pinLeftEdge + DIM_TILE_GAP) / PIN_STRIDE));
            }
            int rows = (pins.size() + pinCols - 1) / pinCols;
            stackTop = Math.min(stackTop, pinBaseY - (rows - 1) * PIN_STRIDE);
        }
        int maxTodoH = todoOnSide ? Math.min(TODO_MAX_H, Math.max(64, height - 64))
            : (centerActive ? Math.min(TODO_MAX_H, Math.max(64, stackTop - 16)) : Math.min(TODO_MAX_H, Math.max(64, height - 64)));
        TodoLayout todoLayout = (!showTodo || todoCompact)
            ? TodoLayout.EMPTY
            : measureTodos(tr, todos, todoW, true, maxTodoH);
        int todoH = showTodo ? (todoCompact ? TODO_PILL_H : todoLayout.height) : 0;

        int todoX;
        int todoY;
        if (todoOnSide) {
            todoX = centerX + centerW + 8;
            todoY = Math.max(8, baseBottom - todoH);
        } else if (centerActive) {
            todoX = (width - todoW) / 2;
            todoY = Math.max(8, stackTop - 8 - todoH);
        } else {
            todoX = (width - todoW) / 2;
            todoY = Math.max(8, baseBottom - todoH);
        }

        return new Layout(dimX, dimY, motdX, motdY, motdW, motdH, dockX, dockY, dockBoxW, dockBoxH, dockRowW, todoX, todoY, todoW, todoH, shownTasks, todoCompact, compactLabel, todoLayout,
            pins, pinRight, pinBaseY, pinCols);
    }

    /** Esquina superior izquierda del waypoint fijado número {@code i}. */
    private static int[] pinPos(Layout l, int i) {
        int row = i / l.pinCols;
        int col = i % l.pinCols;
        int inRow = Math.min(l.pinCols, l.pins.size() - row * l.pinCols);
        int x = l.pinRight - (inRow - col) * PIN_STRIDE + DIM_TILE_GAP;
        int y = l.pinBaseY - row * PIN_STRIDE;
        return new int[] { x, y };
    }

    private static void renderPins(DrawContext c, TextRenderer tr, Layout l, int mx, int my) {
        MinecraftClient client = MinecraftClient.getInstance();
        boolean canTp = client.player != null && (client.player.isCreative() || client.player.isSpectator());
        WaypointInfo hovered = null;
        for (int i = 0; i < l.pins.size(); i++) {
            WaypointInfo wp = l.pins.get(i);
            int[] p = pinPos(l, i);
            int bx = p[0];
            int by = p[1];
            boolean over = mx >= bx && mx < bx + DIM_TILE_W && my >= by && my < by + DIM_TILE_H;
            if (over) hovered = wp;
            boolean hl = over && canTp;
            c.fill(bx - 1, by + 1, bx + DIM_TILE_W + 1, by + DIM_TILE_H + 2, 0x40000000);
            Theme428.drawCard(c, bx, by, DIM_TILE_W, DIM_TILE_H, hl ? 0xE6282834 : 0xCC121216, over ? Theme428.TEXT_PRIMARY : Theme428.BORDER_SUBTLE);
            if (hl) c.fill(bx + 1, by + 1, bx + DIM_TILE_W - 1, by + 2, Theme428.TEXT_PRIMARY);
            c.getMatrices().pushMatrix();
            c.getMatrices().translate(bx + 2f, by + 2f);
            c.getMatrices().scale(0.75f, 0.75f);
            c.drawItem(WaypointDock.icon(wp), 0, 0);
            c.getMatrices().popMatrix();
        }
        if (hovered == null) return;
        List<Text> lines = new ArrayList<>();
        lines.add(Text.literal(hovered.name));
        lines.add(Text.literal("§7" + WaypointsScreen.dimName(hovered.dimension) + " · " + hovered.x + ", " + hovered.y + ", " + hovered.z));
        if (client.player != null && client.player.getWorld().getRegistryKey().getValue().toString().equals(hovered.dimension)) {
            double dx = hovered.x + 0.5 - client.player.getX();
            double dz = hovered.z + 0.5 - client.player.getZ();
            lines.add(Text.literal("§7a " + (int) Math.round(Math.sqrt(dx * dx + dz * dz)) + " bloques"));
        }
        if (canTp) lines.add(Text.literal("§bClic: ir"));
        pinTooltip = lines;
        pinTooltipX = mx;
        pinTooltipY = my;
    }

    private static TodoLayout measureTodos(TextRenderer tr, List<String> rawTodos, int w, boolean interactive, int maxHeight) {
        List<String> todos = rawTodos != null ? rawTodos : List.of();
        if (todos.isEmpty()) {
            return new TodoLayout(List.of(), 0, 24 + 18);
        }
        List<WrappedTodo> rows = new ArrayList<>();
        int yCursor = 0;
        for (int i = 0; i < todos.size(); i++) {
            String note = todos.get(i);
            String prefix = (i + 1) + ".";
            int prefixW = tr.getWidth(prefix) + 4;
            int maxTextW = Math.max(60, w - (interactive ? 40 : 18) - prefixW);
            List<OrderedText> lines = tr.wrapLines(Text.literal(note), maxTextW);
            if (lines.isEmpty()) lines = List.of(OrderedText.EMPTY);
            int rowH = Math.max(12, lines.size() * TODO_LINE_H) + TODO_ITEM_GAP;
            rows.add(new WrappedTodo(i, prefix, prefixW, lines, yCursor, rowH));
            yCursor += rowH;
        }
        int totalH = Math.min(maxHeight, 26 + yCursor + 2);
        return new TodoLayout(rows, yCursor, totalH);
    }

    public static void render(DrawContext c, float tickDelta) {
        boolean interactive = isVisible();
        boolean joinBanner = !interactive && isJoinBannerVisible();
        if (!interactive && !joinBanner) {
            if (isPinnedTodoVisible()) {
                renderPinnedTodo(c);
            }
            return;
        }

        MinecraftClient client = MinecraftClient.getInstance();
        TextRenderer tr = client.textRenderer;
        int width = GuiScale428.hudWidth(client);
        int height = GuiScale428.hudHeight(client);

        List<MicroItem> microItems = interactive ? buildMicroToolbar(client) : List.of();
        boolean showMotd = interactive ? cachedState.joinMotd : true;
        boolean showDock = interactive && cachedState.quickDock;
        boolean showTodo = interactive && cachedState.todoList;
        if (microItems.isEmpty() && !showMotd && !showDock && !showTodo) return;

        boolean settled = interactive && !inGrace();
        int mx = settled ? (int) Math.round(GuiScale428.hudMouseX(client)) : -9999;
        int my = settled ? (int) Math.round(GuiScale428.hudMouseY(client)) : -9999;

        int slideOffset;
        if (interactive) {
            openAnim = Math.min(1f, openAnim + tickDelta * 0.35f + 0.14f);
            slideOffset = Math.round((1f - openAnim) * 12f);
        } else {
            long elapsed = Math.max(0L, System.currentTimeMillis() - joinBannerStartedMs);
            long remaining = Math.max(0L, joinBannerUntilMs - System.currentTimeMillis());
            if (elapsed < 180L) {
                slideOffset = Math.round((1f - elapsed / 180f) * 12f);
            } else if (remaining < 240L) {
                slideOffset = Math.round((1f - remaining / 240f) * 14f);
            } else {
                slideOffset = 0;
            }
        }

        List<DockAction> actions = showDock ? buildActions() : List.of();
        Layout l = resolveLayout(tr, width, height, microItems, showMotd, showDock, showTodo, slideOffset, actions);

        if (!microItems.isEmpty()) {
            renderMicroToolbar(c, l, microItems, mx, my);
        }
        pinTooltip = null;
        if (!l.pins.isEmpty()) {
            renderPins(c, tr, l, mx, my);
        }
        if (showMotd) {
            renderMotdCard(c, tr, l, interactive, joinBanner, mx, my);
        }
        if (showDock) {
            renderDockBar(c, tr, l, width, actions, mx, my);
        }
        if (showTodo) {
            if (l.todoCompact) {
                renderCompactTodoPill(c, tr, l.todoX, l.todoY, l.todoW, l.todoH, l.compactTodoLabel, mx, my);
            } else {
                renderTodoCard(c, tr, l.todoX, l.todoY, l.todoW, l.todoH, l.todoLayout, true, mx, my);
            }
        }
        if (pinTooltip != null) renderHudTooltip(c, tr, pinTooltip, pinTooltipX, pinTooltipY, width, height);
    }

    /** El tooltip de vanilla se difiere y en el HUD no llega a dibujarse: lo pintamos a mano. */
    private static void renderHudTooltip(DrawContext c, TextRenderer tr, List<Text> lines, int mx, int my, int width, int height) {
        int w = 0;
        for (Text t : lines) w = Math.max(w, tr.getWidth(t));
        w += 12;
        int h = lines.size() * 11 + 8;
        int x = mx + 10;
        if (x + w > width - 4) x = mx - 10 - w;
        int y = my - h - 6;
        if (y < 4) y = my + 14;
        x = Math.max(4, x);
        y = Math.min(y, height - h - 4);
        c.fill(x - 1, y + 1, x + w + 1, y + h + 2, 0x50000000);
        Theme428.drawCard(c, x, y, w, h, 0xF0101014, Theme428.BORDER_BRIGHT);
        for (int i = 0; i < lines.size(); i++) {
            c.drawText(tr, lines.get(i), x + 6, y + 5 + i * 11, i == 0 ? Theme428.TEXT_PRIMARY : Theme428.TEXT_SECONDARY, false);
        }
    }

    private static List<Text> pinTooltip;
    private static int pinTooltipX;
    private static int pinTooltipY;

    private static void renderMicroToolbar(DrawContext c, Layout l, List<MicroItem> items, int mx, int my) {
        int by = l.dimY;
        for (MicroItem item : items) {
            int bx = l.dimX + item.xOffset;
            if (item.separator) {
                c.fill(bx + 3, by + 2, bx + 4, by + DIM_TILE_H - 2, Theme428.BORDER_BRIGHT);
                continue;
            }
            int bw = item.width;
            boolean over = mx >= bx && mx < bx + bw && my >= by && my < by + DIM_TILE_H;
            c.fill(bx - 1, by + 1, bx + bw + 1, by + DIM_TILE_H + 2, 0x40000000);
            int bg = item.active ? 0xE61F2029 : (over ? 0xE6282834 : 0xCC121216);
            int border = item.active ? item.accent : (over ? Theme428.TEXT_PRIMARY : Theme428.BORDER_SUBTLE);
            Theme428.drawCard(c, bx, by, bw, DIM_TILE_H, bg, border);
            if (item.active) {
                c.fill(bx + 1, by + 1, bx + bw - 1, by + 2, item.accent);
            } else if (over) {
                c.fill(bx + 1, by + 1, bx + bw - 1, by + 2, Theme428.TEXT_PRIMARY);
            }
            if (item.texture != null) {
                c.drawTexture(RenderPipelines.GUI_TEXTURED, item.texture, bx + 2, by + 2, 0f, 0f, 12, 12, 12, 12);
            } else if (!item.icon.isEmpty()) {
                c.getMatrices().pushMatrix();
                c.getMatrices().translate(bx + 2f, by + 2f);
                c.getMatrices().scale(0.75f, 0.75f);
                c.drawItem(item.icon, 0, 0);
                c.getMatrices().popMatrix();
            }
        }
    }

    private static void renderMotdCard(DrawContext c, TextRenderer tr, Layout l, boolean interactive, boolean joinBanner, int mx, int my) {
        c.fill(l.motdX - 2, l.motdY + 2, l.motdX + l.motdW + 2, l.motdY + l.motdH + 3, 0x45000000);
        c.fill(l.motdX, l.motdY, l.motdX + l.motdW, l.motdY + l.motdH, 0xE60D0D10);
        c.drawBorder(l.motdX, l.motdY, l.motdW, l.motdH, Theme428.BORDER_BRIGHT);
        c.fill(l.motdX + 1, l.motdY + 1, l.motdX + l.motdW - 1, l.motdY + 2, Theme428.TOP_HIGHLIGHT);

        c.drawTexture(RenderPipelines.GUI_TEXTURED, LOGO_TEX, l.motdX + 10, l.motdY + 8, 0f, 0f, 28, 28, 28, 28);
        c.drawTextWithShadow(tr, "428", l.motdX + 46, l.motdY + 11, Theme428.TEXT_PRIMARY);
        String subLine = (cachedState.activeTime != null && !cachedState.activeTime.isEmpty())
            ? cachedState.activeTime
            : ("Mantén [" + ScreenKeybinds.quickDockKeyName() + "]");
        c.drawText(tr, subLine, l.motdX + 46, l.motdY + 24, Theme428.TEXT_SECONDARY, false);

        int pillW = 34;
        int pillGap = 4;
        int pillsStartX = l.motdX + l.motdW - 10 - (SERVERS.length * pillW + (SERVERS.length - 1) * pillGap);
        int pillY = l.motdY + 13;

        if (interactive && cachedState.isOp) {
            int editX = pillsStartX - 6 - EDIT_BTN_W;
            boolean overEdit = mx >= editX && mx < editX + EDIT_BTN_W && my >= pillY && my < pillY + EDIT_BTN_H;
            Theme428.drawCard(c, editX, pillY, EDIT_BTN_W, EDIT_BTN_H,
                overEdit ? 0xFF2C2C36 : 0xFF17171D,
                overEdit ? Theme428.ACCENT_GOLD : Theme428.BORDER_SUBTLE);
            String editLabel = "Tareas";
            c.drawTextWithShadow(tr, editLabel, editX + (EDIT_BTN_W - tr.getWidth(editLabel)) / 2, pillY + 5,
                overEdit ? Theme428.ACCENT_GOLD : Theme428.TEXT_SECONDARY);
        }

        for (int i = 0; i < SERVERS.length; i++) {
            String srv = SERVERS[i];
            int px = pillsStartX + i * (pillW + pillGap);
            boolean over = interactive && mx >= px && mx < px + pillW && my >= pillY && my < pillY + 18;
            Theme428.drawCard(c, px, pillY, pillW, 18, over ? 0xFF2C2C36 : 0xFF17171D, over ? Theme428.TEXT_PRIMARY : Theme428.BORDER_SUBTLE);
            c.drawTextWithShadow(tr, srv, px + (pillW - tr.getWidth(srv)) / 2, pillY + 5,
                over ? Theme428.TEXT_PRIMARY : Theme428.TEXT_SECONDARY);
        }

        List<String> tasks = cachedState.tasks != null ? cachedState.tasks : List.of();
        if (l.shownTasks > 0) {
            int divY = l.motdY + 42;
            c.fill(l.motdX + 10, divY, l.motdX + l.motdW - 10, divY + 1, Theme428.BORDER_SUBTLE);
            for (int i = 0; i < l.shownTasks; i++) {
                String prefix = "[" + (i + 1) + "] ";
                int ty = divY + 6 + i * 12;
                c.drawText(tr, prefix, l.motdX + 12, ty, Theme428.TEXT_MUTED, false);
                List<OrderedText> wrapped = tr.wrapLines(MotdMarkup.parse(tasks.get(i)), l.motdW - 44);
                if (!wrapped.isEmpty()) {
                    c.drawTextWithShadow(tr, wrapped.get(0), l.motdX + 12 + tr.getWidth(prefix), ty, Theme428.TEXT_PRIMARY);
                }
            }
        }

        if (joinBanner) {
            float progress = Math.max(0f, Math.min(1f, (joinBannerUntilMs - System.currentTimeMillis()) / (float) JOIN_BANNER_DURATION_MS));
            int barW = Math.round((l.motdW - 2) * progress);
            if (barW > 0) {
                c.fill(l.motdX + 1, l.motdY + l.motdH - 2, l.motdX + 1 + barW, l.motdY + l.motdH - 1, Theme428.ACCENT_GOLD);
            }
        }
    }

    private static void renderDockBar(DrawContext c, TextRenderer tr, Layout l, int width, List<DockAction> actions, int mx, int my) {
        c.fill(l.dockX - 2, l.dockY + 2, l.dockX + l.dockBoxW + 2, l.dockY + l.dockBoxH + 3, 0x45000000);
        c.fill(l.dockX, l.dockY, l.dockX + l.dockBoxW, l.dockY + l.dockBoxH, 0xE60D0D10);
        c.drawBorder(l.dockX, l.dockY, l.dockBoxW, l.dockBoxH, Theme428.BORDER_BRIGHT);
        c.fill(l.dockX + 1, l.dockY + 1, l.dockX + l.dockBoxW - 1, l.dockY + 2, Theme428.TOP_HIGHLIGHT);

        if (actions.isEmpty()) {
            c.drawCenteredTextWithShadow(tr, "Sin módulos activos en el servidor.", l.dockX + l.dockBoxW / 2, l.dockY + (l.dockBoxH - 8) / 2, Theme428.TEXT_MUTED);
            return;
        }

        int startX = l.dockX + (l.dockBoxW - l.dockRowW) / 2;
        int tileY = l.dockY + 7;
        for (int i = 0; i < actions.size(); i++) {
            DockAction act = actions.get(i);
            int tx = startX + i * (TILE_W + TILE_GAP);
            boolean over = mx >= tx && mx < tx + TILE_W && my >= tileY && my < tileY + TILE_H;
            int bg = over ? Theme428.CARD_SELECTED : Theme428.CARD_BG;
            int border = over ? Theme428.TEXT_PRIMARY : Theme428.BORDER_SUBTLE;
            Theme428.drawCard(c, tx, tileY, TILE_W, TILE_H, bg, border);
            if (over) {
                c.fill(tx + 1, tileY + 1, tx + TILE_W - 1, tileY + 3, Theme428.TEXT_PRIMARY);
            }
            c.drawItem(act.icon, tx + (TILE_W - 16) / 2, tileY + 6);
            c.drawTextWithShadow(tr, act.label, tx + (TILE_W - tr.getWidth(act.label)) / 2, tileY + 27,
                over ? Theme428.TEXT_PRIMARY : Theme428.TEXT_SECONDARY);
        }
    }

    private static void renderCompactTodoPill(DrawContext c, TextRenderer tr, int x, int y, int w, int h, String label, int mx, int my) {
        List<String> todos = cachedState.todos != null ? cachedState.todos : List.of();
        boolean over = mx >= x && mx < x + w && my >= y && my < y + h;
        c.fill(x - 1, y + 1, x + w + 1, y + h + 2, 0x40000000);
        Theme428.drawCard(c, x, y, w, h, over ? 0xFF262630 : 0xCC121216,
            over ? Theme428.TEXT_PRIMARY : Theme428.BORDER_SUBTLE);
        if (!todos.isEmpty() && MaterialsHudOverlay.todoPinned) {
            c.fill(x + 1, y + 1, x + w - 1, y + 2, Theme428.ACCENT_GOLD);
        }
        c.drawTextWithShadow(tr, label, x + (w - tr.getWidth(label)) / 2, y + 5,
            over ? Theme428.TEXT_PRIMARY : Theme428.TEXT_SECONDARY);
    }

    private static void renderTodoCard(DrawContext c, TextRenderer tr, int x, int y, int w, int h, TodoLayout todoLayout, boolean interactive, int mx, int my) {
        List<String> todos = cachedState.todos != null ? cachedState.todos : List.of();
        boolean pinned = MaterialsHudOverlay.todoPinned;
        c.fill(x - 2, y + 2, x + w + 2, y + h + 3, 0x45000000);
        c.fill(x, y, x + w, y + h, interactive ? 0xE60D0D10 : 0xB80D0D10);
        c.drawBorder(x, y, w, h, interactive ? Theme428.BORDER_BRIGHT : Theme428.BORDER_SUBTLE);
        c.fill(x + 1, y + 1, x + w - 1, y + 2, pinned ? Theme428.ACCENT_GOLD : Theme428.TOP_HIGHLIGHT);

        String header = todos.isEmpty() ? "Notas" : ("Notas (" + todos.size() + ")");
        c.drawTextWithShadow(tr, header, x + 8, y + 7, Theme428.TEXT_PRIMARY);

        if (interactive) {
            int btnY = y + 5;
            int addX = x + w - 22;
            boolean overAdd = mx >= addX && mx < addX + 15 && my >= btnY && my < btnY + 13;
            Theme428.drawCard(c, addX, btnY, 15, 13, overAdd ? 0xFF2C2C36 : 0xFF17171D,
                overAdd ? Theme428.TEXT_PRIMARY : Theme428.BORDER_SUBTLE);
            c.drawTextWithShadow(tr, "+", addX + 5, btnY + 3, overAdd ? Theme428.TEXT_PRIMARY : Theme428.TEXT_SECONDARY);

            int pinX = addX - 18;
            boolean overPin = mx >= pinX && mx < pinX + 15 && my >= btnY && my < btnY + 13;
            Theme428.drawCard(c, pinX, btnY, 15, 13,
                pinned ? 0xFF2A2416 : (overPin ? 0xFF2C2C36 : 0xFF17171D),
                pinned ? Theme428.ACCENT_GOLD : (overPin ? Theme428.TEXT_PRIMARY : Theme428.BORDER_SUBTLE));
            c.drawTextWithShadow(tr, "\u2022", pinX + 5, btnY + 3, pinned ? Theme428.ACCENT_GOLD : Theme428.TEXT_SECONDARY);

            int minX = pinX - 18;
            boolean overMin = mx >= minX && mx < minX + 15 && my >= btnY && my < btnY + 13;
            Theme428.drawCard(c, minX, btnY, 15, 13, overMin ? 0xFF2C2C36 : 0xFF17171D,
                overMin ? Theme428.TEXT_PRIMARY : Theme428.BORDER_SUBTLE);
            c.drawTextWithShadow(tr, "-", minX + 5, btnY + 3, overMin ? Theme428.TEXT_PRIMARY : Theme428.TEXT_SECONDARY);
        }

        int sepY = y + 21;
        c.fill(x + 8, sepY, x + w - 8, sepY + 1, Theme428.BORDER_SUBTLE);

        if (todoLayout.rows.isEmpty()) {
            c.drawText(tr, interactive ? "Sin notas. Pulsa + para añadir." : "Sin notas pendientes.", x + 8, sepY + 5, Theme428.TEXT_MUTED, false);
            return;
        }

        int listTop = sepY + 4;
        int listBottom = y + h - 4;
        int viewH = Math.max(1, listBottom - listTop);
        int maxScroll = Math.max(0, todoLayout.contentHeight - viewH);
        int scroll = 0;
        if (interactive) {
            todoScroll = Math.max(0.0, Math.min(maxScroll, todoScroll));
            scroll = (int) Math.round(todoScroll);
        }

        c.enableScissor(x + 2, listTop, x + w - 2, listBottom);
        for (WrappedTodo row : todoLayout.rows) {
            int ry = listTop + row.yOffset - scroll;
            if (ry + row.height < listTop || ry > listBottom) continue;
            c.drawText(tr, row.prefix, x + 8, ry + 1, Theme428.TEXT_MUTED, false);
            for (int li = 0; li < row.lines.size(); li++) {
                c.drawText(tr, row.lines.get(li), x + 8 + row.prefixW, ry + 1 + li * TODO_LINE_H, Theme428.TEXT_PRIMARY, false);
            }

            if (interactive) {
                int delX = x + w - 22;
                boolean overDel = my >= listTop && my < listBottom && mx >= delX && mx < delX + 12 && my >= ry && my < ry + 12;
                if (overDel) {
                    c.fill(delX, ry, delX + 12, ry + 12, 0x45E55353);
                }
                c.drawText(tr, "\u00D7", delX + 3, ry + 1, overDel ? Theme428.ACCENT_RED : Theme428.TEXT_MUTED, false);
            }
        }
        c.disableScissor();

        if (interactive && maxScroll > 0) {
            int trackX = x + w - 4;
            c.fill(trackX, listTop, trackX + 2, listBottom, Theme428.BORDER_SUBTLE);
            int thumbH = Math.max(12, Math.round(viewH * (viewH / (float) todoLayout.contentHeight)));
            int thumbY = listTop + Math.round((viewH - thumbH) * (scroll / (float) maxScroll));
            c.fill(trackX, thumbY, trackX + 2, thumbY + thumbH, Theme428.TEXT_MUTED);
        }
    }

    private static void renderPinnedTodo(DrawContext c) {
        MinecraftClient client = MinecraftClient.getInstance();
        TextRenderer tr = client.textRenderer;
        int screenW = GuiScale428.hudWidth(client);
        int screenH = GuiScale428.hudHeight(client);
        int todoW = Math.min(230, Math.max(180, screenW / 3));
        TodoLayout layout = measureTodos(tr, cachedState.todos, todoW, false, Math.max(80, screenH - 24));
        renderTodoCard(c, tr, 10, 10, todoW, layout.height, layout, false, -9999, -9999);
    }

    private static boolean inGrace() {
        return !pinned && System.currentTimeMillis() - openedAtMs < INPUT_GRACE_MS;
    }

    public static void handleClick(double mx, double my) {
        if (inGrace()) return;
        if (!isVisible()) return;
        MinecraftClient client = MinecraftClient.getInstance();
        int width = GuiScale428.hudWidth(client);
        int height = GuiScale428.hudHeight(client);

        List<MicroItem> microItems = buildMicroToolbar(client);
        boolean showMotd = cachedState.joinMotd;
        boolean showDock = cachedState.quickDock;
        boolean showTodo = cachedState.todoList;
        if (microItems.isEmpty() && !showMotd && !showDock && !showTodo) return;

        List<DockAction> actions = showDock ? buildActions() : List.of();
        Layout l = resolveLayout(client.textRenderer, width, height, microItems, showMotd, showDock, showTodo, 0, actions);

        for (int i = 0; i < l.pins.size(); i++) {
            int[] p = pinPos(l, i);
            if (mx >= p[0] && mx < p[0] + DIM_TILE_W && my >= p[1] && my < p[1] + DIM_TILE_H) {
                if (client.player != null && (client.player.isCreative() || client.player.isSpectator()) && client.player.networkHandler != null) {
                    client.player.networkHandler.sendChatCommand("waypoints tp " + l.pins.get(i).name);
                    closeAfterAction(client, true);
                }
                return;
            }
        }

        if (!microItems.isEmpty()) {
            String currentDim = client.player.getWorld().getRegistryKey().getValue().toString();
            int by = l.dimY;
            for (MicroItem item : microItems) {
                if (item.separator) continue;
                int bx = l.dimX + item.xOffset;
                if (mx >= bx && mx < bx + item.width && my >= by && my < by + DIM_TILE_H) {
                    if (client.player.networkHandler == null) return;
                    if (item.action != null && item.action.startsWith("srv:")) {
                        client.player.networkHandler.sendChatCommand("server " + item.action.substring(4));
                        closeAfterAction(client, true);
                    } else if ("cs".equals(item.action)) {
                        client.player.networkHandler.sendChatCommand("cs");
                        closeAfterAction(client, true);
                    } else if (item.action != null && item.action.startsWith("cb:")) {
                        String nextMode = item.action.substring(3);
                        cachedState.carefulBreakMode = nextMode;
                        client.player.networkHandler.sendChatCommand("carefulbreak " + nextMode);
                    } else if (item.action != null && item.action.startsWith("dim:")) {
                        if (item.worldId == null || !item.worldId.equals(currentDim)) {
                            client.player.networkHandler.sendChatCommand(item.action.substring(4));
                            closeAfterAction(client, true);
                        }
                    }
                    return;
                }
            }
        }

        if (showMotd) {
            int pillW = 34;
            int pillGap = 4;
            int pillsStartX = l.motdX + l.motdW - 10 - (SERVERS.length * pillW + (SERVERS.length - 1) * pillGap);
            int pillY = l.motdY + 13;

            if (cachedState.isOp) {
                int editX = pillsStartX - 6 - EDIT_BTN_W;
                if (mx >= editX && mx < editX + EDIT_BTN_W && my >= pillY && my < pillY + EDIT_BTN_H) {
                    closeAfterAction(client, false);
                    client.setScreen(new MotdTasksScreen(null, cachedTasks(), cachedState.isOp));
                    return;
                }
            }

            for (int i = 0; i < SERVERS.length; i++) {
                int px = pillsStartX + i * (pillW + pillGap);
                if (mx >= px && mx < px + pillW && my >= pillY && my < pillY + 18) {
                    if (client.player != null && client.player.networkHandler != null) {
                        client.player.networkHandler.sendChatCommand("server " + SERVERS[i]);
                    }
                    closeAfterAction(client, true);
                    return;
                }
            }
        }

        if (showDock && !actions.isEmpty()) {
            int startX = l.dockX + (l.dockBoxW - l.dockRowW) / 2;
            int tileY = l.dockY + 7;
            for (int i = 0; i < actions.size(); i++) {
                int tx = startX + i * (TILE_W + TILE_GAP);
                if (mx >= tx && mx < tx + TILE_W && my >= tileY && my < tileY + TILE_H) {
                    RegistryScreen.openNext = "registry".equals(actions.get(i).screenId);
                    ClientPlayNetworking.send(new ScreenOpenRequestPayload(actions.get(i).screenId));
                    closeAfterAction(client, false);
                    return;
                }
            }
        }

        if (showTodo) {
            if (l.todoCompact) {
                if (mx >= l.todoX && mx < l.todoX + l.todoW && my >= l.todoY && my < l.todoY + l.todoH) {
                    if (cachedState.todos == null || cachedState.todos.isEmpty()) {
                        closeAfterAction(client, false);
                        client.setScreen(new TodoQuickInputScreen());
                    } else {
                        MaterialsHudOverlay.todoCollapsed = false;
                        MaterialsHudOverlay.save();
                    }
                    return;
                }
            } else {
                int btnY = l.todoY + 5;
                int addX = l.todoX + l.todoW - 22;
                if (mx >= addX && mx < addX + 15 && my >= btnY && my < btnY + 13) {
                    closeAfterAction(client, false);
                    client.setScreen(new TodoQuickInputScreen());
                    return;
                }
                int pinX = addX - 18;
                if (mx >= pinX && mx < pinX + 15 && my >= btnY && my < btnY + 13) {
                    MaterialsHudOverlay.todoPinned = !MaterialsHudOverlay.todoPinned;
                    MaterialsHudOverlay.save();
                    return;
                }
                int minX = pinX - 18;
                if (mx >= minX && mx < minX + 15 && my >= btnY && my < btnY + 13) {
                    MaterialsHudOverlay.todoCollapsed = true;
                    MaterialsHudOverlay.save();
                    return;
                }
                int listTop = l.todoY + 25;
                int listBottom = l.todoY + l.todoH - 4;
                int viewH = Math.max(1, listBottom - listTop);
                int maxScroll = Math.max(0, l.todoLayout.contentHeight - viewH);
                int scroll = (int) Math.round(Math.max(0.0, Math.min(maxScroll, todoScroll)));
                int delX = l.todoX + l.todoW - 22;
                if (my >= listTop && my < listBottom) {
                    for (WrappedTodo row : l.todoLayout.rows) {
                        int ry = listTop + row.yOffset - scroll;
                        if (mx >= delX && mx < delX + 12 && my >= ry && my < ry + 12) {
                            ClientPlayNetworking.send(new TodoActionPayload("delete", row.index, ""));
                            return;
                        }
                    }
                }
            }
        }
    }

    public static void handleScroll(double mx, double my, double vertical) {
        if (!isVisible() || !cachedState.todoList) return;
        MinecraftClient client = MinecraftClient.getInstance();
        int width = GuiScale428.hudWidth(client);
        int height = GuiScale428.hudHeight(client);
        List<MicroItem> microItems = buildMicroToolbar(client);
        List<DockAction> actions = cachedState.quickDock ? buildActions() : List.of();
        Layout l = resolveLayout(client.textRenderer, width, height, microItems, cachedState.joinMotd, cachedState.quickDock, true, 0, actions);
        if (l.todoCompact) return;
        if (mx < l.todoX || mx >= l.todoX + l.todoW || my < l.todoY || my >= l.todoY + l.todoH) return;

        int listTop = l.todoY + 25;
        int listBottom = l.todoY + l.todoH - 4;
        int viewH = Math.max(1, listBottom - listTop);
        int maxScroll = Math.max(0, l.todoLayout.contentHeight - viewH);
        todoScroll = Math.max(0.0, Math.min(maxScroll, todoScroll - vertical * 16.0));
    }

    /** Último estado del dock recibido del servidor (lo usa también el menú a pantalla completa). */
    public static DockState state() {
        return cachedState;
    }

    public static List<String> cachedTasks() {
        return cachedState.tasks != null ? cachedState.tasks : List.of();
    }

    /** True si el dock tiene algo que mostrar en este servidor. */
    public static boolean canOpen(MinecraftClient client) {
        return client.player != null && client.getNetworkHandler() != null && anySectionEnabled(client);
    }

    public static boolean isPinned() {
        return pinned && visible;
    }

    /** Abre el dock fijado (sin mantener Tab), cerrando la pantalla actual. */
    public static void openPinned(MinecraftClient client) {
        if (!canOpen(client)) return;
        client.setScreen(null);
        pinned = true;
        visible = true;
        openAnim = 0f;
        joinBannerUntilMs = 0L;
        suppressUntilRelease = false;
        ClientPlayNetworking.send(new ScreenOpenRequestPayload("dock"));
        client.mouse.unlockCursor();
    }

    public static void closePinned(MinecraftClient client) {
        closeAfterAction(client, true);
    }

    public static boolean ignoringHeldKey() {
        return ignoreHeldKey;
    }

    public static void releaseHeldKey() {
        ignoreHeldKey = false;
    }

    private static void closeAfterAction(MinecraftClient client, boolean relockCursor) {
        if (!pinned) ignoreHeldKey = true;
        pinned = false;
        visible = false;
        suppressUntilRelease = true;
        openAnim = 0f;
        if (relockCursor && client.currentScreen == null) {
            client.mouse.lockCursor();
        }
    }

    private record DockAction(String label, String screenId, ItemStack icon) {}

    private record DimButton(String label, String worldId, String command, Identifier texture, int accent) {}

    private record MicroItem(boolean separator, int xOffset, int width, String action, String worldId, Identifier texture, ItemStack icon, int accent, boolean active) {}

    private record WrappedTodo(int index, String prefix, int prefixW, List<OrderedText> lines, int yOffset, int height) {}

    private record TodoLayout(List<WrappedTodo> rows, int contentHeight, int height) {
        static final TodoLayout EMPTY = new TodoLayout(List.of(), 0, 0);
    }

    private record Layout(
        int dimX, int dimY,
        int motdX, int motdY, int motdW, int motdH,
        int dockX, int dockY, int dockBoxW, int dockBoxH, int dockRowW,
        int todoX, int todoY, int todoW, int todoH,
        int shownTasks, boolean todoCompact, String compactTodoLabel, TodoLayout todoLayout,
        List<WaypointInfo> pins, int pinRight, int pinBaseY, int pinCols
    ) {}
}
