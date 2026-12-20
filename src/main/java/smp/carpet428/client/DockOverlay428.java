package smp.carpet428.client;

import smp.carpet428.network.ScreenOpenNetworking.WaypointInfo;

import com.google.gson.Gson;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.network.chat.Component;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.Nullable;
import smp.carpet428.Carpet428;
import smp.carpet428.client.ui.Theme428;
import smp.carpet428.motd.MotdMarkup;
import smp.carpet428.network.ScreenOpenNetworking.DockState;
import smp.carpet428.network.ScreenOpenRequestPayload;
import smp.carpet428.network.TodoActionPayload;

/**
 * Dock de Tab, modular: a la izquierda tareas del MOTD y notas personales; en el centro cabecera
 * (logo y tiempo activo), rejilla numerada con los apartados del menú y fila rápida (dimensiones, /cs,
 * rotura cuidadosa y servidores); a la derecha los waypoints fijados. Cada pieza se puede ocultar
 * desde el menú 428 ({@link DockConfig428}) y el dock se recoloca con lo que quede.
 */
public final class DockOverlay428 {
    private static final Gson GSON = new Gson();
    private static final Identifier LOGO_TEX = Carpet428.id("textures/gui/carpet428_logo.png");
    private static final String[] SERVERS = {"SMP", "CMP", "MMP"};
    private static final long JOIN_BANNER_DURATION_MS = 5_000L;

    private static final int PAD = 8;
    private static final int GAP = 4;
    private static final int SEP = 9;
    private static final int COLS = 4;
    private static final int TILE_W = 62;
    private static final int TILE_H = 34;
    private static final int GRID_W = COLS * TILE_W + (COLS - 1) * GAP;
    private static final int SIDE_W = 150;
    private static final int CARD_GAP = 8;
    private static final int HEADER_H = 22;
    private static final int WP_W = 120;
    private static final int WP_ROW_H = 18;
    /** Con muchos waypoints la lista pasa a rejilla de iconos de este tamaño. */
    private static final int WP_CELL = 20;
    private static final int SERVER_PILL_W = 28;
    /** Ancho mínimo de la tarjeta principal (logo, «428» y el tiempo activo). */
    private static final int MAIN_MIN_INNER = 150;
    private static final int SMALL_BTN = 12;
    private static final int SIDE_MAX_H = 220;
    private static final int TITLE_H = 13;
    private static final int LINE_H = 10;

    private static final int DIM_TILE_W = 16;
    private static final int DIM_TILE_H = 16;
    private static final int DIM_TILE_GAP = 3;
    private static final int MICRO_SEP_W = 7;
    private static final int TODO_MAX_H = 220;
    private static final int TODO_LINE_H = 10;
    private static final int TODO_ITEM_GAP = 4;

    private static final int RED = 0xFFE55353;
    private static final int OP_VIOLET = 0xFFB48CFF;
    private static final int OP_BORDER = 0xFF4B3A73;

    /** Se crean al primer uso: un ItemStack en un campo estático revienta si la clase carga antes que los registros. */
    private static ItemStack csIcon, cbIcon;
    /** Personaje con contorno blanco, como el efecto de brillo. */
    private static final Identifier HERE_TEX = Carpet428.id("textures/gui/here.png");
    private static final DimButton[] DIMENSIONS = {
        new DimButton("Overworld", "minecraft:overworld", "overworld", Carpet428.id("textures/gui/dim_overworld.png"), Theme428.TEXT_PRIMARY),
        new DimButton("Nether", "minecraft:the_nether", "nether", Carpet428.id("textures/gui/dim_nether.png"), 0xFFD452FF),
        new DimButton("End", "minecraft:the_end", "end", Carpet428.id("textures/gui/dim_end.png"), 0xFFE3E59C)
    };

    private static final Identifier PUSHPIN_TEX = Carpet428.id("textures/gui/pushpin.png");

    /** Chincheta de 12×12 en línea blanca, teñida con {@code color} como un glifo (botón «fijar en el dock» de Waypoints). */
    static void drawPin(GuiGraphicsExtractor c, int x, int y, int color) {
        c.blit(GuiPipeline.TEXTURED, PUSHPIN_TEX, x, y, 0f, 0f, 12, 12, 12, 12, color);
    }

    private static ItemStack csIcon() {
        if (csIcon == null) csIcon = new ItemStack(Items.ENDER_EYE);
        return csIcon;
    }

    private static ItemStack cbIcon() {
        if (cbIcon == null) cbIcon = new ItemStack(Items.DIAMOND_PICKAXE);
        return cbIcon;
    }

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
    private static double wpScroll;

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
            if (!anySectionEnabled(Minecraft.getInstance()) && visible) {
                visible = false;
                openAnim = 0f;
                Minecraft client = Minecraft.getInstance();
                if (client.gui.screen() == null) client.mouseHandler.grabMouse();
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

    public static void onWorldChange(Minecraft client) {
        clearState();
        if (client != null && client.player != null && client.getConnection() != null
            && ClientPlayNetworking.canSend(ScreenOpenRequestPayload.ID)) {
            ClientPlayNetworking.send(new ScreenOpenRequestPayload("dock"));
        }
    }

    private static boolean canShowCamera(Minecraft client) {
        return client != null
            && client.player != null
            && cachedState.cameraMode != null
            && !"off".equals(cachedState.cameraMode);
    }

    private static boolean canShowCarefulBreak(Minecraft client) {
        return client != null && client.player != null && cachedState.carefulBreak;
    }

    private static boolean canShowHere(Minecraft client) {
        return client != null && client.player != null && cachedState.here && !client.player.isSpectator();
    }

    private static boolean canShowDimensions(Minecraft client) {
        return cachedState.dimension
            && client != null
            && client.player != null
            && (client.player.isCreative() || client.player.isSpectator());
    }

    private static boolean anySectionEnabled(Minecraft client) {
        return cachedState.joinMotd
            || cachedState.quickDock
            || cachedState.todoList
            || canShowCamera(client)
            || canShowCarefulBreak(client)
            || canShowHere(client)
            || canShowDimensions(client);
    }

    /** True ONLY while Tab is held and cursor is unlocked for interactive clicks. */
    public static boolean isVisible() {
        Minecraft client = Minecraft.getInstance();
        return visible
            && anySectionEnabled(client)
            && client.gui.screen() == null
            && client.player != null;
    }

    private static boolean isJoinBannerVisible() {
        Minecraft client = Minecraft.getInstance();
        return !visible
            && cachedState.joinMotd
            && System.currentTimeMillis() < joinBannerUntilMs
            && client.gui.screen() == null
            && client.player != null;
    }

    private static boolean isPinnedTodoVisible() {
        Minecraft client = Minecraft.getInstance();
        return !visible
            && MaterialsHudOverlay.todoPinned
            && cachedState.todoList
            && cachedState.todos != null
            && !cachedState.todos.isEmpty()
            && client.gui.screen() == null
            && client.player != null;
    }

    public static void tick(Minecraft client, boolean keyHeld) {
        if (client.player == null || client.getConnection() == null) {
            visible = false;
            suppressUntilRelease = false;
            joinBannerUntilMs = 0L;
            return;
        }
        if (client.gui.screen() != null || !anySectionEnabled(client)) {
            pinned = false;
            if (visible) {
                visible = false;
                openAnim = 0f;
                if (client.gui.screen() == null) client.mouseHandler.grabMouse();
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
                client.mouseHandler.grabMouse();
            }
            return;
        }
        if (!suppressUntilRelease && !visible) {
            openedAtMs = System.currentTimeMillis();
            visible = true;
            openAnim = 0f;
            joinBannerUntilMs = 0L;
            ClientPlayNetworking.send(new ScreenOpenRequestPayload("dock"));
            client.mouseHandler.releaseMouse();
        }
    }

    // ------------------------------------------------------------------ contenido

    /** Apartados que este jugador puede tener en el dock (sin filtrar por su config ni numerar). */
    static List<Tile> availableTiles() {
        DockState s = cachedState;
        List<Tile> out = new ArrayList<>();
        out.add(new Tile("Menú 428", "menu", new ItemStack(Items.NETHER_STAR), null, 0, null));
        addTile(out, s, s.guide, "commandGuide", "Guías", "guide", Items.BOOKSHELF, 0);
        addTile(out, s, s.exploration, "explorationManager", "Mapa", "exploration", Items.FILLED_MAP, 0);
        addTile(out, s, s.waypoints, "commandWaypoints", "Waypoints", "waypoints", Items.LODESTONE, 0);
        addTile(out, s, s.finder, "commandFinder", "Buscar", "finder", Items.SPYGLASS, 0);
        addTile(out, s, s.stats, "commandStats", "Stats", "stats", Items.WRITABLE_BOOK, 0);
        addTile(out, s, s.projects, "commandProjects", "Proyectos", "projects", Items.SHULKER_BOX, 1);
        addTile(out, s, s.perimeters, "commandPerimeters", "Perímetros", "perimeters", Items.TNT, 1);
        addTile(out, s, s.actions, "commandActions", "Acciones", "actions", Items.COMPARATOR, 1);
        if (Menu428Screen.tableroReady(s) || s.isOp) addTile(out, s, s.tablero, "tablero", "Tablero", "tablero", Items.ITEM_FRAME, 1);
        if (s.isOp) {
            addTile(out, s, s.viewInv, "commandViewInventory", "Inventarios", "inventories", Items.ENDER_CHEST, 2);
            addTile(out, s, s.stats, "commandStats", "Registro", "registry", Items.NAME_TAG, 2);
            out.add(new Tile("Rules", "rules", new ItemStack(Items.COMMAND_BLOCK), null, 2, null));
        }
        return out;
    }

    /** Los mismos apartados y en el mismo orden que el menú 428, menos los que el jugador ocultó. Un OP ve también los de regla apagada. */
    private static List<Tile> buildTiles() {
        List<Tile> out = new ArrayList<>();
        for (Tile t : availableTiles()) if (DockConfig428.shows("tile:" + t.id)) out.add(t);
        // Teclas: 1-9 para los nueve primeros y 0 para el último si hay diez o más.
        List<Tile> keyed = new ArrayList<>(out.size());
        for (int i = 0; i < out.size(); i++) {
            Tile t = out.get(i);
            String key = i < 9 ? String.valueOf(i + 1) : (i == out.size() - 1 ? "0" : null);
            keyed.add(new Tile(t.label, t.id, t.icon, t.rule, t.group, key));
        }
        return keyed;
    }

    private static void addTile(List<Tile> out, DockState s, boolean on, String rule, String label, String id, Item icon, int group) {
        if (on) out.add(new Tile(label, id, new ItemStack(icon), null, group, null));
        else if (s.isOp) out.add(new Tile(label, id, new ItemStack(icon), rule, group, null));
    }

    private static List<MicroItem> buildMicroToolbar(Minecraft client) {
        boolean showCs = canShowCamera(client) && DockConfig428.shows("cs");
        boolean showCb = canShowCarefulBreak(client) && DockConfig428.shows("cb");
        boolean showHere = canShowHere(client) && DockConfig428.shows("here");
        boolean showDim = canShowDimensions(client) && DockConfig428.shows("dims");
        List<MicroItem> items = new ArrayList<>();
        int cursor = 0;

        if (showDim && client.player != null) {
            String currentDim = client.player.level().dimension().identifier().toString();
            for (int i = 0; i < DIMENSIONS.length; i++) {
                DimButton dim = DIMENSIONS[i];
                if (i > 0) cursor += DIM_TILE_GAP;
                boolean current = dim.worldId.equals(currentDim);
                items.add(new MicroItem(false, cursor, DIM_TILE_W, "dim:" + dim.command, dim.worldId, dim.texture, ItemStack.EMPTY, dim.accent, current, dim.label));
                cursor += DIM_TILE_W;
            }
        }

        if (showCs) {
            if (!items.isEmpty()) {
                items.add(new MicroItem(true, cursor, MICRO_SEP_W, null, null, null, ItemStack.EMPTY, 0, false, null));
                cursor += MICRO_SEP_W;
            }
            boolean active = client.player != null && client.player.isSpectator();
            items.add(new MicroItem(false, cursor, DIM_TILE_W, "cs", null, null, csIcon(), 0xFF3FD8FF, active, "Cámara (/cs)"));
            cursor += DIM_TILE_W;
        }

        if (showCb) {
            if (!items.isEmpty()) {
                if (showCs) cursor += DIM_TILE_GAP;
                else {
                    items.add(new MicroItem(true, cursor, MICRO_SEP_W, null, null, null, ItemStack.EMPTY, 0, false, null));
                    cursor += MICRO_SEP_W;
                }
            }
            String mode = cachedState.carefulBreakMode == null ? "off" : cachedState.carefulBreakMode;
            int accent = switch (mode) {
                case "sneak" -> Theme428.BRAND_LIGHT;
                case "always" -> Theme428.BRAND;
                default -> 0;
            };
            boolean active = !"off".equals(mode);
            String nextMode = switch (mode) {
                case "off" -> "sneak";
                case "sneak" -> "always";
                default -> "off";
            };
            String modeName = switch (mode) {
                case "sneak" -> "al agacharse";
                case "always" -> "siempre";
                default -> "apagada";
            };
            items.add(new MicroItem(false, cursor, DIM_TILE_W, "cb:" + nextMode, null, null, cbIcon(), accent, active,
                "Rotura cuidadosa: " + modeName));
            cursor += DIM_TILE_W;
        }

        // Al lado de Rotura cuidadosa (y de la cámara); separador solo si va justo tras las dimensiones.
        if (showHere) {
            if (!items.isEmpty()) {
                if (showCs || showCb) cursor += DIM_TILE_GAP;
                else {
                    items.add(new MicroItem(true, cursor, MICRO_SEP_W, null, null, null, ItemStack.EMPTY, 0, false, null));
                    cursor += MICRO_SEP_W;
                }
            }
            boolean active = client.player != null && client.player.hasEffect(MobEffects.GLOWING);
            items.add(new MicroItem(false, cursor, DIM_TILE_W, "here", null, HERE_TEX, ItemStack.EMPTY, 0xFFFFFFFF, active,
                "Brillar 20 s (/here)"));
            cursor += DIM_TILE_W;
        }
        return items;
    }

    private static int microToolbarWidth(List<MicroItem> items) {
        if (items.isEmpty()) return 0;
        MicroItem last = items.get(items.size() - 1);
        return last.xOffset + last.width;
    }

    // ------------------------------------------------------------------ maquetación

    /** Todo lo que hay que dibujar y dónde; lo comparten render, clics y rueda. */
    private static final class Frame {
        boolean main;
        int mainX, mainY, mainW, mainH;
        boolean header;
        boolean servers;
        List<Tile> tiles = List.of();
        List<MicroItem> micro = List.of();
        int quickX, quickY;
        List<WaypointInfo> pins = List.of();
        final List<Integer> mainSeps = new ArrayList<>();

        boolean wp;
        /** true: rejilla de iconos; false: lista con nombre y distancia. */
        boolean wpGrid;
        int wpX, wpY, wpH;
        int wpListTop, wpListBottom, wpContentH;

        boolean side;
        int sideX, sideY, sideH;
        boolean showTasks;
        int tasksTitleY;
        final List<TaskRow> taskRows = new ArrayList<>();
        int sideSepY = -1;
        boolean showNotes;
        int notesTitleY;
        int listTop, listBottom, notesContentH;
        final List<NoteRow> noteRows = new ArrayList<>();

        final List<Btn> btns = new ArrayList<>();
    }

    private static Frame build(Minecraft client, boolean interactive, int slide) {
        Font tr = client.font;
        int width = GuiScale428.hudWidth(client);
        int height = GuiScale428.hudHeight(client);
        DockState s = cachedState;
        Frame f = new Frame();

        // Lo que el jugador eligió ver (config del dock); el aviso al entrar no se filtra.
        f.header = interactive ? s.joinMotd && DockConfig428.shows("header") : true;
        f.tiles = interactive && s.quickDock ? buildTiles() : List.of();
        f.micro = interactive ? buildMicroToolbar(client) : List.of();
        f.servers = interactive && DockConfig428.shows("servers");
        f.pins = interactive && DockConfig428.shows("waypoints") ? WaypointDock.resolve(s) : List.of();
        boolean grid = !f.tiles.isEmpty();
        boolean quick = !f.micro.isEmpty() || f.servers;
        f.wp = !f.pins.isEmpty();

        // Tarjeta lateral: tareas del MOTD y notas.
        List<String> tasks = s.tasks != null ? s.tasks : List.of();
        f.showTasks = s.joinMotd && (!tasks.isEmpty() || (interactive && s.isOp)) && (!interactive || DockConfig428.shows("tasks"));
        f.showNotes = interactive && s.todoList && DockConfig428.shows("notes");
        f.side = f.showTasks || f.showNotes;
        // Si se ha ocultado todo, al menos el logo y el tiempo: Tab nunca abre un dock vacío.
        if (interactive && !grid && !quick && !f.side && !f.wp) f.header = true;
        f.main = f.header || grid || quick;

        // Rejilla: cada grupo del menú empieza fila.
        // Si Juego no cabe en una fila (p. ej. con Menú 428), Juego y Construcción van seguidos: lo que
        // sobra baja a la fila de Construcción en vez de ensanchar el dock.
        int game = 0;
        for (Tile t : f.tiles) if (t.group == 0) game++;
        boolean mergeNonOp = game > COLS;
        List<List<Integer>> rows = new ArrayList<>();
        int lastGroup = -1;
        int maxCols = 0;
        for (int i = 0; i < f.tiles.size(); i++) {
            Tile t = f.tiles.get(i);
            int g = mergeNonOp && t.group == 1 ? 0 : t.group;
            if (g != lastGroup || rows.get(rows.size() - 1).size() == COLS) {
                rows.add(new ArrayList<>());
                lastGroup = g;
            }
            rows.get(rows.size() - 1).add(i);
            maxCols = Math.max(maxCols, rows.get(rows.size() - 1).size());
        }

        // Ancho de la tarjeta principal: lo que pida su contenido (rejilla, fila rápida o cabecera).
        int microW = microToolbarWidth(f.micro);
        int serversW = f.servers ? SERVERS.length * SERVER_PILL_W + (SERVERS.length - 1) * 3 : 0;
        int quickW = microW + serversW + (microW > 0 && serversW > 0 ? 12 : 0);
        int inner = Math.max(grid ? maxCols * TILE_W + (maxCols - 1) * GAP : 0, quickW);
        if (f.header) inner = Math.max(inner, interactive ? MAIN_MIN_INNER : GRID_W);
        f.mainW = inner + 2 * PAD;

        int blocks = 0;
        int mainH = 2 * PAD;
        if (f.header) { mainH += HEADER_H; blocks++; }
        if (grid) { mainH += rows.size() * TILE_H + (rows.size() - 1) * GAP; blocks++; }
        if (quick) { mainH += DIM_TILE_H; blocks++; }
        mainH += Math.max(0, blocks - 1) * SEP;
        f.mainH = f.main ? mainH : 0;

        int innerW = SIDE_W - 2 * PAD;
        int tasksBodyH = 0;
        List<TaskRow> taskRows = new ArrayList<>();
        if (f.showTasks) {
            int shown = Math.min(3, tasks.size());
            for (int i = 0; i < shown; i++) {
                String prefix = (i + 1) + ".";
                int prefixW = tr.width(prefix) + 4;
                List<FormattedCharSequence> lines = tr.split(MotdMarkup.parse(tasks.get(i)), innerW - prefixW);
                if (lines.size() > 2) lines = lines.subList(0, 2);
                if (lines.isEmpty()) lines = List.of(FormattedCharSequence.EMPTY);
                taskRows.add(new TaskRow(prefix, prefixW, lines, tasksBodyH));
                tasksBodyH += lines.size() * LINE_H + 3;
            }
            if (shown == 0) tasksBodyH = LINE_H + 2;
        }
        List<NoteRow> noteRows = new ArrayList<>();
        int notesContentH = 0;
        if (f.showNotes) {
            List<String> todos = todos();
            for (int i = 0; i < todos.size(); i++) {
                List<FormattedCharSequence> lines = tr.split(Component.literal(todos.get(i)), innerW - 8 - SMALL_BTN);
                if (lines.isEmpty()) lines = List.of(FormattedCharSequence.EMPTY);
                int rowH = Math.max(SMALL_BTN, lines.size() * LINE_H) + 3;
                noteRows.add(new NoteRow(i, lines, notesContentH, rowH));
                notesContentH += rowH;
            }
            if (todos.isEmpty()) notesContentH = LINE_H + 2;
        }
        int maxCardH = Math.max(60, height - 64);
        int sideContentH = 2 * PAD
            + (f.showTasks ? TITLE_H + tasksBodyH : 0)
            + (f.showTasks && f.showNotes ? SEP : 0)
            + (f.showNotes ? TITLE_H + notesContentH : 0);
        // Igual de alta que la principal; solo crece si hay más texto. En el aviso al entrar no cuenta el
        // hueco que deja la última tarea por debajo (3 de separación y 1 de interlineado), que cae en el relleno.
        int sideNeed = interactive ? sideContentH : sideContentH - 4;
        int sideH = f.side ? Math.max(f.mainH, Math.min(sideNeed, Math.max(f.mainH, SIDE_MAX_H))) : 0;
        sideH = Math.min(sideH, maxCardH);

        // Waypoints fijados: lista si caben sin desplazar; si no, rejilla de iconos.
        int wpMaxH = Math.min(Math.max(f.mainH, SIDE_MAX_H), maxCardH);
        f.wpGrid = f.wp && 2 * PAD + TITLE_H + f.pins.size() * WP_ROW_H > wpMaxH;
        f.wpContentH = f.wpGrid ? wpGridRows(f.pins.size()) * WP_CELL : f.pins.size() * WP_ROW_H;
        int wpH = f.wp ? Math.max(f.mainH, Math.min(2 * PAD + TITLE_H + f.wpContentH, wpMaxH)) : 0;
        wpH = Math.min(wpH, maxCardH);

        // Posiciones, alineadas por abajo. Con waypoints, la tarjeta principal se centra sobre la hotbar,
        // las notas a su izquierda y los waypoints a su derecha; si no cabe así, el grupo entero se centra,
        // y si tampoco cabe en una fila, las notas suben encima.
        // Por encima de la hotbar, la vida y la armadura de Minecraft, que van a su propia escala de interfaz.
        int bottom = height - hudReserve(client) + slide;
        int mainW = f.main ? f.mainW : 0;
        int rowW = mainW + (f.wp ? WP_W : 0) + (f.main && f.wp ? CARD_GAP : 0);
        int total = (f.side ? SIDE_W : 0) + rowW + (f.side && rowW > 0 ? CARD_GAP : 0);
        int margin = 8;
        boolean stacked = f.side && rowW > 0 && total > width - 2 * margin;
        int rowX;
        if (f.main && f.wp) {
            int centered = (width - mainW) / 2;
            int leftNeed = stacked || !f.side ? 0 : SIDE_W + CARD_GAP;
            boolean fits = centered - leftNeed >= margin && centered + mainW + CARD_GAP + WP_W <= width - margin;
            rowX = fits ? centered : -1;
        } else {
            rowX = -1;
        }
        if (stacked) {
            if (rowX < 0) rowX = (width - rowW) / 2;
            f.sideX = Math.max(margin, Math.min(width - margin - SIDE_W, rowX + (mainW - SIDE_W) / 2));
            int rowTop = bottom - Math.max(f.mainH, wpH);
            f.sideY = Math.max(8, rowTop - CARD_GAP - sideH);
            sideH = Math.min(sideH, rowTop - CARD_GAP - f.sideY);
        } else {
            if (rowX < 0) rowX = (width - total) / 2 + (f.side ? SIDE_W + CARD_GAP : 0);
            f.sideX = rowX - (f.side && rowW > 0 ? SIDE_W + CARD_GAP : 0);
            if (rowW == 0) f.sideX = (width - SIDE_W) / 2;
            f.sideY = bottom - sideH;
        }
        f.mainX = rowX;
        f.mainY = bottom - f.mainH;
        f.wpX = rowX + (f.main ? mainW + CARD_GAP : 0);
        f.wpY = bottom - wpH;
        f.wpH = wpH;
        f.sideH = sideH;

        // Botones de la tarjeta principal.
        if (f.main) {
            int x = f.mainX + PAD;
            int cy = f.mainY + PAD;
            boolean first = true;
            if (f.header) {
                cy += HEADER_H;
                first = false;
            }
            if (grid) {
                if (!first) { f.mainSeps.add(cy + 4); cy += SEP; }
                for (List<Integer> row : rows) {
                    for (int col = 0; col < row.size(); col++) {
                        f.btns.add(new Btn(x + col * (TILE_W + GAP), cy, TILE_W, TILE_H, Kind.TILE, row.get(col)));
                    }
                    cy += TILE_H + GAP;
                }
                cy -= GAP;
                first = false;
            }
            if (quick) {
                if (!first) { f.mainSeps.add(cy + 4); cy += SEP; }
                f.quickX = x;
                f.quickY = cy;
                for (int i = 0; i < f.micro.size(); i++) {
                    MicroItem m = f.micro.get(i);
                    if (!m.separator) f.btns.add(new Btn(x + m.xOffset, cy, m.width, DIM_TILE_H, Kind.MICRO, i));
                }
                // Servidores al final de la fila rápida, pegados a la derecha.
                if (f.servers) {
                    int px = f.mainX + f.mainW - PAD - serversW;
                    for (int i = 0; i < SERVERS.length; i++) {
                        f.btns.add(new Btn(px + i * (SERVER_PILL_W + 3), cy, SERVER_PILL_W, DIM_TILE_H, Kind.SERVER, i));
                    }
                }
            }
        }

        // Waypoints (con desplazamiento si no caben).
        if (f.wp) {
            f.wpListTop = f.wpY + PAD + TITLE_H;
            f.wpListBottom = Math.max(f.wpListTop + 1, f.wpY + f.wpH - PAD + 2);
            int maxScroll = Math.max(0, f.wpContentH - (f.wpListBottom - f.wpListTop));
            wpScroll = Math.max(0.0, Math.min(maxScroll, wpScroll));
            int scroll = (int) Math.round(wpScroll);
            for (int i = 0; i < f.pins.size(); i++) {
                int[] r = pinRect(f, i, scroll);
                if (r[1] < f.wpListTop || r[1] + r[3] > f.wpListBottom) continue;
                f.btns.add(new Btn(r[0], r[1], r[2], r[3], Kind.PIN, i));
            }
        }

        // Botones de la tarjeta lateral.
        if (f.side) {
            int right = f.sideX + SIDE_W - PAD;
            int cy = f.sideY + PAD;
            if (f.showTasks) {
                f.tasksTitleY = cy;
                if (interactive && s.isOp) f.btns.add(new Btn(right - SMALL_BTN, cy - 2, SMALL_BTN, SMALL_BTN, Kind.EDIT_TASKS, 0));
                cy += TITLE_H;
                for (TaskRow r : taskRows) f.taskRows.add(new TaskRow(r.prefix, r.prefixW, r.lines, cy + r.y));
                cy += tasksBodyH;
            }
            if (f.showTasks && f.showNotes) {
                f.sideSepY = cy + 4;
                cy += SEP;
            }
            if (f.showNotes) {
                f.notesTitleY = cy;
                f.btns.add(new Btn(right - SMALL_BTN, cy - 2, SMALL_BTN, SMALL_BTN, Kind.NOTE_ADD, 0));
                f.btns.add(new Btn(right - 2 * SMALL_BTN - 3, cy - 2, SMALL_BTN, SMALL_BTN, Kind.NOTE_PIN, 0));
                cy += TITLE_H;
                f.listTop = cy;
                f.listBottom = Math.max(cy + 1, f.sideY + f.sideH - PAD + 2);
                f.notesContentH = notesContentH;
                int maxScroll = Math.max(0, notesContentH - (f.listBottom - f.listTop));
                todoScroll = Math.max(0.0, Math.min(maxScroll, todoScroll));
                int scroll = (int) Math.round(todoScroll);
                for (NoteRow r : noteRows) {
                    int ry = f.listTop + r.y - scroll;
                    f.noteRows.add(new NoteRow(r.index, r.lines, ry, r.h));
                    int delY = ry;
                    if (interactive && delY >= f.listTop && delY + SMALL_BTN <= f.listBottom) {
                        f.btns.add(new Btn(right - SMALL_BTN, delY, SMALL_BTN, SMALL_BTN, Kind.NOTE_DEL, r.index));
                    }
                }
            }
        }
        return f;
    }

    /** Alto que ocupan la hotbar, la vida y la armadura de Minecraft, en unidades de la escala del mod. */
    static int hudReserve(Minecraft client) {
        int vanilla = client.getWindow().getGuiScale(), mod = GuiScale428.modScale(client);
        return Math.max(48, (int) Math.ceil(52.0 * vanilla / mod));
    }

    private static int wpGridCols() {
        return Math.max(1, (WP_W - 2 * PAD + 4) / WP_CELL);
    }

    private static int wpGridRows(int n) {
        return (n + wpGridCols() - 1) / wpGridCols();
    }

    /** Zona del waypoint i (x, y, w, h) en lista o en rejilla, ya desplazada. */
    private static int[] pinRect(Frame f, int i, int scroll) {
        if (!f.wpGrid) return new int[] {f.wpX + 4, f.wpListTop + i * WP_ROW_H - scroll, WP_W - 8, WP_ROW_H - 2};
        int cols = wpGridCols();
        int gridW = cols * WP_CELL;
        int x0 = f.wpX + (WP_W - gridW) / 2;
        return new int[] {x0 + (i % cols) * WP_CELL, f.wpListTop + (i / cols) * WP_CELL - scroll, WP_CELL - 2, WP_CELL - 2};
    }

    // ------------------------------------------------------------------ dibujo

    public static void render(GuiGraphicsExtractor c, float tickDelta) {
        boolean interactive = isVisible();
        boolean joinBanner = !interactive && isJoinBannerVisible();
        if (!interactive && !joinBanner) {
            if (isPinnedTodoVisible()) renderPinnedTodo(c);
            return;
        }

        Minecraft client = Minecraft.getInstance();
        Font tr = client.font;
        int width = GuiScale428.hudWidth(client);
        int height = GuiScale428.hudHeight(client);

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
            if (elapsed < 180L) slideOffset = Math.round((1f - elapsed / 180f) * 12f);
            else if (remaining < 240L) slideOffset = Math.round((1f - remaining / 240f) * 14f);
            else slideOffset = 0;
        }

        Frame f = build(client, interactive, slideOffset);
        if (!f.main && !f.side && !f.wp) return;
        Btn hovered = null;
        for (Btn b : f.btns) if (b.contains(mx, my)) { hovered = b; break; }

        if (f.main) renderMain(c, tr, f, interactive, hovered);
        if (f.side) renderSide(c, tr, f, interactive, hovered);
        if (f.wp) renderWaypoints(c, tr, f, hovered);

        if (joinBanner) {
            float progress = Math.max(0f, Math.min(1f, (joinBannerUntilMs - System.currentTimeMillis()) / (float) JOIN_BANNER_DURATION_MS));
            int bx = f.main ? f.mainX : f.sideX;
            int bw = f.main ? f.mainW : SIDE_W;
            int by = f.main ? f.mainY + f.mainH : f.sideY + f.sideH;
            int barW = Math.round((bw - 2) * progress);
            if (barW > 0) c.fill(bx + 1, by - 2, bx + 1 + barW, by - 1, Theme428.BRAND);
        }

        List<Component> tip = hovered != null ? tooltipFor(client, f, hovered) : null;
        if (tip != null) renderHudTooltip(c, tr, tip, mx, my, width, height);
    }

    private static void drawPanel(GuiGraphicsExtractor c, int x, int y, int w, int h) {
        c.fill(x - 2, y + 2, x + w + 2, y + h + 3, 0x45000000);
        c.fill(x, y, x + w, y + h, 0xE60D0D10);
        c.outline(x, y, w, h, Theme428.BORDER_BRIGHT);
        c.fill(x + 1, y + 1, x + w - 1, y + 2, Theme428.TOP_HIGHLIGHT);
    }

    private static void renderMain(GuiGraphicsExtractor c, Font tr, Frame f, boolean interactive, @Nullable Btn hovered) {
        drawPanel(c, f.mainX, f.mainY, f.mainW, f.mainH);
        int x = f.mainX + PAD;

        if (f.header) {
            int hy = f.mainY + PAD;
            c.blit(GuiPipeline.TEXTURED, LOGO_TEX, x, hy, 0f, 0f, HEADER_H, HEADER_H, HEADER_H, HEADER_H);
            c.text(tr, "428", x + HEADER_H + 7, hy + 1, Theme428.TEXT_PRIMARY);
            String sub = (cachedState.activeTime != null && !cachedState.activeTime.isEmpty())
                ? cachedState.activeTime
                : ("Mantén [" + ScreenKeybinds.quickDockKeyName() + "]");
            int subX = x + HEADER_H + 7;
            int subMax = f.mainX + f.mainW - PAD - subX;
            if (tr.width(sub) > subMax) sub = tr.plainSubstrByWidth(sub, subMax - tr.width("…")) + "…";
            c.text(tr, sub, subX, hy + 14, Theme428.TEXT_SECONDARY, false);
        }
        for (int sy : f.mainSeps) c.fill(x, sy, f.mainX + f.mainW - PAD, sy + 1, Theme428.BORDER_SUBTLE);

        for (int i = 0; i < f.micro.size(); i++) {
            MicroItem m = f.micro.get(i);
            if (m.separator) {
                int bx = f.quickX + m.xOffset;
                c.fill(bx + 3, f.quickY + 2, bx + 4, f.quickY + DIM_TILE_H - 2, Theme428.BORDER_BRIGHT);
            }
        }
        for (Btn b : f.btns) {
            boolean over = b == hovered;
            switch (b.kind) {
                case SERVER -> {
                    c.fill(b.x - 1, b.y + 1, b.x + b.w + 1, b.y + b.h + 2, 0x40000000);
                    Theme428.drawCard(c, b.x, b.y, b.w, b.h, over ? 0xE6282834 : 0xCC121216, over ? Theme428.TEXT_PRIMARY : Theme428.BORDER_SUBTLE);
                    if (over) c.fill(b.x + 1, b.y + 1, b.x + b.w - 1, b.y + 2, Theme428.TEXT_PRIMARY);
                    String srv = SERVERS[b.index];
                    c.text(tr, srv, b.x + (b.w - tr.width(srv)) / 2, b.y + 4, over ? Theme428.TEXT_PRIMARY : Theme428.TEXT_SECONDARY);
                }
                case TILE -> renderTile(c, tr, f.tiles.get(b.index), b, over);
                case MICRO -> renderMicro(c, f.micro.get(b.index), b, over);
                default -> {}
            }
        }
    }

    private static void renderWaypoints(GuiGraphicsExtractor c, Font tr, Frame f, @Nullable Btn hovered) {
        drawPanel(c, f.wpX, f.wpY, WP_W, f.wpH);
        int x = f.wpX + PAD;
        c.text(tr, f.wpGrid ? "WAYPOINTS (" + f.pins.size() + ")" : "WAYPOINTS", x, f.wpY + PAD, Theme428.TEXT_MUTED, false);
        Minecraft client = Minecraft.getInstance();
        boolean canTp = client.player != null && (client.player.isCreative() || client.player.isSpectator());
        String here = client.player != null ? client.player.level().dimension().identifier().toString() : "";
        int hoveredIndex = hovered != null && hovered.kind == Kind.PIN ? hovered.index : -1;
        int scroll = (int) Math.round(wpScroll);

        c.enableScissor(f.wpX + 2, f.wpListTop, f.wpX + WP_W - 2, f.wpListBottom);
        for (int i = 0; i < f.pins.size(); i++) {
            int[] r = pinRect(f, i, scroll);
            int ry = r[1];
            if (ry + r[3] < f.wpListTop || ry > f.wpListBottom) continue;
            WaypointInfo wp = f.pins.get(i);
            boolean over = i == hoveredIndex;
            if (f.wpGrid) {
                // Rejilla: solo el icono; nombre, coordenadas y distancia en el tooltip.
                Theme428.drawCard(c, r[0], ry, r[2], r[3], over ? Theme428.CARD_SELECTED : Theme428.CARD_BG,
                    over ? (canTp ? Theme428.TEXT_PRIMARY : Theme428.BORDER_BRIGHT) : Theme428.BORDER_SUBTLE);
                c.item(WaypointDock.icon(wp), r[0] + (r[2] - 16) / 2, ry + (r[3] - 16) / 2);
                if (!here.equals(wp.dimension)) c.fill(r[0] + r[2] - 4, ry + 2, r[0] + r[2] - 2, ry + 4, Theme428.TEXT_MUTED);
                continue;
            }
            if (over) {
                c.fill(f.wpX + 4, ry, f.wpX + WP_W - 4, ry + WP_ROW_H - 2, canTp ? Theme428.CARD_SELECTED : Theme428.CARD_HOVER);
                if (canTp) c.fill(f.wpX + 4, ry, f.wpX + 5, ry + WP_ROW_H - 2, Theme428.TEXT_PRIMARY);
            }
            c.item(WaypointDock.icon(wp), x - 2, ry);
            String dist = null;
            int arrow = -1;
            if (client.player != null && here.equals(wp.dimension)) {
                double dx = wp.x + 0.5 - client.player.getX();
                double dz = wp.z + 0.5 - client.player.getZ();
                int d = (int) Math.round(Math.sqrt(dx * dx + dz * dz));
                dist = d >= 1000 ? (Math.round(d / 100.0) / 10.0) + "k" : String.valueOf(d);
                if (d >= 2) arrow = WaypointArrow.index(client.player, wp);
            }
            int right = f.wpX + WP_W - PAD - (f.wpContentH > f.wpListBottom - f.wpListTop ? 3 : 0);
            int nameX = x + 17;
            int arrowW = arrow >= 0 ? WaypointArrow.SIZE + 3 : 0;
            int nameMax = right - nameX - (dist != null ? tr.width(dist) + 4 + arrowW : 0);
            String name = wp.name;
            if (tr.width(name) > nameMax) name = tr.plainSubstrByWidth(name, Math.max(0, nameMax - tr.width("…"))) + "…";
            c.text(tr, name, nameX, ry + 4, over ? Theme428.TEXT_PRIMARY : Theme428.TEXT_SECONDARY, false);
            if (dist != null) c.text(tr, dist, right - tr.width(dist), ry + 4, Theme428.TEXT_MUTED, false);
            if (arrow >= 0) WaypointArrow.draw(c, arrow, right - tr.width(dist) - arrowW, ry + 4,
                over ? Theme428.TEXT_PRIMARY : Theme428.TEXT_SECONDARY);
        }
        c.disableScissor();

        int viewH = Math.max(1, f.wpListBottom - f.wpListTop);
        int maxScroll = Math.max(0, f.wpContentH - viewH);
        if (maxScroll > 0) {
            int trackX = f.wpX + WP_W - 4;
            c.fill(trackX, f.wpListTop, trackX + 2, f.wpListBottom, Theme428.BORDER_SUBTLE);
            int thumbH = Math.max(12, Math.round(viewH * (viewH / (float) f.wpContentH)));
            int thumbY = f.wpListTop + Math.round((viewH - thumbH) * ((float) wpScroll / maxScroll));
            c.fill(trackX, thumbY, trackX + 2, thumbY + thumbH, Theme428.TEXT_MUTED);
        }
    }

    private static void renderTile(GuiGraphicsExtractor c, Font tr, Tile t, Btn b, boolean over) {
        boolean op = t.group == 2;
        int border = over ? (op ? OP_VIOLET : Theme428.TEXT_PRIMARY) : (op ? OP_BORDER : Theme428.BORDER_SUBTLE);
        Theme428.drawCard(c, b.x, b.y, b.w, b.h, over ? Theme428.CARD_SELECTED : Theme428.CARD_BG, border);
        if (over) c.fill(b.x + 1, b.y + 1, b.x + b.w - 1, b.y + 2, op ? OP_VIOLET : Theme428.TEXT_PRIMARY);
        if (t.key != null) c.text(tr, t.key, b.x + 4, b.y + 4, op ? OP_VIOLET : Theme428.TEXT_MUTED, false);
        if (t.rule != null) c.fill(b.x + b.w - 6, b.y + 4, b.x + b.w - 3, b.y + 7, Theme428.BRAND);
        c.item(t.icon, b.x + (b.w - 16) / 2, b.y + 4);
        c.text(tr, t.label, b.x + (b.w - tr.width(t.label)) / 2, b.y + 23,
            over ? Theme428.TEXT_PRIMARY : Theme428.TEXT_SECONDARY);
    }

    private static void renderMicro(GuiGraphicsExtractor c, MicroItem item, Btn b, boolean over) {
        c.fill(b.x - 1, b.y + 1, b.x + b.w + 1, b.y + b.h + 2, 0x40000000);
        int bg = item.active ? 0xE61F2029 : (over ? 0xE6282834 : 0xCC121216);
        int border = item.active ? item.accent : (over ? Theme428.TEXT_PRIMARY : Theme428.BORDER_SUBTLE);
        Theme428.drawCard(c, b.x, b.y, b.w, b.h, bg, border);
        if (item.active) c.fill(b.x + 1, b.y + 1, b.x + b.w - 1, b.y + 2, item.accent);
        else if (over) c.fill(b.x + 1, b.y + 1, b.x + b.w - 1, b.y + 2, Theme428.TEXT_PRIMARY);
        if (item.texture != null) {
            c.blit(GuiPipeline.TEXTURED, item.texture, b.x + 2, b.y + 2, 0f, 0f, 12, 12, 12, 12);
        } else if (!item.icon.isEmpty()) {
            drawSmallItem(c, item.icon, b.x + 2, b.y + 2);
        }
    }

    private static void drawSmallItem(GuiGraphicsExtractor c, ItemStack stack, int x, int y) {
        c.pose().pushMatrix();
        c.pose().translate(x, y);
        c.pose().scale(0.75f, 0.75f);
        c.item(stack, 0, 0);
        c.pose().popMatrix();
    }

    private static void renderSmallButton(GuiGraphicsExtractor c, Font tr, Btn b, String glyph, boolean over, boolean on) {
        int bg = on ? Theme428.BRAND_BG : (over ? 0xFF2C2C36 : 0xFF17171D);
        int border = on ? Theme428.BRAND : (over ? Theme428.TEXT_PRIMARY : Theme428.BORDER_SUBTLE);
        Theme428.drawCard(c, b.x, b.y, b.w, b.h, bg, border);
        int color = on ? Theme428.BRAND : (over ? Theme428.TEXT_PRIMARY : Theme428.TEXT_SECONDARY);
        c.text(tr, glyph, b.x + (b.w - tr.width(glyph) + 1) / 2, b.y + 2, color, false);
    }

    private static void renderSide(GuiGraphicsExtractor c, Font tr, Frame f, boolean interactive, @Nullable Btn hovered) {
        drawPanel(c, f.sideX, f.sideY, SIDE_W, f.sideH);
        int x = f.sideX + PAD;
        int right = f.sideX + SIDE_W - PAD;

        if (f.showTasks) {
            c.text(tr, "TAREAS", x, f.tasksTitleY, Theme428.TEXT_MUTED, false);
            if (f.taskRows.isEmpty()) {
                c.text(tr, "Sin tareas.", x, f.tasksTitleY + TITLE_H, Theme428.TEXT_MUTED, false);
            }
            for (TaskRow r : f.taskRows) {
                c.text(tr, r.prefix, x, r.y, Theme428.BRAND, false);
                for (int li = 0; li < r.lines.size(); li++) {
                    c.text(tr, r.lines.get(li), x + r.prefixW, r.y + li * LINE_H, Theme428.TEXT_PRIMARY);
                }
            }
        }
        if (f.sideSepY >= 0) c.fill(x, f.sideSepY, right, f.sideSepY + 1, Theme428.BORDER_SUBTLE);

        if (f.showNotes) {
            List<String> todos = todos();
            String title = todos.isEmpty() ? "MIS NOTAS" : "MIS NOTAS (" + todos.size() + ")";
            c.text(tr, title, x, f.notesTitleY, Theme428.TEXT_MUTED, false);
            if (f.noteRows.isEmpty()) {
                c.text(tr, "Sin notas. Pulsa +.", x, f.listTop, Theme428.TEXT_MUTED, false);
            } else {
                c.enableScissor(f.sideX + 2, f.listTop, f.sideX + SIDE_W - 2, f.listBottom);
                for (NoteRow r : f.noteRows) {
                    if (r.y + r.h < f.listTop || r.y > f.listBottom) continue;
                    c.text(tr, "•", x, r.y + 2, Theme428.TEXT_MUTED, false);
                    for (int li = 0; li < r.lines.size(); li++) {
                        c.text(tr, r.lines.get(li), x + 8, r.y + 2 + li * LINE_H, Theme428.TEXT_PRIMARY, false);
                    }
                }
                c.disableScissor();
                int viewH = Math.max(1, f.listBottom - f.listTop);
                int maxScroll = Math.max(0, f.notesContentH - viewH);
                if (maxScroll > 0) {
                    int trackX = f.sideX + SIDE_W - 4;
                    c.fill(trackX, f.listTop, trackX + 2, f.listBottom, Theme428.BORDER_SUBTLE);
                    int thumbH = Math.max(12, Math.round(viewH * (viewH / (float) f.notesContentH)));
                    int thumbY = f.listTop + Math.round((viewH - thumbH) * ((float) todoScroll / maxScroll));
                    c.fill(trackX, thumbY, trackX + 2, thumbY + thumbH, Theme428.TEXT_MUTED);
                }
            }
        }

        for (Btn b : f.btns) {
            boolean over = b == hovered;
            switch (b.kind) {
                case EDIT_TASKS -> renderSmallButton(c, tr, b, "✎", over, false);
                case NOTE_ADD -> renderSmallButton(c, tr, b, "+", over, false);
                case NOTE_PIN -> renderSmallButton(c, tr, b, "•", over, MaterialsHudOverlay.todoPinned);
                case NOTE_DEL -> {
                    if (over) c.fill(b.x, b.y, b.x + b.w, b.y + b.h, 0x45E55353);
                    c.text(tr, "×", b.x + 3, b.y + 2, over ? RED : Theme428.TEXT_MUTED, false);
                }
                default -> {}
            }
        }
    }

    private static @Nullable List<Component> tooltipFor(Minecraft client, Frame f, Btn b) {
        List<Component> lines = new ArrayList<>();
        switch (b.kind) {
            case PIN -> {
                WaypointInfo wp = f.pins.get(b.index);
                lines.add(Component.literal(wp.name));
                lines.add(Component.literal("§7" + WaypointsScreen.dimName(wp.dimension) + " · " + wp.x + ", " + wp.y + ", " + wp.z));
                if (client.player != null && client.player.level().dimension().identifier().toString().equals(wp.dimension)) {
                    double dx = wp.x + 0.5 - client.player.getX();
                    double dz = wp.z + 0.5 - client.player.getZ();
                    lines.add(Component.literal("§7a " + (int) Math.round(Math.sqrt(dx * dx + dz * dz)) + " bloques"));
                }
                if (client.player != null && (client.player.isCreative() || client.player.isSpectator())) lines.add(Component.literal("§bClic: ir"));
            }
            case TILE -> {
                Tile t = f.tiles.get(b.index);
                if (t.rule == null) return null;
                lines.add(Component.literal(t.label));
                lines.add(Component.literal("§7La regla " + t.rule + " está apagada"));
                lines.add(Component.literal("Clic: activarla y abrir").withColor(Theme428.BRAND));
            }
            case MICRO -> {
                MicroItem m = f.micro.get(b.index);
                if (m.tooltip == null) return null;
                lines.add(Component.literal(m.tooltip));
                if (m.action != null && m.action.startsWith("dim:") && m.active) lines.add(Component.literal("§7Estás aquí"));
            }
            case SERVER -> lines.add(Component.literal("Ir al servidor " + SERVERS[b.index]));
            case EDIT_TASKS -> lines.add(Component.literal("Editar tareas"));
            case NOTE_ADD -> lines.add(Component.literal("Nueva nota"));
            case NOTE_PIN -> lines.add(Component.literal(MaterialsHudOverlay.todoPinned ? "Quitar notas de la pantalla" : "Dejar notas en pantalla"));
            case NOTE_DEL -> lines.add(Component.literal("Borrar nota"));
            default -> { return null; }
        }
        return lines;
    }

    /** El tooltip de vanilla se difiere y en el HUD no llega a dibujarse: lo pintamos a mano. */
    private static void renderHudTooltip(GuiGraphicsExtractor c, Font tr, List<Component> lines, int mx, int my, int width, int height) {
        int w = 0;
        for (Component t : lines) w = Math.max(w, tr.width(t));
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
            c.text(tr, lines.get(i), x + 6, y + 5 + i * 11, i == 0 ? Theme428.TEXT_PRIMARY : Theme428.TEXT_SECONDARY, false);
        }
    }

    // ------------------------------------------------------------------ notas fijadas en pantalla

    private static TodoLayout measureTodos(Font tr, List<String> rawTodos, int w, int maxHeight) {
        List<String> todos = rawTodos != null ? rawTodos : List.of();
        if (todos.isEmpty()) return new TodoLayout(List.of(), 0, 24 + 18);
        List<WrappedTodo> rows = new ArrayList<>();
        int yCursor = 0;
        for (int i = 0; i < todos.size(); i++) {
            String prefix = (i + 1) + ".";
            int prefixW = tr.width(prefix) + 4;
            int maxTextW = Math.max(60, w - 18 - prefixW);
            List<FormattedCharSequence> lines = tr.split(Component.literal(todos.get(i)), maxTextW);
            if (lines.isEmpty()) lines = List.of(FormattedCharSequence.EMPTY);
            int rowH = Math.max(12, lines.size() * TODO_LINE_H) + TODO_ITEM_GAP;
            rows.add(new WrappedTodo(prefix, prefixW, lines, yCursor, rowH));
            yCursor += rowH;
        }
        return new TodoLayout(rows, yCursor, Math.min(maxHeight, 26 + yCursor + 2));
    }

    private static void renderPinnedTodo(GuiGraphicsExtractor c) {
        Minecraft client = Minecraft.getInstance();
        Font tr = client.font;
        int screenW = GuiScale428.hudWidth(client);
        int screenH = GuiScale428.hudHeight(client);
        int w = Math.min(230, Math.max(180, screenW / 3));
        TodoLayout layout = measureTodos(tr, cachedState.todos, w, Math.max(80, Math.min(TODO_MAX_H, screenH - 24)));
        int x = 10;
        int y = 10;
        int h = layout.height;
        c.fill(x - 2, y + 2, x + w + 2, y + h + 3, 0x45000000);
        c.fill(x, y, x + w, y + h, 0xB80D0D10);
        c.outline(x, y, w, h, Theme428.BORDER_SUBTLE);
        c.fill(x + 1, y + 1, x + w - 1, y + 2, Theme428.BRAND);
        List<String> todos = todos();
        c.text(tr, "Notas (" + todos.size() + ")", x + 8, y + 7, Theme428.TEXT_PRIMARY);
        int sepY = y + 21;
        c.fill(x + 8, sepY, x + w - 8, sepY + 1, Theme428.BORDER_SUBTLE);
        int listTop = sepY + 4;
        int listBottom = y + h - 4;
        c.enableScissor(x + 2, listTop, x + w - 2, listBottom);
        for (WrappedTodo row : layout.rows) {
            int ry = listTop + row.yOffset;
            if (ry > listBottom) break;
            c.text(tr, row.prefix, x + 8, ry + 1, Theme428.TEXT_MUTED, false);
            for (int li = 0; li < row.lines.size(); li++) {
                c.text(tr, row.lines.get(li), x + 8 + row.prefixW, ry + 1 + li * TODO_LINE_H, Theme428.TEXT_PRIMARY, false);
            }
        }
        c.disableScissor();
    }

    // ------------------------------------------------------------------ entrada

    private static boolean inGrace() {
        return !pinned && System.currentTimeMillis() - openedAtMs < INPUT_GRACE_MS;
    }

    public static void handleClick(double mx, double my) {
        if (inGrace()) return;
        if (!isVisible()) return;
        Minecraft client = Minecraft.getInstance();
        if (client.player == null || client.player.connection == null) return;
        Frame f = build(client, true, 0);
        for (Btn b : f.btns) {
            if (!b.contains((int) Math.floor(mx), (int) Math.floor(my))) continue;
            switch (b.kind) {
                case SERVER -> {
                    client.player.connection.sendCommand("server " + SERVERS[b.index]);
                    closeAfterAction(client, true);
                }
                case TILE -> openTile(client, f.tiles.get(b.index));
                case MICRO -> clickMicro(client, f.micro.get(b.index));
                case PIN -> {
                    if (client.player.isCreative() || client.player.isSpectator()) {
                        client.player.connection.sendCommand("waypoints tp " + f.pins.get(b.index).name);
                        closeAfterAction(client, true);
                    }
                }
                case EDIT_TASKS -> {
                    closeAfterAction(client, false);
                    client.gui.setScreen(new MotdTasksScreen(null, cachedTasks(), cachedState.isOp));
                }
                case NOTE_ADD -> {
                    closeAfterAction(client, false);
                    client.gui.setScreen(new TodoQuickInputScreen());
                }
                case NOTE_PIN -> {
                    MaterialsHudOverlay.todoPinned = !MaterialsHudOverlay.todoPinned;
                    MaterialsHudOverlay.save();
                }
                case NOTE_DEL -> ClientPlayNetworking.send(new TodoActionPayload("delete", b.index, ""));
            }
            return;
        }
    }

    private static void clickMicro(Minecraft client, MicroItem item) {
        if (item.action == null || client.player == null) return;
        if ("cs".equals(item.action)) {
            client.player.connection.sendCommand("cs");
            closeAfterAction(client, true);
        } else if ("here".equals(item.action)) {
            client.player.connection.sendCommand("here");
        } else if (item.action.startsWith("cb:")) {
            String nextMode = item.action.substring(3);
            cachedState.carefulBreakMode = nextMode;
            client.player.connection.sendCommand("carefulbreak " + nextMode);
        } else if (item.action.startsWith("dim:")) {
            String currentDim = client.player.level().dimension().identifier().toString();
            if (item.worldId == null || !item.worldId.equals(currentDim)) {
                client.player.connection.sendCommand(item.action.substring(4));
                closeAfterAction(client, true);
            }
        }
    }

    /** Abre un apartado como el menú: si su regla está apagada (solo OP), la activa antes. */
    private static void openTile(Minecraft client, Tile t) {
        if (client.player == null) return;
        if (t.rule != null) {
            client.player.connection.sendCommand("carpet " + t.rule + " true");
            ClientPlayNetworking.send(new ScreenOpenRequestPayload("dock"));
        }
        closeAfterAction(client, false);
        switch (t.id) {
            case "menu" -> client.gui.setScreen(new Menu428Screen(null));
            case "waypoints" -> client.gui.setScreen(new WaypointsScreen(null));
            case "finder" -> client.gui.setScreen(new FinderScreen(null));
            case "tablero" -> client.gui.setScreen(new TableroScreen(null));
            case "inventories" -> client.gui.setScreen(new InventoriesScreen(null));
            default -> {
                RegistryScreen.openNext = "registry".equals(t.id);
                ClientPlayNetworking.send(new ScreenOpenRequestPayload(t.id));
            }
        }
    }

    /** Tecla 1-9 o 0 con el dock abierto: abre el apartado con ese número. Devuelve si la usó. */
    public static boolean handleHotkey(Minecraft client, int digit) {
        if (!isVisible() || !cachedState.quickDock) return false;
        String key = String.valueOf(digit);
        for (Tile t : buildTiles()) {
            if (key.equals(t.key)) {
                openTile(client, t);
                return true;
            }
        }
        return false;
    }

    public static void handleScroll(double mx, double my, double vertical) {
        if (!isVisible()) return;
        Minecraft client = Minecraft.getInstance();
        Frame f = build(client, true, 0);
        if (f.wp && mx >= f.wpX && mx < f.wpX + WP_W && my >= f.wpY && my < f.wpY + f.wpH) {
            int maxWp = Math.max(0, f.wpContentH - Math.max(1, f.wpListBottom - f.wpListTop));
            wpScroll = Math.max(0.0, Math.min(maxWp, wpScroll - vertical * 16.0));
            return;
        }
        if (!cachedState.todoList || !f.showNotes) return;
        if (mx < f.sideX || mx >= f.sideX + SIDE_W || my < f.sideY || my >= f.sideY + f.sideH) return;
        int viewH = Math.max(1, f.listBottom - f.listTop);
        int maxScroll = Math.max(0, f.notesContentH - viewH);
        todoScroll = Math.max(0.0, Math.min(maxScroll, todoScroll - vertical * 16.0));
    }

    // ------------------------------------------------------------------ API para el resto del cliente

    /** Último estado del dock recibido del servidor (lo usa también el menú a pantalla completa). */
    public static DockState state() {
        return cachedState;
    }

    public static List<String> cachedTasks() {
        return cachedState.tasks != null ? cachedState.tasks : List.of();
    }

    /** True si el dock tiene algo que mostrar en este servidor. */
    public static boolean canOpen(Minecraft client) {
        return client.player != null && client.getConnection() != null && anySectionEnabled(client);
    }

    public static boolean isPinned() {
        return pinned && visible;
    }

    /** Abre el dock fijado (sin mantener Tab), cerrando la pantalla actual. */
    public static void openPinned(Minecraft client) {
        if (!canOpen(client)) return;
        client.gui.setScreen(null);
        pinned = true;
        visible = true;
        openAnim = 0f;
        joinBannerUntilMs = 0L;
        suppressUntilRelease = false;
        ClientPlayNetworking.send(new ScreenOpenRequestPayload("dock"));
        client.mouseHandler.releaseMouse();
    }

    public static void closePinned(Minecraft client) {
        closeAfterAction(client, true);
    }

    public static boolean ignoringHeldKey() {
        return ignoreHeldKey;
    }

    public static void releaseHeldKey() {
        ignoreHeldKey = false;
    }

    private static void closeAfterAction(Minecraft client, boolean relockCursor) {
        if (!pinned) ignoreHeldKey = true;
        pinned = false;
        visible = false;
        suppressUntilRelease = true;
        openAnim = 0f;
        if (relockCursor && client.gui.screen() == null) {
            client.mouseHandler.grabMouse();
        }
    }

    private enum Kind { SERVER, TILE, MICRO, PIN, EDIT_TASKS, NOTE_ADD, NOTE_PIN, NOTE_DEL }

    private record Btn(int x, int y, int w, int h, Kind kind, int index) {
        boolean contains(int mx, int my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    /** group: 0 juego, 1 construcción, 2 admin (OP). rule: regla a activar al abrirlo, o null. key: tecla 0-9. */
    record Tile(String label, String id, ItemStack icon, @Nullable String rule, int group, @Nullable String key) {}

    private record DimButton(String label, String worldId, String command, Identifier texture, int accent) {}

    private record MicroItem(boolean separator, int xOffset, int width, String action, String worldId, Identifier texture, ItemStack icon, int accent, boolean active, String tooltip) {}

    private record TaskRow(String prefix, int prefixW, List<FormattedCharSequence> lines, int y) {}

    private record NoteRow(int index, List<FormattedCharSequence> lines, int y, int h) {}

    private record WrappedTodo(String prefix, int prefixW, List<FormattedCharSequence> lines, int yOffset, int height) {}

    private record TodoLayout(List<WrappedTodo> rows, int contentHeight, int height) {}
}
