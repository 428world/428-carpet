package smp.carpet428.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.Blaze3D;
import java.net.URI;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.jetbrains.annotations.Nullable;
import smp.carpet428.client.ui.TextArea428;
import smp.carpet428.client.ui.Theme428;
import smp.carpet428.client.ui.UiTextField;
import smp.carpet428.network.ScreenOpenNetworking.DockState;
import smp.carpet428.network.TableroBoardSetPayload;
import smp.carpet428.tablero.Cambio;
import smp.carpet428.tablero.Tablero;
import smp.carpet428.tablero.TableroCache;
import smp.carpet428.tablero.TableroUrl;
import smp.carpet428.tablero.TrelloException;

/**
 * Sección Tablero: el Tablero de Trello del servidor. Cada jugador lo lee y lo cambia con su propia
 * Sesión de Trello; quien no la ha iniciado ve el que lee el servidor, sin poder cambiarlo (ADR 0004).
 */
final class TableroScreen extends MenuSubScreen {
    private static final int COL_W = 180;
    private static final int COL_GAP = 8;
    private static final int COL_HEAD_H = 20;
    private static final int CARD_GAP = 5;
    private static final int PAD = 5;
    private static final int LINE_H = 10;
    private static final int MD_LINE_H = 11;
    private static final int WARN = 0xFFE8B44A;
    private static final int GREEN = 0xFF6FCF7F;
    private static final int RED = 0xFFE5736A;
    private static final DateTimeFormatter DUE = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", Locale.forLanguageTag("es"));
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMM", Locale.forLanguageTag("es"));

    /** Scroll horizontal y de cada Lista; se recuerda mientras dura la partida. */
    private static int boardScroll;
    private static final Map<String, Integer> listScroll = new HashMap<>();

    private UiTextField field;
    private @Nullable String openedFor;
    private @Nullable Tablero.Tarjeta modal;
    private String modalList = "";
    private int modalScroll;
    private int modalX, modalY, modalW, modalH;
    private @Nullable List<Pieza> modalBody;
    private int modalBodyW = -1, modalBodyH;
    private boolean changingBoard;
    private boolean modalBodyWrite;
    /** Ratón mientras se pinta el cuerpo de la tarjeta (las piezas no lo reciben). */
    private int pmx, pmy;
    /** Nick del jugador cuya cara está bajo el ratón en este frame. */
    private @Nullable String tooltip;
    /** Panel derecho de la tarjeta (comentarios y actividad): su scroll, sus piezas y dónde empieza; -1 si no cabe. */
    private int sideScroll, sideBodyH, sideX = -1;
    private @Nullable List<Pieza> sideBody;
    /** Qué se colocó en el cuerpo (la hoja o una pestaña); si cambia, se vuelve a colocar. */
    private String bodyKey = "";

    /** Tarjeta abierta en grande, con pestañas; si no, hoja a la derecha del Tablero. Se recuerda mientras dura la partida. */
    private static boolean ampliada;
    private enum Pestana { DETALLES, TAREAS, ADJUNTOS, COMENTARIOS }
    private Pestana pestana = Pestana.DETALLES;

    /** Lo que se está escribiendo en el sitio, dentro de la tarjeta abierta. */
    private enum Edit { TITULO, DESCRIPCION, COMENTARIO, ITEM, CHECKLIST }
    private @Nullable Edit edit;
    /** Para ITEM, la checklist; lo que había al empezar, para saber si se ha cambiado algo. */
    private String editExtra = "", editOriginal = "";
    private TextArea428 area;
    private boolean areaPressed, areaDrawn, followCursor;

    /** Ventanita para escribir el nombre de una tarjeta nueva en el Tablero. */
    private enum Prompt { CREAR }
    private @Nullable Prompt prompt;
    private String promptId = "", promptExtra = "", promptTitle = "";
    private int promptX, promptY, promptW, promptH;
    private boolean dragging;
    private int boardTop, boardBottom;

    /** Una opción de un desplegable; {@code color} pinta una muestra (0, sin muestra); {@code sigue} lo deja abierto; {@code miembro} pone su cara. */
    private record Opcion(String label, int color, boolean marcada, Runnable action, boolean sigue, Tablero.@Nullable Miembro miembro) {
        Opcion(String label, int color, boolean marcada, Runnable action, boolean sigue) {
            this(label, color, marcada, action, sigue, null);
        }
    }

    /** Desplegable abierto encima de todo; sus opciones se rehacen cada frame con el Tablero al día. */
    private @Nullable Function<Tablero, @Nullable List<Opcion>> menu;
    private String menuTitle = "";
    private int menuAnchorX, menuAnchorY, menuX, menuY, menuW, menuH;
    private int menuScroll;

    /** Dónde quedó cada tarjeta visible en el último frame: para cogerla y para saber dónde se suelta. */
    private record Ranura(String lista, int indice, Tablero.Tarjeta card, int x, int y, int w, int h, int hy, int hb) {}
    private final List<Ranura> ranuras = new ArrayList<>();

    /** Tarjeta pulsada: si el ratón se mueve se arrastra, si no se abre. */
    private @Nullable Ranura cogida;
    private double cogidaX, cogidaY;
    private boolean arrastrando;
    private @Nullable String sueltaLista;
    private int sueltaIndice = -1;

    TableroScreen(@Nullable Screen parent) {
        super("Tablero", parent);
    }

    @Override
    protected void init() {
        layout();
        String prev = field != null ? field.getValue() : "";
        field = new UiTextField(font, -500, -500, 1, 20, "");
        field.setMaxLength(512);
        field.setValue(prev);
        addWidget(field);
        String prevArea = area != null ? area.value() : null;
        area = new TextArea428(font);
        if (prevArea != null) area.setValue(prevArea);
        Menu428Screen.requestState();
        openedFor = null;
    }

    // ---------------------------------------------------------------- estado

    private String board() { return state().tableroBoard == null ? "" : state().tableroBoard; }

    /** La API key del servidor, con la que se inicia sesión; "" si no hay. */
    private String key() { return state().trelloKey == null ? "" : state().trelloKey; }

    /** Si este jugador ha iniciado sesión en Trello. */
    private boolean conSesion() { return !TrelloSession428.token(key()).isEmpty(); }

    /** Si el Tablero se puede ver: con la sesión del jugador o porque lo lee el servidor. */
    private boolean listo() { return state().tablero && !board().isEmpty() && (state().tableroListo || conSesion()); }

    private TableroCache cache() { return TableroCliente428.cache(); }

    /** Pide el Tablero al abrir, o al iniciar o cerrar sesión, y lo tiene al día mientras se ve (la caché decide cuándo toca). */
    private void ensureOpened() {
        if (!listo()) return;
        String sesion = TableroCliente428.sesion(key());
        String id = board() + "|" + sesion.hashCode();
        if (id.equals(openedFor)) {
            cache().refrescar(board(), sesion);
            return;
        }
        openedFor = id;
        cache().open(board(), sesion);
    }

    private void onToken(String token) {
        TrelloSession428.setToken(key(), token);
        openedFor = null;
        field.setValue("");
        setFooter("Sesión de Trello iniciada.", false);
    }

    private void login() {
        setFooter(null, false);
        field.setValue("");
        TrelloLogin428.start(key(), this::onToken);
    }

    private void logout() {
        TrelloLogin428.cancel();
        TrelloSession428.logout(key());
        openedFor = null;
        modal = null;
        menu = null;
        prompt = null;
        edit = null;
        setFooter("Sesión cerrada: el permiso se ha anulado en Trello.", false);
    }

    private void submitPasted() {
        if (!TrelloLogin428.submitPasted(field.getValue(), this::onToken)) setFooter("Eso no parece un token de Trello.", true);
    }

    private void openChangeBoard() {
        changingBoard = true;
        ranuras.clear();
        modal = null;
        prompt = null;
        field.setMaxLength(512);
        field.setValue("");
        setFocused(field);
        field.setFocused(true);
    }

    private void submitBoard() {
        String url = field.getValue().strip();
        if (TableroUrl.boardId(url) == null) {
            setFooter("Pega la URL del tablero: https://trello.com/b/…", true);
            return;
        }
        if (!ClientPlayNetworking.canSend(TableroBoardSetPayload.ID)) return;
        ClientPlayNetworking.send(new TableroBoardSetPayload(url));
        changingBoard = false;
        field.setValue("");
        openedFor = null;
        boardScroll = 0;
        listScroll.clear();
        setFooter("Tablero cambiado para todo el servidor.", false);
    }

    private void openCard(Tablero.Tarjeta card, String list) {
        modal = card;
        modalList = list;
        modalScroll = 0;
        sideScroll = 0;
        modalBody = null;
        sideBody = null;
        menu = null;
        edit = null;
        pestana = Pestana.DETALLES;
    }

    // ---------------------------------------------------------------- cambios

    /** Solo cambia el Tablero quien ha iniciado sesión con una cuenta que entra en él. */
    private boolean canWrite() { return listo() && conSesion() && !TableroCliente428.sinAcceso(); }

    /** Hace el cambio en Trello con la cuenta del jugador; se ve al momento y se corrige al releer. */
    private void cambiar(Cambio cambio) {
        if (!canWrite()) return;
        try {
            cambio.path();
        } catch (IllegalArgumentException e) {
            setFooter("No se puede cambiar eso desde aquí.", true);
            return;
        }
        setFooter(null, false);
        cache().aplicar(board(), TableroCliente428.sesion(key()), cambio, err -> Minecraft.getInstance().execute(() -> onCambio(err)));
    }

    private void onCambio(@Nullable TrelloException err) {
        if (err == null) return;
        switch (err.kind()) {
            case SESION_INVALIDA -> setFooter("Tu sesión de Trello ha caducado: inicia sesión otra vez.", true);
            case SIN_ACCESO -> setFooter("Trello no te deja cambiar eso: ¿eres miembro del tablero?", true);
            default -> setFooter("No se pudo guardar en Trello; se ha deshecho. Inténtalo otra vez.", true);
        }
    }

    private void openPrompt(Prompt p, String id, String title, String value) {
        openPrompt(p, id, "", title, value);
    }

    private void openPrompt(Prompt p, String id, String extra, String title, String value) {
        menu = null;
        prompt = p;
        promptId = id;
        promptExtra = extra;
        promptTitle = title;
        field.setMaxLength(512);
        field.setValue(value);
        setFocused(field);
        field.setFocused(true);
    }

    private void submitPrompt() {
        String v = field.getValue().strip();
        if (prompt == null) return;
        if (v.isEmpty()) {
            setFooter("Escribe algo primero.", true);
            return;
        }
        switch (prompt) {
            case CREAR -> cambiar(new Cambio.Crear(promptId, v));
        }
        prompt = null;
        field.setValue("");
    }

    private String playerName() {
        return minecraft != null && minecraft.player != null ? minecraft.player.getGameProfile().name() : "Yo";
    }

    /** El jugador como miembro de Trello: lo que se sepa por el Tablero, o su nombre de Minecraft. */
    private Tablero.Miembro yo(Tablero t) {
        for (Tablero.Miembro m : t.miembros()) if (m.id().equals(t.yo())) return m;
        for (Tablero.Lista l : t.listas()) {
            for (Tablero.Tarjeta c : l.tarjetas()) {
                for (Tablero.Miembro m : c.miembros()) if (m.id().equals(t.yo())) return m;
            }
        }
        String name = playerName();
        return new Tablero.Miembro(t.yo(), iniciales(name), name);
    }

    /** La tarjeta abierta, al día con la copia del Tablero (tras un cambio o al releer). */
    private void syncModal(Tablero t) {
        if (modal == null) return;
        for (Tablero.Lista l : t.listas()) {
            for (Tablero.Tarjeta c : l.tarjetas()) {
                if (!c.id().equals(modal.id())) continue;
                if (c != modal) {
                    modal = c;
                    modalBody = null;
                    sideBody = null;
                }
                modalList = l.name();
                return;
            }
        }
    }

    // ---------------------------------------------------------------- render

    @Override
    public void extractRenderState(GuiGraphicsExtractor c) {
        int mx = c.mouseX();
        int my = c.mouseY();
        float delta = c.partialTicks();
        super.extractRenderState(c);
        hits.clear();
        tooltip = null;
        if (minecraft == null || minecraft.player == null) return;
        layout();
        DockState s = state();
        boolean configured = listo();
        if (configured) ensureOpened();
        TableroCache.State st = configured ? cache().state() : null;

        String title = st != null && st.tablero() != null ? st.tablero().name() : "Trello";
        drawFrame(c, "TABLERO", title, hint(st), mx, my);

        // Botones de la cabecera, a la izquierda de la ×.
        int bx = panelX + panelW - 36;
        if (s.tablero && !key().isEmpty() && !board().isEmpty()) {
            if (conSesion()) bx = headerButton(c, bx, "Cerrar sesión", mx, my, this::logout);
            else if (s.tableroListo && TrelloLogin428.phase() == TrelloLogin428.Phase.IDLE) bx = headerButton(c, bx, "Iniciar sesión", mx, my, this::login);
        }
        if (s.isOp && s.tablero) headerButton(c, bx, "Cambiar tablero", mx, my, this::openChangeBoard);

        boolean fieldVisible = false;
        if (changingBoard) {
            fieldVisible = drawChangeBoard(c, mx, my, delta);
        } else if (board().isEmpty()) {
            if (s.isOp) {
                int y = centered(c, "Aún no hay Tablero.", "Elige qué tablero de Trello verá el servidor.");
                primary(c, "Elegir tablero", y, mx, my, this::openChangeBoard);
            } else {
                centered(c, "El Tablero no está configurado.", "Pide a un admin que lo configure.");
            }
        } else if (s.tablero && !key().isEmpty() && (!configured || !conSesion() && TrelloLogin428.phase() != TrelloLogin428.Phase.IDLE)) {
            fieldVisible = drawLogin(c, mx, my, delta);
        } else if (!configured) {
            centered(c, s.isOp ? "Falta conectar el servidor con Trello." : "El Tablero no está configurado.",
                s.isOp ? "Pon trelloApiKey (y trelloToken, para quien no inicie sesión) en config/carpet428.json del servidor y reinícialo." : "Pide a un admin que lo configure.");
        } else if (st.tablero() == null && st.problema() == TrelloException.Kind.SESION_INVALIDA) {
            int y = centered(c, "La cuenta de Trello del servidor ya no vale.", s.isOp ? "Pon un token nuevo en trelloToken de config/carpet428.json y reinicia." : "Avisa a un admin o inicia sesión con la tuya.");
            if (!key().isEmpty()) primary(c, "Iniciar sesión con Trello", y, mx, my, this::login);
        } else if (st.tablero() == null && st.problema() == TrelloException.Kind.SIN_ACCESO && conSesion()) {
            centered(c, "Tu cuenta de Trello no tiene acceso a este Tablero.", "Pide a un admin que te añada como miembro del tablero en Trello.");
        } else if (st.tablero() == null && st.problema() == TrelloException.Kind.SIN_ACCESO) {
            int y = centered(c, "La cuenta del servidor no tiene acceso a este Tablero.", s.isOp ? "Añádela como miembro del tablero en Trello, o cambia de tablero." : "Avisa a un admin o inicia sesión con la tuya.");
            if (!key().isEmpty()) primary(c, "Iniciar sesión con Trello", y, mx, my, this::login);
        } else if (st.tablero() == null) {
            if (st.cargando()) centered(c, "Cargando el Tablero…", "");
            else centered(c, "No se pudo cargar el Tablero.", "Se reintenta solo cada 10 segundos.");
        } else {
            Tablero t = st.tablero();
            syncModal(t);
            drawBoard(c, t, mx, my);
            if (arrastrando && cogida != null) drawGhost(c, cogida, mx, my);
            if (modal != null) drawModal(c, t, modal, mx, my);
            if (prompt != null && canWrite()) fieldVisible = drawPrompt(c, mx, my, delta);
            else prompt = null;
            if (menu != null && prompt == null && canWrite()) drawMenu(c, t, mx, my);
            else menu = null;
        }
        if (!fieldVisible) {
            field.setBoxBounds(-500, -500, 1, 20);
            if (field.isFocused()) field.setFocused(false);
        }
        // El juego solo manda letras si alguien las pide: los EditBox lo hacen solos, la caja de la tarjeta no.
        if (editing() && prompt == null) minecraft.textInputManager().startTextInput(this);
        else minecraft.textInputManager().stopTextInput(this);
        if (tooltip != null) c.setTooltipForNextFrame(font, Component.literal(tooltip), mx, my);
    }

    private String hint(@Nullable TableroCache.State st) {
        if (st != null && st.tablero() != null && st.problema() == TrelloException.Kind.FALLO) {
            long min = Math.max(1, (System.currentTimeMillis() - st.actualizado()) / 60_000);
            setFooter("No se pudo actualizar: actualizado hace " + min + " min.", false);
            footerColor = Theme428.BRAND;
        } else if (footer != null && footer.startsWith("No se pudo actualizar")) {
            setFooter(null, false);
        }
        boolean saving = st != null && cache().guardando();
        if (saving) setFooter("Guardando en Trello…", false);
        else if ("Guardando en Trello…".equals(footer)) setFooter(null, false);
        if (prompt != null) return "Enter para guardar  ·  Esc para cancelar";
        if (editing()) return edit == Edit.DESCRIPCION || edit == Edit.COMENTARIO
            ? "Ctrl+Enter para guardar  ·  Enter: otra línea  ·  Esc para cancelar" : "Enter para guardar  ·  Esc para cancelar";
        if (modal != null) return canWrite() ? "Esc o clic fuera para cerrar  ·  Pulsa el título, la descripción o la Lista para cambiarlos"
            : "Esc o clic fuera para cerrar la tarjeta";
        if (st != null && st.tablero() != null && !canWrite() && !key().isEmpty())
            return (conSesion() ? "Solo lectura: tu cuenta no es miembro del tablero" : "Solo lectura: inicia sesión con Trello para cambiarlo") + "  ·  Clic en una tarjeta para abrirla";
        return "Rueda: bajar en una Lista  ·  Shift+rueda o arrastrar: moverse entre Listas  ·  Clic en una tarjeta para abrirla";
    }

    private int headerButton(GuiGraphicsExtractor c, int right, String label, int mx, int my, Runnable action) {
        int w = font.width(label) + 14;
        button(c, right - w, panelY + 12, w, 16, label, false, mx, my, action);
        return right - w - 6;
    }

    /** Dos líneas centradas en el cuerpo; devuelve la y debajo, para un botón. */
    private int centered(GuiGraphicsExtractor c, String main, String sub) {
        int cx = panelX + panelW / 2;
        int y = bodyTop() + (bodyBottom() - bodyTop()) / 2 - 24;
        c.text(font, main, cx - font.width(main) / 2, y, Theme428.TEXT_PRIMARY, false);
        if (!sub.isEmpty()) {
            String t = Theme428.ellipsize(font, sub, panelW - 40);
            c.text(font, t, cx - font.width(t) / 2, y + 14, Theme428.TEXT_MUTED, false);
        }
        return y + 34;
    }

    private void primary(GuiGraphicsExtractor c, String label, int y, int mx, int my, Runnable action) {
        int w = font.width(label) + 28;
        int x = panelX + (panelW - w) / 2;
        boolean hover = over(x, y, w, 20, mx, my);
        c.fill(x, y, x + w, y + 20, hover ? 0xFFE2E2EA : Theme428.TEXT_PRIMARY);
        c.text(font, label, x + (w - font.width(label)) / 2, y + 6, 0xFF0D0D10, false);
        hits.add(new Hit(x, y, w, 20, action));
    }

    private boolean drawLogin(GuiGraphicsExtractor c, int mx, int my, float delta) {
        switch (TrelloLogin428.phase()) {
            case ESPERANDO -> {
                int y = centered(c, "Esperando a que autorices en el navegador…", "Al aceptar en Trello, vuelve aquí: se conecta solo.");
                int w1 = font.width("Pegar el token a mano") + 16, w2 = font.width("Cancelar") + 16;
                int x = panelX + (panelW - w1 - w2 - 6) / 2;
                button(c, x, y, w1, 18, "Pegar el token a mano", false, mx, my, () -> TrelloLogin428.paste(key()));
                button(c, x + w1 + 6, y, w2, 18, "Cancelar", false, mx, my, TrelloLogin428::cancel);
                return false;
            }
            case PEGAR -> {
                int y = centered(c, "Copia el token que te enseña Trello y pégalo aquí.", "Se guarda solo en este PC. Si cerraste la pestaña, ábrela otra vez.");
                int fw = Math.min(360, panelW - 160);
                int gw = font.width("Guardar") + 20, ow = font.width("Abrir Trello") + 16;
                int x = panelX + (panelW - fw - gw - ow - 12) / 2;
                field.setBoxBounds(x, y, fw, 20);
                field.renderBox(c, x, y, fw, 20, mx, my, delta);
                if (!field.isFocused()) { setFocused(field); field.setFocused(true); }
                primaryAt(c, x + fw + 6, y, gw, "Guardar", mx, my, this::submitPasted);
                button(c, x + fw + gw + 12, y, ow, 20, "Abrir Trello", false, mx, my, () -> TrelloLogin428.paste(key()));
                int cw = font.width("Cancelar") + 16;
                button(c, panelX + (panelW - cw) / 2, y + 28, cw, 16, "Cancelar", false, mx, my, TrelloLogin428::cancel);
                return true;
            }
            default -> {
                int y = centered(c, "Para ver y cambiar el Tablero, inicia sesión con tu cuenta de Trello.",
                    "El permiso se guarda solo en este PC y lo anulas con «Cerrar sesión».");
                primary(c, "Iniciar sesión con Trello", y, mx, my, this::login);
                return false;
            }
        }
    }

    private void primaryAt(GuiGraphicsExtractor c, int x, int y, int w, String label, int mx, int my, Runnable action) {
        boolean hover = over(x, y, w, 20, mx, my);
        c.fill(x, y, x + w, y + 20, hover ? 0xFFE2E2EA : Theme428.TEXT_PRIMARY);
        c.text(font, label, x + (w - font.width(label)) / 2, y + 6, 0xFF0D0D10, false);
        hits.add(new Hit(x, y, w, 20, action));
    }

    private boolean drawChangeBoard(GuiGraphicsExtractor c, int mx, int my, float delta) {
        int y = centered(c, "Cambiar el Tablero de todo el servidor", "Pega la URL del tablero de Trello (https://trello.com/b/…). Solo se guarda su id.");
        int fw = Math.min(380, panelW - 160);
        int gw = font.width("Guardar") + 20, cw = font.width("Cancelar") + 16;
        int x = panelX + (panelW - fw - gw - cw - 12) / 2;
        field.setBoxBounds(x, y, fw, 20);
        field.renderBox(c, x, y, fw, 20, mx, my, delta);
        primaryAt(c, x + fw + 6, y, gw, "Guardar", mx, my, this::submitBoard);
        button(c, x + fw + gw + 12, y, cw, 20, "Cancelar", false, mx, my, () -> changingBoard = false);
        return true;
    }

    // ---------------------------------------------------------------- Tablero

    private void drawBoard(GuiGraphicsExtractor c, Tablero t, int mx, int my) {
        int left = panelX + 10, right = panelX + panelW - 10;
        boardTop = bodyTop() + 8;
        boardBottom = bodyBottom() - 8;
        int total = t.listas().size() * (COL_W + COL_GAP) - COL_GAP;
        int maxScroll = Math.max(0, total - (right - left));
        boardScroll = Math.max(0, Math.min(boardScroll, maxScroll));
        if (t.listas().isEmpty()) {
            centered(c, "El Tablero no tiene Listas.", "");
            return;
        }
        ranuras.clear();
        sueltaLista = null;
        sueltaIndice = -1;
        if (arrastrando) {
            // Cerca de los bordes, el Tablero se mueve solo para llegar a otras Listas.
            if (mx < left + 30) boardScroll = Math.max(0, boardScroll - 8);
            else if (mx > right - 30) boardScroll = Math.min(maxScroll, boardScroll + 8);
            int i = Math.floorDiv(mx - left + boardScroll + COL_GAP / 2, COL_W + COL_GAP);
            sueltaLista = t.listas().get(Math.max(0, Math.min(i, t.listas().size() - 1))).id();
        }
        c.enableScissor(left, boardTop, right, boardBottom + 6);
        for (int i = 0; i < t.listas().size(); i++) {
            int x = left + i * (COL_W + COL_GAP) - boardScroll;
            if (x + COL_W < left || x > right) continue;
            drawList(c, t.listas().get(i), x, left, right, mx, my);
        }
        c.disableScissor();
        if (maxScroll > 0) {
            // Barra horizontal: cuánto del Tablero se ve.
            int trackW = right - left;
            int barW = Math.max(30, trackW * trackW / (total));
            int barX = left + (int) ((long) (trackW - barW) * boardScroll / maxScroll);
            c.fill(left, boardBottom + 3, right, boardBottom + 5, Theme428.SCROLLBAR_TRACK);
            c.fill(barX, boardBottom + 3, barX + barW, boardBottom + 5, dragging ? Theme428.SCROLLBAR_THUMB_ACTIVE : Theme428.SCROLLBAR_THUMB);
        }
    }

    private void drawList(GuiGraphicsExtractor c, Tablero.Lista lista, int x, int clipL, int clipR, int mx, int my) {
        Theme428.drawCard(c, x, boardTop, COL_W, boardBottom - boardTop, Theme428.CARD_ALT_BG, Theme428.BORDER_SUBTLE);
        String count = String.valueOf(lista.tarjetas().size());
        boolean plus = canWrite();
        c.text(font, Theme428.ellipsize(font, lista.name(), COL_W - 16 - font.width(count) - (plus ? 20 : 0)), x + 7, boardTop + 7,
            Theme428.TEXT_PRIMARY, false);
        c.text(font, count, x + COL_W - 7 - font.width(count), boardTop + 7, Theme428.TEXT_MUTED, false);
        int px = x + COL_W - 7 - font.width(count) - 19;
        if (plus && px >= clipL && px + 14 <= clipR) {
            boolean live = modal == null && prompt == null;
            button(c, px, boardTop + 4, 14, 13, "+", false, live ? mx : -1, live ? my : -1,
                () -> openPrompt(Prompt.CREAR, lista.id(), "Nueva tarjeta en «" + lista.name() + "»", ""));
            if (!live) hits.removeLast();
        }

        int top = boardTop + COL_HEAD_H, bottom = boardBottom - 4;
        int cardW = COL_W - 10;
        int content = 0;
        List<Integer> heights = new ArrayList<>();
        for (Tablero.Tarjeta card : lista.tarjetas()) {
            int h = cardHeight(card, cardW);
            heights.add(h);
            content += h + CARD_GAP;
        }
        int max = Math.max(0, content - (bottom - top));
        boolean destino = arrastrando && lista.id().equals(sueltaLista);
        if (destino) {
            // Arrastrando una tarjeta: arriba o abajo de la Lista, se desplaza sola.
            int cur = listScroll.getOrDefault(lista.id(), 0);
            if (my < top + 20) listScroll.put(lista.id(), cur - 6);
            else if (my > bottom - 20) listScroll.put(lista.id(), cur + 6);
        }
        int scroll = Math.max(0, Math.min(listScroll.getOrDefault(lista.id(), 0), max));
        listScroll.put(lista.id(), scroll);

        c.enableScissor(Math.max(x, clipL), top, Math.min(x + COL_W, clipR), bottom);
        int y = top - scroll;
        boolean quieto = modal == null && prompt == null && menu == null && !changingBoard && cogida == null;
        int indice = 0, lineaY = Integer.MIN_VALUE;
        for (int i = 0; i < lista.tarjetas().size(); i++) {
            Tablero.Tarjeta card = lista.tarjetas().get(i);
            int h = heights.get(i);
            boolean esLaCogida = arrastrando && cogida != null && cogida.card().id().equals(card.id());
            if (destino && !esLaCogida && lineaY == Integer.MIN_VALUE && my < y + h / 2) {
                lineaY = y - 3;
                sueltaIndice = indice;
            }
            if (y + h >= top && y <= bottom) {
                if (esLaCogida) {
                    // Hueco donde estaba: la tarjeta va con el ratón.
                    c.fill(x + 5, y, x + 5 + cardW, y + h, 0x40000000);
                    Theme428.drawCard(c, x + 5, y, cardW, h, 0x30FFFFFF, Theme428.BORDER_SUBTLE);
                } else {
                    boolean hover = quieto && over(x + 5, y, cardW, h, mx, my) && my >= top && my < bottom && mx >= clipL && mx < clipR;
                    pmx = hover ? mx : Integer.MIN_VALUE / 2;
                    pmy = hover ? my : Integer.MIN_VALUE / 2;
                    drawCardBox(c, card, x + 5, y, cardW, h, hover);
                }
                int hy = Math.max(y, top), hb = Math.min(y + h, bottom);
                int hx = Math.max(x + 5, clipL), hr = Math.min(x + 5 + cardW, clipR);
                if (hb > hy && hr > hx) ranuras.add(new Ranura(lista.id(), i, card, hx, y, hr - hx, h, hy, hb));
            }
            if (!esLaCogida) indice++;
            y += h + CARD_GAP;
        }
        if (destino) {
            if (lineaY == Integer.MIN_VALUE) {
                lineaY = Math.min(y - CARD_GAP + 2, bottom - 3);
                sueltaIndice = indice;
            }
            c.fill(x + 4, lineaY, x + COL_W - 4, lineaY + 2, BLUE);
            c.fill(x + 3, lineaY - 1, x + 5, lineaY + 3, BLUE);
        }
        c.disableScissor();
        if (max > 0) Theme428.drawScrollbar(c, x + COL_W - 4, top, bottom, content, bottom - top, scroll, false);
    }

    private int cardHeight(Tablero.Tarjeta card, int w) {
        int h = PAD * 2;
        if (card.portada() != null) h += 8;
        if (!card.etiquetas().isEmpty()) h += 12;
        h += Math.min(4, Math.max(1, font.split(Component.literal(card.name()), w - PAD * 2).size())) * LINE_H;
        if (hasMeta(card)) h += 12;
        return h;
    }

    private static boolean hasMeta(Tablero.Tarjeta card) {
        return card.due() != null || card.start() != null || !card.checklists().isEmpty() || !card.desc().isBlank()
            || !card.miembros().isEmpty() || !card.comentarios().isEmpty() || !card.adjuntos().isEmpty();
    }

    private void drawCardBox(GuiGraphicsExtractor c, Tablero.Tarjeta card, int x, int y, int w, int h, boolean hover) {
        Theme428.drawCard(c, x, y, w, h, hover ? Theme428.CARD_HOVER : Theme428.CARD_BG, hover ? Theme428.BORDER_BRIGHT : Theme428.BORDER_SUBTLE);
        int cy = y + PAD;
        if (card.portada() != null) {
            // Portada de color de Trello: una franja arriba de la tarjeta.
            c.fill(x + 1, y + 1, x + w - 1, y + 7, labelColor(card.portada()));
            cy += 8;
        }
        if (!card.etiquetas().isEmpty()) {
            drawLabels(c, card.etiquetas(), x + PAD, cy, w - PAD * 2);
            cy += 12;
        }
        List<FormattedCharSequence> lines = font.split(Component.literal(card.name()), w - PAD * 2);
        for (int i = 0; i < Math.min(4, lines.size()); i++) {
            c.text(font, lines.get(i), x + PAD, cy + 1, Theme428.TEXT_PRIMARY, false);
            cy += LINE_H;
        }
        if (lines.isEmpty()) cy += LINE_H;
        if (hasMeta(card)) drawMeta(c, card, x + PAD, cy + 2, w - PAD * 2);
    }

    private int drawLabels(GuiGraphicsExtractor c, List<Tablero.Etiqueta> labels, int x, int y, int maxW) {
        int px = x;
        for (Tablero.Etiqueta l : labels) {
            int color = labelColor(l.color());
            int w = l.name().isEmpty() ? 20 : Math.min(maxW, font.width(l.name()) + 8);
            if (px + w > x + maxW) break;
            if (l.name().isEmpty()) c.fill(px, y + 2, px + w, y + 7, color);
            else {
                c.fill(px, y, px + w, y + 10, color);
                c.text(font, Theme428.ellipsize(font, l.name(), w - 6), px + 4, y + 1, textOn(color), false);
            }
            px += w + 3;
        }
        return px;
    }

    private void drawMeta(GuiGraphicsExtractor c, Tablero.Tarjeta card, int x, int y, int w) {
        int px = x;
        if (card.due() != null || card.start() != null) {
            String t = "⌚ " + fechas(card, DAY);
            c.text(font, t, px, y, card.due() != null ? dueColor(card) : Theme428.TEXT_SECONDARY, false);
            px += font.width(t) + 7;
        }
        for (Tablero.Checklist k : card.checklists()) {
            String t = "☑ " + k.hechos() + "/" + k.items().size();
            c.text(font, t, px, y, k.hechos() == k.items().size() && !k.items().isEmpty() ? GREEN : Theme428.TEXT_SECONDARY, false);
            px += font.width(t) + 7;
        }
        if (!card.desc().isBlank()) {
            c.text(font, "≡", px, y, Theme428.TEXT_MUTED, false);
            px += font.width("≡") + 7;
        }
        if (!card.comentarios().isEmpty()) {
            String t = "✉ " + card.comentarios().size();
            c.text(font, t, px, y, Theme428.TEXT_MUTED, false);
            px += font.width(t) + 7;
        }
        if (!card.adjuntos().isEmpty()) {
            String t = "⛓ " + card.adjuntos().size();
            c.text(font, t, px, y, Theme428.TEXT_MUTED, false);
            px += font.width(t) + 7;
        }
        int rx = x + w;
        for (int i = card.miembros().size() - 1; i >= 0; i--) {
            Tablero.Miembro m = card.miembros().get(i);
            Jugador j = jugadorDe(m.id(), nombre(m));
            if (j != null) {
                if (rx - 10 < px) break;
                cara(c, j, rx - 10, y - 1, 10);
                rx -= 12;
                continue;
            }
            String ini = m.iniciales();
            int bw = font.width(ini) + 6;
            if (rx - bw < px) break;
            c.fill(rx - bw, y - 1, rx, y + 9, 0xFF2E3440);
            c.text(font, ini, rx - bw + 3, y, Theme428.TEXT_PRIMARY, false);
            rx -= bw + 2;
        }
    }

    /** "1 dic – 20 dic", "desde 1 dic" o "20 dic", como las fechas de la tarjeta en Trello. */
    private static String fechas(Tablero.Tarjeta card, DateTimeFormatter f) {
        String start = card.start() == null ? null : f.format(card.start().atZone(ZoneId.systemDefault()));
        String due = card.due() == null ? null : f.format(card.due().atZone(ZoneId.systemDefault()));
        if (start != null && due != null) return start + " – " + due;
        if (start != null) return "desde " + start;
        return due;
    }

    private static int dueColor(Tablero.Tarjeta card) {
        if (card.dueComplete()) return GREEN;
        Instant now = Instant.now();
        if (card.due().isBefore(now)) return RED;
        if (card.due().isBefore(now.plusSeconds(86_400))) return WARN;
        return Theme428.TEXT_SECONDARY;
    }

    /** Colores de etiqueta de Trello (y sus variantes _light / _dark). */
    static int labelColor(@Nullable String color) {
        if (color == null) return 0xFF5A5F6B;
        String base = color.replace("_light", "").replace("_dark", "");
        int rgb = switch (base) {
            case "green" -> 0x4BCE97;
            case "yellow" -> 0xF5CD47;
            case "orange" -> 0xFEA362;
            case "red" -> 0xF87168;
            case "purple" -> 0x9F8FEF;
            case "blue" -> 0x579DFF;
            case "sky" -> 0x6CC3E0;
            case "lime" -> 0x94C748;
            case "pink" -> 0xE774BB;
            case "black" -> 0x8590A2;
            default -> 0x5A5F6B;
        };
        int argb = 0xFF000000 | rgb;
        if (color.endsWith("_dark")) return Theme428.lerpColor(argb, 0xFF000000, 0.35f);
        if (color.endsWith("_light")) return Theme428.lerpColor(argb, 0xFFFFFFFF, 0.35f);
        return argb;
    }

    private static int textOn(int argb) {
        int r = (argb >> 16) & 0xFF, g = (argb >> 8) & 0xFF, b = argb & 0xFF;
        return (r * 299 + g * 587 + b * 114) / 1000 > 140 ? 0xFF101014 : 0xFFFFFFFF;
    }

    // ---------------------------------------------------------------- tarjeta abierta

    private static final int MODAL_PAD = 16;
    private static final int BAR_BG = 0xFF2A2A33;
    private static final int BLUE = 0xFF579DFF;
    private static final int MODAL_BG = 0xFF1D1D24;
    private static final int SIDE_BG = 0xFF151519;
    private static final int PILL = 0xFF2C2C36;
    private static final int PILL_HOVER = 0xFF3A3A48;
    private static final int LABEL = 0xFF9A9AA8;
    private static final float TITLE_SCALE = 1.5f;

    /** Un trozo del cuerpo de la tarjeta ya colocado; se pinta en (origen + x, origen + y). */
    private record Pieza(int x, int y, int h, Pintor pintor) {}

    @FunctionalInterface
    private interface Pintor { void draw(GuiGraphicsExtractor c, int x, int y); }

    /** Una columna del cuerpo que apila piezas de arriba abajo. */
    private static final class Columna {
        final int x, w;
        final List<Pieza> piezas;
        int y;
        Columna(int x, int w, List<Pieza> piezas) { this.x = x; this.w = w; this.piezas = piezas; }
        void add(int h, Pintor p) { piezas.add(new Pieza(x, y, h, p)); y += h; }
        void gap(int h) { y += h; }
    }

    /** Botón relleno sin borde, como los de Trello. */
    private void pill(GuiGraphicsExtractor c, int x, int y, int w, int h, String label, int mx, int my, @Nullable Runnable action) {
        boolean hover = action != null && over(x, y, w, h, mx, my);
        c.fill(x, y, x + w, y + h, hover ? PILL_HOVER : PILL);
        if (!label.isEmpty()) {
            c.text(font, label, x + (w - font.width(label)) / 2, y + (h - 7) / 2, action == null ? Theme428.TEXT_SECONDARY : Theme428.TEXT_PRIMARY, false);
        }
        if (action != null) hits.add(new Hit(x, y, w, h, action));
    }

    /** Botón principal azul (Guardar, Añadir). */
    private void blue(GuiGraphicsExtractor c, int x, int y, int w, int h, String label, int mx, int my, Runnable action) {
        boolean hover = over(x, y, w, h, mx, my);
        c.fill(x, y, x + w, y + h, hover ? 0xFF85B8FF : BLUE);
        c.text(font, label, x + (w - font.width(label)) / 2, y + (h - 7) / 2, 0xFF0B1A33, false);
        hits.add(new Hit(x, y, w, h, action));
    }

    private void closeModal() {
        edit = null;
        modal = null;
    }

    private void drawModal(GuiGraphicsExtractor c, Tablero t, Tablero.Tarjeta card, int mx, int my) {
        boolean write = canWrite();
        String id = card.id();
        if (ampliada) {
            c.fill(panelX + 1, bodyTop(), panelX + panelW - 1, bodyBottom(), 0xC0000000);
            modalW = Math.min(860, panelW - 30);
            modalH = bodyBottom() - bodyTop() - 12;
            modalX = panelX + (panelW - modalW) / 2;
            modalY = bodyTop() + 6;
            c.fill(modalX + 4, modalY + 5, modalX + modalW + 4, modalY + modalH + 5, 0x80000000);
        } else {
            // Hoja a la derecha: el Tablero sigue a la vista, con la tarjeta abierta marcada.
            c.fill(panelX + 1, bodyTop(), panelX + panelW - 1, bodyBottom(), 0x50000000);
            c.enableScissor(panelX + 10, boardTop, panelX + panelW - 10, boardBottom + 6);
            for (Ranura r : ranuras) {
                if (r.card().id().equals(id)) outline(c, r.x() - 2, r.y() - 2, r.w() + 4, r.h() + 4, BLUE);
            }
            c.disableScissor();
            modalW = Math.min(panelW - 20, Math.max(300, Math.min(440, panelW * 42 / 100)));
            modalH = bodyBottom() - bodyTop();
            modalX = panelX + panelW - 1 - modalW;
            modalY = bodyTop();
            c.fill(modalX - 5, modalY, modalX, modalY + modalH, 0x50000000);
        }
        Theme428.drawCard(c, modalX, modalY, modalW, modalH, MODAL_BG, Theme428.BORDER_BRIGHT);

        int y = modalY + 1;
        if (card.portada() != null) {
            c.fill(modalX + 1, y, modalX + modalW - 1, y + 24, labelColor(card.portada()));
            y += 24;
        }
        // Cabecera: la Lista a la izquierda; a la derecha, ampliar o reducir y cerrar.
        int hy = y + 8;
        int right = modalX + modalW - 10;
        pill(c, right - 20, hy, 20, 18, "×", mx, my, this::closeModal);
        right -= 24;
        String tam = ampliada ? "⤡ Reducir" : "⤢ Ampliar";
        int tw = font.width(tam) + 14;
        pill(c, right - tw, hy, tw, 18, tam, mx, my, this::alternarTam);
        right -= tw + 4;
        {
            // Lo demás de la tarjeta va en «⋯».
            if (write) {
                int dx = right - 20;
                pill(c, dx, hy, 20, 18, "⋯", mx, my, () -> openMenu("Tarjeta", dx - 130, hy + 21, tb -> opcionesTarjeta(tb, id)));
                right = dx - 4;
            }
            if (card.url().startsWith("https://trello.com/")) {
                pill(c, right - 20, hy, 20, 18, "↗", mx, my, () -> Blaze3D.openUri(URI.create(card.url())));
                right -= 24;
            }
        }
        // El estado (la Lista) va con los demás botones, a la derecha; abre las Listas a las que moverla.
        String lab = Theme428.ellipsize(font, modalList, Math.max(30, right - modalX - MODAL_PAD - 40)) + (write ? "  ▾" : "");
        int lw = font.width(lab) + 16;
        int lx = right - lw;
        pill(c, lx, hy, lw, 18, lab, mx, my, write ? () -> openMenu("Estado", lx, hy + 21, tb -> opcionesMover(tb, id)) : null);
        int top = hy + 26;
        int bottom = modalY + modalH - 1;

        if (ampliada) {
            // Título y resumen fijos arriba, pestañas debajo y las acciones en una barra abajo.
            List<Pieza> head = new ArrayList<>();
            Columna hc = new Columna(0, modalW - MODAL_PAD * 2, head);
            layoutTitulo(card, hc);
            if (!write) layoutSoloLectura(hc);
            pmx = mx;
            pmy = my;
            for (Pieza p : head) p.pintor().draw(c, modalX + MODAL_PAD + p.x(), top - 4 + p.y());
            top = drawPestanas(c, card, top - 4 + hc.y, mx, my);
        } else {
            c.fill(modalX + 1, top - 1, modalX + modalW - 1, top, Theme428.BORDER_SUBTLE);
        }

        // En «Detalles» ampliada, el resumen va en su columna a la derecha.
        boolean dos = ampliada && pestana == Pestana.DETALLES && modalW >= 560;
        int sideW = dos ? Math.min(290, modalW * 2 / 5) : 0;
        sideX = dos ? modalX + modalW - 1 - sideW : -1;
        int leftR = dos ? sideX : modalX + modalW - 1;
        if (dos) {
            c.fill(sideX, top, modalX + modalW - 1, bottom, SIDE_BG);
            c.fill(sideX, top, sideX + 1, bottom, Theme428.BORDER_SUBTLE);
        }
        int mainW = leftR - modalX - MODAL_PAD * 2;
        String key = ampliada ? pestana.name() : "HOJA";
        if (modalBody == null || modalBodyW != mainW || modalBodyWrite != write || editing() || !key.equals(bodyKey)
            || dos != (sideBody != null)) {
            layoutBody(t, card, mainW, dos ? sideW - 26 : 0);
            bodyKey = key;
        }
        areaDrawn = false;
        modalScroll = drawPane(c, modalBody, modalBodyH, modalX + 1, leftR, top, bottom, modalX + MODAL_PAD, modalScroll, mx, my);
        boolean enLado = false;
        if (dos && sideBody != null) {
            boolean antes = areaDrawn;
            sideScroll = drawPane(c, sideBody, sideBodyH, sideX + 1, modalX + modalW - 1, top, bottom, sideX + 13, sideScroll, mx, my);
            enLado = areaDrawn && !antes;
        }
        // Al escribir, el cursor siempre a la vista.
        if (followCursor && editing() && areaDrawn) {
            int cy = area.cursorScreenY(), d = 0;
            if (cy + 18 > bottom) d = cy + 18 - bottom;
            else if (cy - 6 < top) d = cy - 6 - top;
            if (enLado) sideScroll += d;
            else modalScroll += d;
            followCursor = false;
        }
    }

    /** Pasa de hoja a tarjeta ampliada y al revés; lo que se está escribiendo sigue a la vista. */
    private void alternarTam() {
        ampliada = !ampliada;
        modalScroll = 0;
        sideScroll = 0;
        modalBody = null;
        menu = null;
        if (ampliada && edit != null) {
            pestana = switch (edit) {
                case COMENTARIO -> Pestana.COMENTARIOS;
                case ITEM, CHECKLIST -> Pestana.TAREAS;
                default -> Pestana.DETALLES;
            };
        }
        followCursor = true;
    }

    private void irA(Pestana p) {
        if (p == pestana) return;
        if (editDirty() && edit != Edit.TITULO) {
            setFooter("Guarda o cancela lo que estás escribiendo antes de cambiar de pestaña.", true);
            return;
        }
        if (edit != Edit.TITULO) cancelEdit();
        pestana = p;
        modalScroll = 0;
        sideScroll = 0;
    }

    /** Pestañas de la tarjeta ampliada; devuelve dónde empieza el contenido. */
    private int drawPestanas(GuiGraphicsExtractor c, Tablero.Tarjeta card, int top, int mx, int my) {
        int total = 0;
        long hechos = 0;
        for (Tablero.Checklist k : card.checklists()) {
            total += k.items().size();
            hechos += k.hechos();
        }
        int adj = card.adjuntos().size(), com = card.comentarios().size();
        String[] labels = {
            "Detalles",
            "Tareas" + (total > 0 ? " " + hechos + "/" + total : ""),
            "Adjuntos" + (adj > 0 ? " " + adj : ""),
            "Comentarios" + (com > 0 ? " " + com : "")};
        int x = modalX + MODAL_PAD - 8, y = top + 2;
        for (Pestana p : Pestana.values()) {
            String l = labels[p.ordinal()];
            int w = font.width(l) + 16;
            boolean on = p == pestana, hover = over(x, y, w, 20, mx, my);
            if (hover && !on) c.fill(x, y, x + w, y + 18, 0x10FFFFFF);
            c.text(font, l, x + 8, y + 6, on ? Theme428.TEXT_PRIMARY : hover ? Theme428.TEXT_SECONDARY : LABEL, false);
            if (on) c.fill(x, y + 18, x + w, y + 20, BLUE);
            hits.add(new Hit(x, y, w, 20, () -> irA(p)));
            x += w + 2;
        }
        c.fill(modalX + 1, y + 20, modalX + modalW - 1, y + 21, Theme428.BORDER_SUBTLE);
        return y + 21;
    }

    /** Marco de 2 px, para señalar la tarjeta abierta en el Tablero. */
    private static void outline(GuiGraphicsExtractor c, int x, int y, int w, int h, int color) {
        c.fill(x, y, x + w, y + 2, color);
        c.fill(x, y + h - 2, x + w, y + h, color);
        c.fill(x, y + 2, x + 2, y + h - 2, color);
        c.fill(x + w - 2, y + 2, x + w, y + h - 2, color);
    }

    /** Pinta un panel con scroll y deja pulsable solo lo que se ve; devuelve el scroll ya ajustado. */
    private int drawPane(GuiGraphicsExtractor c, List<Pieza> body, int bodyH, int left, int right, int top, int bottom,
                         int x, int scroll, int mx, int my) {
        int view = bottom - top;
        int max = Math.max(0, bodyH - view);
        scroll = Math.max(0, Math.min(scroll, max));
        c.enableScissor(left, top, right, bottom);
        int oy = top - scroll;
        pmx = mx >= left && mx < right ? mx : Integer.MIN_VALUE / 2;
        pmy = my >= top && my < bottom ? my : Integer.MIN_VALUE / 2;
        int firstHit = hits.size();
        for (Pieza p : body) {
            if (oy + p.y() + p.h() >= top && oy + p.y() <= bottom) p.pintor().draw(c, x + p.x(), oy + p.y());
        }
        c.disableScissor();
        for (int i = hits.size() - 1; i >= firstHit; i--) {
            Hit h = hits.get(i);
            int y0 = Math.max(h.y(), top), y1 = Math.min(h.y() + h.h(), bottom);
            if (y1 <= y0) hits.remove(i);
            else hits.set(i, new Hit(h.x(), y0, h.w(), y1 - y0, h.action()));
        }
        if (max > 0) Theme428.drawScrollbar(c, right - 7, top + 4, bottom - 4, bodyH, view, scroll, false);
        return scroll;
    }

    private void layoutBody(Tablero t, Tablero.Tarjeta card, int mainW, int sideW) {
        List<Pieza> piezas = new ArrayList<>();
        Columna main = new Columna(0, mainW, piezas);
        main.gap(10);
        sideBody = null;
        if (!ampliada) {
            // Hoja: todo en una columna, de lo más usado a lo menos.
            layoutTitulo(card, main);
            if (!canWrite()) layoutSoloLectura(main);
            layoutFilas(t, card, main);
            layoutNuevaChecklist(main, false);
            layoutDescripcion(card, main);
            layoutChecklists(card, main);
            layoutAdjuntos(card, main);
            main.gap(20);
            layoutComentarios(t, card, main);
        } else {
            switch (pestana) {
                case DETALLES -> {
                    layoutDescripcion(card, main);
                    if (sideW > 0) {
                        List<Pieza> lado = new ArrayList<>();
                        Columna side = new Columna(0, sideW, lado);
                        side.gap(12);
                        side.add(18, (c, x, y) -> c.text(font, "Resumen", x, y, LABEL, false));
                        layoutFilas(t, card, side);
                        sideBody = lado;
                        sideBodyH = side.y + 16;
                    } else {
                        main.gap(16);
                        layoutFilas(t, card, main);
                    }
                }
                case TAREAS -> {
                    if (card.checklists().isEmpty() && edit != Edit.CHECKLIST) {
                        main.add(LINE_H + 8, (c, x, y) -> c.text(font, "Esta tarjeta no tiene checklists.", x, y, Theme428.TEXT_MUTED, false));
                    }
                    layoutChecklists(card, main);
                    main.gap(12);
                    layoutNuevaChecklist(main, true);
                }
                case ADJUNTOS -> {
                    if (card.adjuntos().isEmpty()) {
                        main.add(LINE_H + 8, (c, x, y) -> c.text(font, "Esta tarjeta no tiene adjuntos.", x, y, Theme428.TEXT_MUTED, false));
                    }
                    layoutAdjuntos(card, main);
                }
                case COMENTARIOS -> layoutComentarios(t, card, main);
            }
        }
        modalBody = piezas;
        modalBodyW = mainW;
        modalBodyWrite = canWrite();
        modalBodyH = main.y + 18;
    }

    /**
     * Aviso de solo lectura; sin sesión, con el botón para iniciarla. El texto se parte en las líneas que
     * haga falta y, si al lado del botón queda muy estrecho, el botón pasa debajo.
     */
    private void layoutSoloLectura(Columna col) {
        if (key().isEmpty()) return;
        boolean sinSesion = !conSesion();
        int w = col.w;
        String b = "Iniciar sesión";
        int bw = sinSesion ? font.width(b) + 16 : 0;
        String texto = sinSesion ? "Solo lectura: inicia sesión con Trello para cambiarla." : "Solo lectura: tu cuenta de Trello no es miembro del tablero.";
        boolean debajo = sinSesion && w - bw - 20 < 120;
        int tw = Math.max(20, w - 18 - (sinSesion && !debajo ? bw + 4 : 0));
        List<FormattedCharSequence> lines = font.split(Component.literal(texto), tw);
        int th = lines.size() * LINE_H;
        int h = th + 14 + (debajo ? 20 : 0);
        col.add(h + 6, (c, x, y) -> {
            c.fill(x, y, x + w, y + h, Theme428.BRAND_BG);
            c.fill(x, y, x + 2, y + h, Theme428.BRAND);
            int ty = y + 8;
            for (FormattedCharSequence l : lines) {
                c.text(font, l, x + 9, ty, Theme428.TEXT_PRIMARY, false);
                ty += LINE_H;
            }
            if (debajo) blue(c, x + 9, y + th + 12, bw, 16, b, pmx, pmy, this::login);
            else if (sinSesion) blue(c, x + w - bw - 4, y + (h - 16) / 2, bw, 16, b, pmx, pmy, this::login);
        });
        col.gap(8);
    }

    /** El título, grande; al pulsarlo se cambia en el sitio. */
    private void layoutTitulo(Tablero.Tarjeta card, Columna col) {
        int w = col.w;
        if (edit == Edit.TITULO) {
            int h = area.height(w, 1);
            col.add(h + 4, (c, x, y) -> drawArea(c, x, y, w, 1));
            col.add(16, (c, x, y) -> c.text(font, "Enter para guardar  ·  Esc para cancelar", x, y + 2, Theme428.TEXT_MUTED, false));
            return;
        }
        List<FormattedCharSequence> lines = font.split(Component.literal(card.name()).withStyle(ChatFormatting.BOLD), (int) (w / TITLE_SCALE) - 4);
        int lineH = Math.round((LINE_H + 1) * TITLE_SCALE);
        int h = Math.max(1, lines.size()) * lineH + 8;
        boolean write = canWrite();
        col.add(h + 8, (c, x, y) -> {
            if (write) {
                if (over(x - 5, y, w + 5, h, pmx, pmy)) c.fill(x - 5, y, x + w, y + h, 0x16FFFFFF);
                hits.add(new Hit(x - 5, y, w + 5, h, () -> startEdit(Edit.TITULO, "", card.name())));
            }
            c.pose().pushMatrix();
            c.pose().translate(x, y + 5);
            c.pose().scale(TITLE_SCALE, TITLE_SCALE);
            int ty = 0;
            for (FormattedCharSequence l : lines) {
                c.text(font, l, 0, ty, Theme428.TEXT_PRIMARY, false);
                ty += LINE_H + 1;
            }
            c.pose().popMatrix();
        });
    }

    /** Lo que abre un botón o un hueco, sabiendo dónde está para colgar el desplegable debajo. */
    @FunctionalInterface
    private interface Anclado { void run(int x, int y); }

    /** La caja para crear una checklist; con {@code boton}, el botón que la abre. */
    private void layoutNuevaChecklist(Columna col, boolean boton) {
        if (!canWrite()) return;
        if (edit == Edit.CHECKLIST) {
            col.add(14, (c, x, y) -> c.text(font, "Nueva checklist", x, y, LABEL, false));
            editor(col, 0, 1, "Añadir", "Enter para añadir  ·  Esc para cancelar");
            col.gap(10);
        } else if (boton) {
            String l = "+ Nueva checklist";
            col.add(24, (c, x, y) -> pill(c, x, y + 3, font.width(l) + 16, 17, l, pmx, pmy, this::nuevaChecklist));
        }
    }

    private void nuevaChecklist() {
        if (ampliada) irA(Pestana.TAREAS);
        startEdit(Edit.CHECKLIST, "", "Checklist");
    }

    /** La caja de escribir en su sitio, con el botón azul y Cancelar debajo. */
    private void editor(Columna col, int dx, int minRows, String ok, String tip) {
        int w = col.w - dx;
        int h = area.height(w, minRows);
        col.add(h + 5, (c, x, y) -> drawArea(c, x + dx, y, w, minRows));
        col.add(22, (c, x, y) -> {
            int gw = font.width(ok) + 20, cw = font.width("Cancelar") + 16;
            blue(c, x + dx, y, gw, 17, ok, pmx, pmy, this::saveEdit);
            pill(c, x + dx + gw + 5, y, cw, 17, "Cancelar", pmx, pmy, this::cancelEdit);
            int tx = x + dx + gw + cw + 13;
            c.text(font, Theme428.ellipsize(font, tip, x + dx + w - tx), tx, y + 5, Theme428.TEXT_MUTED, false);
        });
        col.gap(4);
    }

    private void drawArea(GuiGraphicsExtractor c, int x, int y, int w, int minRows) {
        area.draw(c, x, y, w, minRows, BLUE);
        areaDrawn = true;
    }

    // ------------------------------------------------ edición en el sitio

    private boolean editing() { return edit != null && modal != null && canWrite(); }

    private boolean editDirty() { return editing() && !area.value().equals(editOriginal); }

    private void startEdit(Edit kind, String extra, String value) {
        if (!canWrite() || modal == null) return;
        menu = null;
        edit = kind;
        editExtra = extra;
        editOriginal = value;
        area.setMaxLength(kind == Edit.DESCRIPCION || kind == Edit.COMENTARIO ? 16000 : 512);
        area.setPlaceholder(switch (kind) {
            case TITULO -> "Título de la tarjeta";
            case DESCRIPCION -> "Añade una descripción más detallada…";
            case COMENTARIO -> "Escribe un comentario…";
            case ITEM -> "Añade un elemento";
            case CHECKLIST -> "Nombre de la checklist";
        });
        area.setValue(value);
        if (kind == Edit.CHECKLIST) area.selectAll();
        if (field.isFocused()) field.setFocused(false);
        setFocused(null);
        followCursor = true;
    }

    private void cancelEdit() {
        edit = null;
        areaPressed = false;
    }

    /** Guarda lo escrito; «Añadir un elemento» se queda abierto para seguir añadiendo. */
    private void saveEdit() {
        Edit e = edit;
        Tablero.Tarjeta card = modal;
        if (e == null || card == null) {
            edit = null;
            return;
        }
        String id = card.id();
        boolean multi = e == Edit.DESCRIPCION || e == Edit.COMENTARIO;
        String v = multi ? area.value().strip() : area.value().replace('\n', ' ').strip();
        switch (e) {
            case TITULO -> {
                if (v.isEmpty()) setFooter("El título no puede quedar vacío.", true);
                else if (!v.equals(card.name())) cambiar(new Cambio.Renombrar(id, v));
            }
            case DESCRIPCION -> {
                if (!v.equals(card.desc().strip())) cambiar(new Cambio.Describir(id, v));
            }
            case COMENTARIO -> {
                if (!v.isEmpty()) {
                    Tablero t = cache().state().tablero();
                    cambiar(new Cambio.Comentar(id, v, t == null ? playerName() : yo(t).nombre()));
                }
            }
            case ITEM -> {
                if (!v.isEmpty()) {
                    cambiar(new Cambio.NuevoItem(id, editExtra, v));
                    area.setValue("");
                    editOriginal = "";
                    followCursor = true;
                    return;
                }
            }
            case CHECKLIST -> {
                if (!v.isEmpty()) cambiar(new Cambio.NuevaChecklist(id, v));
            }
        }
        cancelEdit();
    }

    // ------------------------------------------------ propiedades (arriba del contenido)

    /** Una propiedad de la tarjeta: su nombre a la izquierda y lo suyo a la derecha. */
    private record Grupo(String label, int w, int h, Pintor pintor) {}

    /** Las propiedades en filas nombre / valor; las vacías se pueden rellenar desde su hueco. */
    private void layoutFilas(Tablero t, Tablero.Tarjeta card, Columna col) {
        int lw = 84;
        for (Grupo g : grupos(t, card, col.w - lw)) {
            int h = Math.max(18, g.h());
            col.add(h + 7, (c, x, y) -> {
                c.text(font, Theme428.ellipsize(font, g.label(), lw - 8), x, y + 5, LABEL, false);
                g.pintor().draw(c, x + lw, y);
            });
        }
        col.gap(10);
    }

    /** «Vacío»; al pasar el ratón, «+ Añadir». */
    private Grupo vacio(String label, @Nullable Anclado act) {
        int w = font.width("+ Añadir") + 14;
        return new Grupo(label, w, 18, (c, x, y) -> {
            boolean hover = act != null && over(x, y, w, 18, pmx, pmy);
            if (hover) c.fill(x, y, x + w, y + 18, PILL_HOVER);
            c.text(font, hover ? "+ Añadir" : "Vacío", x + 7, y + 5, hover ? Theme428.TEXT_PRIMARY : Theme428.TEXT_MUTED, false);
            if (act != null) hits.add(new Hit(x, y, w, 18, () -> act.run(x, y)));
        });
    }

    private List<Grupo> grupos(Tablero t, Tablero.Tarjeta card, int w) {
        boolean write = canWrite();
        String id = card.id();
        List<Grupo> grupos = new ArrayList<>();
        boolean dentro = !t.yo().isEmpty() && card.miembros().stream().anyMatch(m -> m.id().equals(t.yo()));
        Tablero.Miembro yo = write && !t.yo().isEmpty() && !dentro ? yo(t) : null;
        if (!card.miembros().isEmpty() || write) {
            List<Tablero.Miembro> ms = card.miembros();
            int gw = Math.min(w, ms.size() * 23 + (write ? 18 : 0));
            String unir = "Unirme";
            grupos.add(new Grupo("Miembros", gw, 18, (c, x, y) -> {
                int px = x;
                for (Tablero.Miembro m : ms) {
                    if (px + 20 > x + gw - (write ? 18 : 0)) break;
                    if (write) {
                        if (over(px - 1, y, 22, 18, pmx, pmy)) c.fill(px - 1, y, px + 21, y + 18, PILL_HOVER);
                        hits.add(new Hit(px - 1, y, 22, 18, () -> openMenu("Miembros", x, y + 19, tb -> opcionesMiembros(tb, id))));
                    }
                    avatar(c, m, px, y + 3);
                    px += 23;
                }
                if (write) plus(c, px, y, "Miembros", tb -> opcionesMiembros(tb, id));
                if (yo != null && px + 24 + font.width(unir) + 14 <= x + w) {
                    pill(c, px + 24, y, font.width(unir) + 14, 18, unir, pmx, pmy, () -> cambiar(new Cambio.Asignar(id, yo, true)));
                }
            }));
        } else {
            grupos.add(new Grupo("Miembros", 20, 18, (c, x, y) -> c.text(font, "Nadie", x + 7, y + 5, Theme428.TEXT_MUTED, false)));
        }
        if (!card.etiquetas().isEmpty()) {
            List<List<Tablero.Etiqueta>> filas = new ArrayList<>();
            List<Tablero.Etiqueta> fila = new ArrayList<>();
            int filaW = 0, gw = 0, max = w - (write ? 21 : 0);
            for (Tablero.Etiqueta l : card.etiquetas()) {
                int lw = chipW(l, max);
                if (!fila.isEmpty() && filaW + lw > max) {
                    filas.add(fila);
                    gw = Math.max(gw, filaW - 3);
                    fila = new ArrayList<>();
                    filaW = 0;
                }
                fila.add(l);
                filaW += lw + 3;
            }
            filas.add(fila);
            gw = Math.max(gw, filaW - 3) + (write ? 21 : 0);
            int h = filas.size() * 21 - 3;
            grupos.add(new Grupo("Etiquetas", gw, h, (c, x, y) -> {
                int py = y, lastX = x;
                for (List<Tablero.Etiqueta> f : filas) {
                    int px = x;
                    for (Tablero.Etiqueta l : f) {
                        int color = labelColor(l.color()), lw = chipW(l, max);
                        boolean hover = write && over(px, py, lw, 18, pmx, pmy);
                        c.fill(px, py, px + lw, py + 18, hover ? Theme428.lerpColor(color, 0xFFFFFFFF, 0.15f) : color);
                        if (!l.name().isEmpty()) c.text(font, Theme428.ellipsize(font, l.name(), lw - 8), px + 5, py + 5, textOn(color), false);
                        if (write) hits.add(new Hit(px, py, lw, 18, () -> openMenu("Etiquetas", x, y + h + 1, tb -> opcionesEtiquetas(tb, id))));
                        px += lw + 3;
                    }
                    lastX = px;
                    py += 21;
                }
                if (write) plus(c, lastX, py - 21, "Etiquetas", tb -> opcionesEtiquetas(tb, id));
            }));
        } else {
            grupos.add(vacio("Etiquetas", write ? (x, y) -> openMenu("Etiquetas", x, y + 19, tb -> opcionesEtiquetas(tb, id)) : null));
        }
        if (card.start() != null) {
            String s = fecha(card.start(), DAY);
            grupos.add(new Grupo("Inicio", font.width(s) + 14, 18, (c, x, y) -> {
                c.fill(x, y, x + font.width(s) + 14, y + 18, PILL);
                c.text(font, s, x + 7, y + 5, Theme428.TEXT_PRIMARY, false);
            }));
        }
        if (card.due() != null) {
            String f = fecha(card.due(), DUE);
            String estado = null;
            int color = 0;
            Instant now = Instant.now();
            if (card.dueComplete()) { estado = "Completada"; color = GREEN; }
            else if (card.due().isBefore(now)) { estado = "Vencida"; color = RED; }
            else if (card.due().isBefore(now.plusSeconds(86_400))) { estado = "Vence pronto"; color = WARN; }
            String e = estado;
            int ec = color;
            int bw = font.width(f) + 14 + (e == null ? 0 : font.width(e) + 12) + (write ? 12 : 0);
            int gw = Math.min(w, bw + (write ? 19 : 0));
            boolean hecho = card.dueComplete();
            grupos.add(new Grupo("Vencimiento", gw, 18, (c, x, y) -> {
                int bx = x;
                if (write) {
                    // La casilla marca la fecha como cumplida sin abrir nada.
                    boolean hover = over(x, y + 3, 12, 12, pmx, pmy);
                    c.fill(x, y + 3, x + 12, y + 15, hecho ? GREEN : hover ? Theme428.TEXT_SECONDARY : Theme428.BORDER_BRIGHT);
                    if (!hecho) c.fill(x + 1, y + 4, x + 11, y + 14, MODAL_BG);
                    else c.text(font, "✔", x + 3, y + 5, textOn(GREEN), false);
                    hits.add(new Hit(x, y + 3, 12, 12, () -> cambiar(new Cambio.Completar(id, !hecho))));
                    bx += 19;
                }
                int fx = bx;
                pill(c, bx, y, bw, 18, "", pmx, pmy, write ? () -> openMenu("Vencimiento", fx, y + 19, tb -> opcionesFechas(tb, id)) : null);
                c.text(font, f, bx + 7, y + 5, Theme428.TEXT_PRIMARY, false);
                int px = bx + 7 + font.width(f) + 6;
                if (e != null) {
                    c.fill(px, y + 4, px + font.width(e) + 6, y + 14, ec);
                    c.text(font, e, px + 3, y + 5, textOn(ec), false);
                }
                if (write) c.text(font, "▾", bx + bw - 10, y + 5, Theme428.TEXT_SECONDARY, false);
            }));
        } else {
            grupos.add(vacio("Vencimiento", write ? (x, y) -> openMenu("Vencimiento", x, y + 19, tb -> opcionesFechas(tb, id)) : null));
        }
        // Campos personalizados del tablero, como un grupo más.
        for (Tablero.Campo campo : card.campos()) {
            String v = Theme428.ellipsize(font, campo.valor().isBlank() ? "—" : campo.valor(), Math.min(w, 200) - 14);
            int gw = Math.max(font.width(campo.nombre()), font.width(v) + 14);
            grupos.add(new Grupo(Theme428.ellipsize(font, campo.nombre(), Math.min(w, 200)), Math.min(w, gw), 18, (c, x, y) -> {
                c.fill(x, y, x + font.width(v) + 14, y + 18, PILL);
                c.text(font, v, x + 7, y + 5, Theme428.TEXT_PRIMARY, false);
            }));
        }
        // Tareas: cuánto se ha hecho de todas las checklists.
        if (!card.checklists().isEmpty()) {
            int total = 0;
            long hechos = 0;
            for (Tablero.Checklist k : card.checklists()) {
                total += k.items().size();
                hechos += k.hechos();
            }
            int pct = total == 0 ? 0 : (int) (hechos * 100 / total);
            String n = hechos + "/" + total;
            int bw = Math.max(40, Math.min(120, w - font.width(n) - 40));
            grupos.add(new Grupo("Tareas", w, 18, (c, x, y) -> {
                if (ampliada && over(x, y, bw + font.width(n) + 10, 18, pmx, pmy)) c.fill(x, y, x + bw + font.width(n) + 10, y + 18, 0x12FFFFFF);
                if (ampliada) hits.add(new Hit(x, y, bw + font.width(n) + 10, 18, () -> irA(Pestana.TAREAS)));
                c.fill(x + 7, y + 7, x + 7 + bw - 7, y + 11, BAR_BG);
                c.fill(x + 7, y + 7, x + 7 + (bw - 7) * pct / 100, y + 11, pct == 100 ? GREEN : BLUE);
                c.text(font, n, x + bw + 5, y + 5, Theme428.TEXT_SECONDARY, false);
                if (write) plus(c, x + bw + font.width(n) + 12, y, this::nuevaChecklist);
            }));
        } else {
            grupos.add(vacio("Tareas", write ? (x, y) -> nuevaChecklist() : null));
        }
        return grupos;
    }

    /** Botoncito «+» que abre un desplegable debajo. */
    private void plus(GuiGraphicsExtractor c, int x, int y, String title, Function<Tablero, @Nullable List<Opcion>> fn) {
        pill(c, x, y, 18, 18, "+", pmx, pmy, () -> openMenu(title, x, y + 19, fn));
    }

    private void plus(GuiGraphicsExtractor c, int x, int y, Runnable action) {
        pill(c, x, y, 18, 18, "+", pmx, pmy, action);
    }

    // ---------------------------------------------------------------- desplegables

    private void openMenu(String title, int x, int y, Function<Tablero, @Nullable List<Opcion>> fn) {
        menu = fn;
        menuScroll = 0;
        menuTitle = title;
        menuAnchorX = x;
        menuAnchorY = y;
    }

    private @Nullable List<Opcion> opcionesMiembros(Tablero t, String id) {
        Tablero.Tarjeta card = t.tarjeta(id);
        if (card == null) return null;
        List<Tablero.Miembro> todos = new ArrayList<>(t.miembros());
        if (todos.isEmpty() && !t.yo().isEmpty()) todos.add(yo(t));
        List<Opcion> out = new ArrayList<>();
        for (Tablero.Miembro m : todos) {
            boolean dentro = card.miembros().stream().anyMatch(x -> x.id().equals(m.id()));
            String label = nombre(m) + (m.id().equals(t.yo()) ? " (tú)" : "");
            out.add(new Opcion(label, 0, dentro, () -> cambiar(new Cambio.Asignar(id, m, !dentro)), true, m));
        }
        return out;
    }

    private @Nullable List<Opcion> opcionesEtiquetas(Tablero t, String id) {
        Tablero.Tarjeta card = t.tarjeta(id);
        if (card == null) return null;
        List<Opcion> out = new ArrayList<>();
        for (Tablero.Etiqueta l : t.etiquetas()) {
            boolean puesta = card.etiquetas().stream().anyMatch(x -> x.id().equals(l.id()));
            String label = l.name().isEmpty() ? "(sin nombre)" : l.name();
            out.add(new Opcion(label, labelColor(l.color()), puesta, () -> cambiar(new Cambio.Etiquetar(id, l, !puesta)), true));
        }
        return out;
    }

    private @Nullable List<Opcion> opcionesFechas(Tablero t, String id) {
        Tablero.Tarjeta card = t.tarjeta(id);
        if (card == null) return null;
        ZoneId zone = ZoneId.systemDefault();
        LocalDate hoy = LocalDate.now(zone);
        LocalTime hora = LocalTime.of(18, 0);
        List<Opcion> out = new ArrayList<>();
        out.add(new Opcion("Hoy, 18:00", 0, false, () -> cambiar(new Cambio.Vencer(id, hoy.atTime(hora).atZone(zone).toInstant())), false));
        out.add(new Opcion("Mañana, 18:00", 0, false, () -> cambiar(new Cambio.Vencer(id, hoy.plusDays(1).atTime(hora).atZone(zone).toInstant())), false));
        out.add(new Opcion("En una semana", 0, false, () -> cambiar(new Cambio.Vencer(id, hoy.plusWeeks(1).atTime(hora).atZone(zone).toInstant())), false));
        if (card.due() != null) {
            out.add(new Opcion("Completada", 0, card.dueComplete(), () -> cambiar(new Cambio.Completar(id, !card.dueComplete())), true));
            out.add(new Opcion("Quitar la fecha", RED, false, () -> cambiar(new Cambio.Vencer(id, null)), false));
        }
        return out;
    }

    private @Nullable List<Opcion> opcionesMover(Tablero t, String id) {
        Tablero.Lista aqui = t.listaDe(id);
        if (aqui == null) return null;
        List<Opcion> out = new ArrayList<>();
        for (Tablero.Lista l : t.listas()) {
            boolean es = l.id().equals(aqui.id());
            out.add(new Opcion(l.name(), 0, es, es ? () -> {} : () -> cambiar(Cambio.Mover.a(t, id, l.id(), 0)), false));
        }
        return out;
    }

    private List<Opcion> opcionesArchivar(String id) {
        return List.of(
            new Opcion("Sí, archivarla", RED, false, () -> {
                cambiar(new Cambio.Archivar(id));
                if (modal != null && modal.id().equals(id)) closeModal();
                setFooter("Tarjeta archivada. Se puede devolver desde Trello.", false);
            }, false),
            new Opcion("No", 0, false, () -> {}, false));
    }

    /** Menú «⋯» de la tarjeta abierta: lo que no se usa a menudo. */
    private @Nullable List<Opcion> opcionesTarjeta(Tablero t, String id) {
        Tablero.Tarjeta card = t.tarjeta(id);
        if (card == null) return null;
        List<Opcion> out = new ArrayList<>();
        if (!t.yo().isEmpty()) {
            boolean dentro = card.miembros().stream().anyMatch(m -> m.id().equals(t.yo()));
            Tablero.Miembro yo = yo(t);
            out.add(new Opcion(dentro ? "Salir de la tarjeta" : "Unirme", 0, false, () -> cambiar(new Cambio.Asignar(id, yo, !dentro)), false));
        }
        int ax = menuX, ay = menuY;
        out.add(new Opcion("Mover a…", 0, false, () -> openMenu("Mover a…", ax, ay, tb -> opcionesMover(tb, id)), true));
        if (card.url().startsWith("https://trello.com/") && minecraft != null) {
            out.add(new Opcion("Copiar el enlace", 0, false, () -> {
                minecraft.keyboardHandler.setClipboard(card.url());
                setFooter("Enlace de la tarjeta copiado.", false);
            }, false));
        }
        out.add(new Opcion("Archivar…", 0, false, () -> openMenu("¿Archivar la tarjeta?", ax, ay, tb -> opcionesArchivar(id)), true));
        return out;
    }

    /** Menú del clic derecho sobre una tarjeta del Tablero. */
    private @Nullable List<Opcion> opcionesRapidas(Tablero t, String id) {
        Tablero.Tarjeta card = t.tarjeta(id);
        Tablero.Lista lista = t.listaDe(id);
        if (card == null || lista == null) return null;
        List<Opcion> out = new ArrayList<>();
        out.add(new Opcion("Abrir la tarjeta", 0, false, () -> openCard(card, lista.name()), false));
        if (!t.yo().isEmpty()) {
            boolean dentro = card.miembros().stream().anyMatch(m -> m.id().equals(t.yo()));
            Tablero.Miembro yo = yo(t);
            out.add(new Opcion(dentro ? "Salir de la tarjeta" : "Unirme", 0, false, () -> cambiar(new Cambio.Asignar(id, yo, !dentro)), false));
        }
        int ax = menuX, ay = menuY;
        out.add(new Opcion("Etiquetas…", 0, false, () -> openMenu("Etiquetas", ax, ay, tb -> opcionesEtiquetas(tb, id)), true));
        out.add(new Opcion("Miembros…", 0, false, () -> openMenu("Miembros", ax, ay, tb -> opcionesMiembros(tb, id)), true));
        out.add(new Opcion("Fechas…", 0, false, () -> openMenu("Vencimiento", ax, ay, tb -> opcionesFechas(tb, id)), true));
        out.add(new Opcion("Mover a…", 0, false, () -> openMenu("Mover a…", ax, ay, tb -> opcionesMover(tb, id)), true));
        out.add(new Opcion("Archivar…", 0, false, () -> openMenu("¿Archivar la tarjeta?", ax, ay, tb -> opcionesArchivar(id)), true));
        return out;
    }

    /** El desplegable, encima de todo; lo de debajo no se puede pulsar mientras está abierto. */
    private void drawMenu(GuiGraphicsExtractor c, Tablero t, int mx, int my) {
        List<Opcion> ops = menu == null ? null : menu.apply(t);
        if (ops == null) {
            menu = null;
            return;
        }
        hits.clear();
        tooltip = null;
        int rowH = 15;
        int w = font.width(menuTitle) + 16;
        for (Opcion o : ops) w = Math.max(w, font.width(o.label()) + (o.color() != 0 || o.miembro() != null ? 22 : 8) + 22);
        menuW = Math.max(120, Math.min(w, 240));
        // Si no caben todas, se ven las que caben y la rueda mueve la lista.
        int caben = Math.max(1, (bodyBottom() - bodyTop() - 8 - 24) / rowH);
        int filas = Math.min(Math.max(1, ops.size()), caben);
        menuScroll = Math.max(0, Math.min(menuScroll, ops.size() - filas));
        menuH = 20 + filas * rowH + 4;
        menuX = Math.max(panelX + 6, Math.min(menuAnchorX, panelX + panelW - 6 - menuW));
        menuY = menuAnchorY + menuH > bodyBottom() - 4 ? Math.max(bodyTop() + 4, menuAnchorY - menuH - 18) : menuAnchorY;
        c.fill(menuX + 3, menuY + 3, menuX + menuW + 3, menuY + menuH + 3, 0x60000000);
        Theme428.drawCard(c, menuX, menuY, menuW, menuH, 0xFF1D1D24, Theme428.BORDER_BRIGHT);
        c.text(font, Theme428.ellipsize(font, menuTitle, menuW - 30), menuX + 8, menuY + 6, Theme428.TEXT_MUTED, false);
        button(c, menuX + menuW - 16, menuY + 3, 13, 13, "×", false, mx, my, () -> menu = null);
        if (ops.isEmpty()) c.text(font, "Nada que elegir.", menuX + 8, menuY + 22, Theme428.TEXT_MUTED, false);
        int y = menuY + 20;
        if (menuScroll > 0) c.text(font, "▲", menuX + menuW - 30, menuY + 6, Theme428.TEXT_MUTED, false);
        if (menuScroll + filas < ops.size()) c.text(font, "▼", menuX + menuW - 42, menuY + 6, Theme428.TEXT_MUTED, false);
        for (Opcion o : ops.subList(menuScroll, Math.min(ops.size(), menuScroll + filas))) {
            boolean hover = over(menuX + 2, y, menuW - 4, rowH, mx, my);
            if (hover) c.fill(menuX + 2, y, menuX + menuW - 2, y + rowH, 0x28FFFFFF);
            int tx = menuX + 8;
            if (o.color() != 0) {
                c.fill(tx, y + 3, tx + 16, y + 11, o.color());
                tx += 22;
            } else if (o.miembro() != null) {
                pmx = mx;
                pmy = my;
                avatar(c, o.miembro(), tx - 2, y + 1, 13);
                tx += 22;
            }
            c.text(font, Theme428.ellipsize(font, o.label(), menuX + menuW - 22 - tx), tx, y + 4,
                o.marcada() ? Theme428.TEXT_PRIMARY : Theme428.TEXT_SECONDARY, false);
            if (o.marcada()) c.text(font, "✔", menuX + menuW - 14, y + 4, GREEN, false);
            hits.add(new Hit(menuX + 2, y, menuW - 4, rowH, () -> {
                if (!o.sigue()) menu = null;
                o.action().run();
            }));
            y += rowH;
        }
    }

    // ---------------------------------------------------------------- arrastrar

    /** La tarjeta que se arrastra, siguiendo al ratón por encima del Tablero. */
    private void drawGhost(GuiGraphicsExtractor c, Ranura r, int mx, int my) {
        int x = mx - (int) (cogidaX - r.x()), y = my - (int) (cogidaY - r.y());
        c.fill(x + 3, y + 4, x + r.w() + 3, y + r.h() + 4, 0x70000000);
        pmx = pmy = Integer.MIN_VALUE / 2;
        drawCardBox(c, r.card(), x, y, r.w(), r.h(), true);
    }

    private @Nullable Ranura ranuraEn(double mx, double my) {
        for (Ranura r : ranuras) {
            if (mx >= r.x() && mx < r.x() + r.w() && my >= r.hy() && my < r.hb()) return r;
        }
        return null;
    }

    /** Suelta la tarjeta arrastrada donde marca la línea azul. */
    private void soltar() {
        Ranura r = cogida;
        String lista = sueltaLista;
        int indice = sueltaIndice;
        cogida = null;
        arrastrando = false;
        if (r == null || lista == null || indice < 0) return;
        Tablero t = cache().state().tablero();
        if (t == null || t.tarjeta(r.card().id()) == null) return;
        if (lista.equals(r.lista()) && indice == r.indice()) return; // donde estaba
        cambiar(Cambio.Mover.a(t, r.card().id(), lista, indice));
    }

    /** La ventanita para escribir, encima de todo; lo de debajo no se puede pulsar mientras. */
    private boolean drawPrompt(GuiGraphicsExtractor c, int mx, int my, float delta) {
        hits.clear();
        tooltip = null;
        c.fill(panelX + 1, bodyTop(), panelX + panelW - 1, bodyBottom(), 0x90000000);
        promptW = Math.min(440, panelW - 60);
        promptH = 74;
        promptX = panelX + (panelW - promptW) / 2;
        promptY = bodyTop() + (bodyBottom() - bodyTop() - promptH) / 2;
        Theme428.drawCard(c, promptX, promptY, promptW, promptH, 0xFF16161B, Theme428.BORDER_BRIGHT);
        int x = promptX + 12, fw = promptW - 24;
        FormattedCharSequence title = Component.literal(Theme428.ellipsize(font, promptTitle, fw)).withStyle(ChatFormatting.BOLD).getVisualOrderText();
        c.text(font, title, x, promptY + 10, Theme428.TEXT_PRIMARY, false);
        int fy = promptY + 24;
        field.setBoxBounds(x, fy, fw, 20);
        field.renderBox(c, x, fy, fw, 20, mx, my, delta);
        if (!field.isFocused()) { setFocused(field); field.setFocused(true); }
        int by = fy + 26;
        String ok = prompt == Prompt.CREAR ? "Crear" : "Guardar";
        int gw = font.width(ok) + 20, cw = font.width("Cancelar") + 16;
        primaryAt(c, promptX + promptW - 12 - gw, by - 2, gw, ok, mx, my, this::submitPrompt);
        button(c, promptX + promptW - 12 - gw - 6 - cw, by, cw, 16, "Cancelar", false, mx, my, () -> prompt = null);
        String who = "Se hace con tu cuenta de Trello.";
        c.text(font, who, x, by + 4, Theme428.TEXT_MUTED, false);
        return true;
    }

    private int chipW(Tablero.Etiqueta l, int max) {
        return l.name().isEmpty() ? 26 : Math.min(max, font.width(l.name()) + 10);
    }

    private record Jugador(String uuid, String nick) {}

    /**
     * El jugador que es este miembro de Trello: el de su Vínculo o, si no tiene, el conectado que se
     * llama igual. Null si no se sabe.
     */
    private @Nullable Jugador jugadorDe(String miembro, String nombre) {
        var online = minecraft == null || minecraft.getConnection() == null ? null : minecraft.getConnection();
        Jugador desconectado = null;
        for (TableroCliente428.Vinculo v : TableroCliente428.vinculos()) {
            boolean suyo = miembro.isEmpty() ? v.nombre().equalsIgnoreCase(nombre) : v.trello().equals(miembro);
            if (!suyo) continue;
            var info = online == null ? null : online.getPlayerInfo(java.util.UUID.fromString(v.uuid()));
            if (info != null) return new Jugador(v.uuid(), info.getProfile().name());
            if (desconectado == null) desconectado = new Jugador(v.uuid(), v.nombre());
        }
        if (desconectado != null || online == null) return desconectado;
        for (var info : online.getOnlinePlayers()) {
            if (!info.getProfile().name().equalsIgnoreCase(nombre)) continue;
            String uuid = info.getProfile().id().toString();
            // Si ese jugador está vinculado a otro miembro, solo se llaman igual.
            boolean deOtro = !miembro.isEmpty() && TableroCliente428.vinculos().stream().anyMatch(v -> v.uuid().equals(uuid));
            return deOtro ? null : new Jugador(uuid, info.getProfile().name());
        }
        return null;
    }

    private void cara(GuiGraphicsExtractor c, Jugador j, int x, int y, int size) {
        PlayerFaces.draw(c, j.nick(), j.uuid(), x, y, size);
        if (over(x, y, size, size, pmx, pmy)) tooltip = j.nick();
    }

    private void avatar(GuiGraphicsExtractor c, Tablero.Miembro m, int x, int y) {
        avatar(c, m, x, y, 16);
    }

    /** La cara del jugador, centrada en una caja de 20×12, o las iniciales si no se sabe quién es. */
    private void avatar(GuiGraphicsExtractor c, Tablero.Miembro m, int x, int y, int size) {
        String nombre = nombre(m), iniciales = m.iniciales();
        Jugador j = jugadorDe(m.id(), nombre);
        if (j != null) {
            cara(c, j, x + (20 - size) / 2, y + 6 - size / 2, size);
            return;
        }
        String[] palette = {"blue", "green", "purple", "orange", "pink", "sky", "lime", "red"};
        int color = Theme428.lerpColor(labelColor(palette[Math.floorMod(nombre.hashCode(), palette.length)]), 0xFF000000, 0.25f);
        c.fill(x, y, x + 20, y + 12, color);
        String ini = Theme428.ellipsize(font, iniciales.isEmpty() ? "?" : iniciales, 18);
        c.text(font, ini, x + (20 - font.width(ini)) / 2, y + 2, textOn(color), false);
    }

    private static String iniciales(String nombre) {
        StringBuilder sb = new StringBuilder();
        for (String p : nombre.strip().split("\\s+")) {
            if (!p.isEmpty() && sb.length() < 2) sb.appendCodePoint(Character.toUpperCase(p.codePointAt(0)));
        }
        return sb.toString();
    }

    // ------------------------------------------------ contenido (panel izquierdo)

    private void layoutDescripcion(Tablero.Tarjeta card, Columna col) {
        int w = col.w;
        boolean write = canWrite();
        String desc = card.desc();
        boolean editando = edit == Edit.DESCRIPCION;
        col.gap(4);
        heading(col, "≡", "Descripción", null, write && !editando && !desc.isBlank() ? "Editar" : null,
            () -> startEdit(Edit.DESCRIPCION, "", desc));
        if (editando) {
            editor(col, 0, 6, "Guardar", "Ctrl+Enter para guardar  ·  Esc para cancelar");
        } else if (desc.isBlank() && write) {
            col.add(42, (c, x, y) -> {
                boolean hover = over(x, y, w, 36, pmx, pmy);
                c.fill(x, y, x + w, y + 36, hover ? PILL_HOVER : PILL);
                c.text(font, "Añade una descripción más detallada…", x + 9, y + 8, Theme428.TEXT_SECONDARY, false);
                hits.add(new Hit(x, y, w, 36, () -> startEdit(Edit.DESCRIPCION, "", "")));
            });
        } else if (desc.isBlank()) {
            col.add(LINE_H + 4, (c, x, y) -> c.text(font, "Sin descripción.", x, y, Theme428.TEXT_MUTED, false));
        } else {
            // Se pulsa el texto para editarlo, como en Trello.
            List<GuideMarkdown.Line> lines = GuideMarkdown.render(font, desc.strip(), w - 10, "", 0, false).lines();
            int h = lines.size() * MD_LINE_H + 8;
            col.add(h + 2, (c, x, y) -> {
                if (write) {
                    if (over(x - 5, y, w + 5, h, pmx, pmy)) c.fill(x - 5, y, x + w, y + h, 0x12FFFFFF);
                    hits.add(new Hit(x - 5, y, w + 5, h, () -> startEdit(Edit.DESCRIPCION, "", desc)));
                }
                drawMd(c, lines, x, y + 4, w - 10);
            });
        }
    }

    private void layoutAdjuntos(Tablero.Tarjeta card, Columna col) {
        int w = col.w;
        if (!card.adjuntos().isEmpty()) {
            col.gap(16);
            heading(col, "⛓", "Adjuntos", String.valueOf(card.adjuntos().size()));
            for (Tablero.Adjunto a : card.adjuntos()) {
                String name = a.name().isBlank() ? a.url() : a.name();
                String host = host(a.url());
                String sub = host + (a.fecha() != null ? (host.isEmpty() ? "" : " · ") + "añadido " + fecha(a.fecha(), DAY) : "");
                String tipo = tipo(name, host);
                boolean web = a.url().startsWith("https://");
                col.add(30, (c, x, y) -> {
                    if (web) {
                        if (over(x - 4, y - 1, w + 4, 28, pmx, pmy)) c.fill(x - 4, y - 1, x + w, y + 27, 0x12FFFFFF);
                        hits.add(new Hit(x - 4, y - 1, w + 4, 28, () -> Blaze3D.openUri(URI.create(a.url()))));
                    }
                    c.fill(x, y + 1, x + 40, y + 25, PILL);
                    c.text(font, tipo, x + (40 - font.width(tipo)) / 2, y + 9, Theme428.TEXT_PRIMARY, false);
                    c.text(font, Theme428.ellipsize(font, name, w - 48), x + 48, y + 3, Theme428.TEXT_PRIMARY, false);
                    c.text(font, Theme428.ellipsize(font, sub, w - 48), x + 48, y + 14, LABEL, false);
                });
            }
        }
    }

    private void layoutChecklists(Tablero.Tarjeta card, Columna col) {
        int w = col.w;
        boolean write = canWrite();
        for (Tablero.Checklist k : card.checklists()) {
            col.gap(16);
            int total = k.items().size();
            long hechos = k.hechos();
            heading(col, "☑", k.name(), total == 0 ? null : hechos + "/" + total);
            int pct = total == 0 ? 0 : (int) (hechos * 100 / total);
            col.add(16, (c, x, y) -> {
                String p = pct + "%";
                c.text(font, p, x, y + 1, LABEL, false);
                int bx = x + 28, bw = w - 28;
                c.fill(bx, y + 3, bx + bw, y + 7, BAR_BG);
                c.fill(bx, y + 3, bx + bw * pct / 100, y + 7, pct == 100 ? GREEN : BLUE);
            });
            for (Tablero.Item item : k.items()) {
                List<FormattedCharSequence> lines = font.split(Component.literal(item.name()), w - 16);
                String quien = item.miembro();
                boolean meta = quien != null || item.due() != null;
                int h = Math.max(1, lines.size()) * LINE_H + (meta ? LINE_H : 0) + 6;
                col.add(h, (c, x, y) -> {
                    if (write && !item.id().isEmpty()) {
                        if (over(x - 4, y - 2, w + 4, h - 1, pmx, pmy)) c.fill(x - 4, y - 2, x + w, y + h - 3, 0x16FFFFFF);
                        hits.add(new Hit(x - 4, y - 2, w + 4, h - 1,
                            () -> cambiar(new Cambio.MarcarItem(card.id(), item.id(), !item.hecho()))));
                    }
                    // Casilla: verde y rellena si está hecho.
                    if (item.hecho()) c.fill(x, y, x + 10, y + 10, GREEN);
                    else {
                        c.fill(x, y, x + 10, y + 10, Theme428.TEXT_MUTED);
                        c.fill(x + 1, y + 1, x + 9, y + 9, MODAL_BG);
                    }
                    if (item.hecho()) c.text(font, "✔", x + 2, y + 2, 0xFF101014, false);
                    int ty = y + 1;
                    for (FormattedCharSequence l : lines) {
                        c.text(font, l, x + 16, ty, item.hecho() ? Theme428.TEXT_MUTED : Theme428.TEXT_PRIMARY, false);
                        ty += LINE_H;
                    }
                    if (lines.isEmpty()) ty += LINE_H;
                    if (meta) {
                        int px = x + 16;
                        if (quien != null) {
                            String q = "@" + quien;
                            c.text(font, Theme428.ellipsize(font, q, w - 16), px, ty, Theme428.TEXT_SECONDARY, false);
                            px += font.width(q) + 8;
                        }
                        if (item.due() != null) {
                            boolean late = !item.hecho() && item.due().isBefore(Instant.now());
                            c.text(font, "⌚ " + fecha(item.due(), DAY), px, ty, late ? RED : LABEL, false);
                        }
                    }
                });
            }
            // Una checklist recién creada aún no tiene id de Trello: hasta releer no admite elementos.
            if (write && !k.id().isEmpty()) {
                String kid = k.id();
                if (edit == Edit.ITEM && editExtra.equals(kid)) {
                    col.gap(2);
                    editor(col, 16, 1, "Añadir", "Enter añade y sigue  ·  Esc para terminar");
                } else {
                    String l = "+ Añadir un elemento";
                    col.add(24, (c, x, y) -> pill(c, x + 16, y + 3, font.width(l) + 16, 17, l, pmx, pmy, () -> startEdit(Edit.ITEM, kid, "")));
                }
            }
        }
    }

    // ------------------------------------------------ comentarios y actividad (panel derecho)

    private void layoutComentarios(Tablero t, Tablero.Tarjeta card, Columna col) {
        int w = col.w;
        boolean write = canWrite();
        heading(col, "✉", "Comentarios y actividad", card.comentarios().isEmpty() ? null : String.valueOf(card.comentarios().size()));
        col.gap(2);
        if (write) {
            Tablero.Miembro yo = t.yo().isEmpty() ? null : yo(t);
            if (edit == Edit.COMENTARIO) {
                if (yo != null) col.add(0, (c, x, y) -> avatar(c, yo, x, y + 5));
                editor(col, 26, 3, "Guardar", "Ctrl+Enter para guardar");
            } else {
                col.add(30, (c, x, y) -> {
                    if (yo != null) avatar(c, yo, x, y + 5);
                    boolean hover = over(x + 26, y, w - 26, 22, pmx, pmy);
                    c.fill(x + 26, y, x + w, y + 22, hover ? PILL_HOVER : PILL);
                    c.text(font, Theme428.ellipsize(font, "Escribe un comentario…", w - 40), x + 33, y + 7, Theme428.TEXT_SECONDARY, false);
                    hits.add(new Hit(x + 26, y, w - 26, 22, () -> startEdit(Edit.COMENTARIO, "", "")));
                });
            }
            col.gap(6);
        }
        if (card.comentarios().isEmpty()) {
            col.add(LINE_H + 6, (c, x, y) -> c.text(font, "Aún no hay comentarios.", x, y + 2, Theme428.TEXT_MUTED, false));
        }
        for (Tablero.Comentario com : card.comentarios()) {
            String autor = com.autor().isEmpty() ? "Alguien" : com.autor();
            // El autor es un nombre: el nick si se escribió desde el juego, o el del miembro de Trello.
            Tablero.Miembro quien = t.miembros().stream().filter(m -> nombre(m).equals(autor)).findFirst()
                .orElse(new Tablero.Miembro("", iniciales(autor), autor));
            String cuando = com.fecha() == null ? "" : fecha(com.fecha(), DUE);
            col.add(13, (c, x, y) -> {
                avatar(c, quien, x, y);
                FormattedCharSequence a = Component.literal(Theme428.ellipsize(font, autor, w - 30)).withStyle(ChatFormatting.BOLD).getVisualOrderText();
                c.text(font, a, x + 26, y + 2, Theme428.TEXT_PRIMARY, false);
                int dx = x + 26 + font.width(a) + 6;
                if (dx + font.width(cuando) <= x + w) c.text(font, cuando, dx, y + 2, LABEL, false);
            });
            col.gap(3);
            // Texto del comentario dentro de su globo, a la altura del nombre.
            List<GuideMarkdown.Line> lines = GuideMarkdown.render(font, com.texto().strip(), w - 26 - 14, "", 0, false).lines();
            int h = Math.max(1, lines.size()) * MD_LINE_H + 10;
            col.add(h, (c, x, y) -> {
                c.fill(x + 26, y, x + w, y + h, 0xFF24242C);
                drawMd(c, lines, x + 33, y + 6, w - 26 - 14);
            });
            col.gap(10);
        }
        if (card.actividad() != null) {
            String act = "Última actividad: " + fecha(card.actividad(), DUE);
            col.gap(4);
            col.add(LINE_H, (c, x, y) -> c.text(font, Theme428.ellipsize(font, act, w), x, y, Theme428.TEXT_MUTED, false));
        }
    }

    /** Título de apartado: icono, nombre en negrita y, si hay, un contador. */
    private void heading(Columna col, String icon, String text, @Nullable String count) {
        heading(col, icon, text, count, null, null);
    }

    /** Lo mismo con un botón pequeño a la derecha, como el «Editar» de Trello. */
    private void heading(Columna col, String icon, String text, @Nullable String count, @Nullable String btn, @Nullable Runnable act) {
        int w = col.w;
        int bw = btn == null ? 0 : font.width(btn) + 16;
        col.add(btn == null ? 18 : 22, (c, x, y) -> {
            if (btn != null) pill(c, x + w - bw, y - 4, bw, 17, btn, pmx, pmy, act);
            c.text(font, icon, x, y, Theme428.TEXT_SECONDARY, false);
            String t = Theme428.ellipsize(font, text, w - 18 - bw - (count == null ? 0 : font.width(count) + 8));
            FormattedCharSequence b = Component.literal(t).withStyle(ChatFormatting.BOLD).getVisualOrderText();
            c.text(font, b, x + 16, y, Theme428.TEXT_PRIMARY, false);
            if (count != null) c.text(font, count, x + 16 + font.width(b) + 6, y, LABEL, false);
        });
    }

    private void markdown(Columna col, String md, int dx, int w) {
        List<GuideMarkdown.Line> lines = GuideMarkdown.render(font, md, w - dx, "", 0, false).lines();
        col.add(lines.size() * MD_LINE_H, (c, x, y) -> drawMd(c, lines, x + dx, y, w - dx));
    }

    private void drawMd(GuiGraphicsExtractor c, List<GuideMarkdown.Line> lines, int x, int y, int w) {
        for (GuideMarkdown.Line line : lines) {
            if (line.kind == GuideMarkdown.Kind.RULE) c.fill(x + line.indent, y + 4, x + w, y + 5, Theme428.BORDER_BRIGHT);
            if (line.kind == GuideMarkdown.Kind.CODE) c.fill(x, y - 1, x + w, y + MD_LINE_H - 1, 0xFF0F0F13);
            for (int q = 0; q < line.quote; q++) c.fill(x + q * 8, y - 1, x + q * 8 + 2, y + MD_LINE_H - 1, line.quoteColor);
            for (GuideMarkdown.Seg seg : line.segs) c.text(font, seg.text(), x + seg.x(), y, 0xFFFFFFFF);
            y += MD_LINE_H;
        }
    }

    /** Lo que se pinta en la miniatura del adjunto: su extensión, o LINK si es un enlace. */
    private static String tipo(String name, String host) {
        int dot = name.lastIndexOf('.');
        if (dot > 0 && dot >= name.length() - 5 && dot < name.length() - 1) {
            String ext = name.substring(dot + 1).toUpperCase(Locale.ROOT);
            if (ext.chars().allMatch(Character::isLetterOrDigit)) return ext;
        }
        return host.endsWith("trello.com") ? "FILE" : "LINK";
    }

    private static String nombre(Tablero.Miembro m) {
        return m.nombre().isEmpty() ? m.iniciales() : m.nombre();
    }

    private static String fecha(Instant i, DateTimeFormatter f) {
        return f.format(i.atZone(ZoneId.systemDefault()));
    }

    private static String host(String url) {
        try {
            String h = URI.create(url).getHost();
            return h == null ? "" : h.startsWith("www.") ? h.substring(4) : h;
        } catch (IllegalArgumentException e) {
            return "";
        }
    }

    // ---------------------------------------------------------------- entrada

    @Override
    public boolean mouseClicked(MouseButtonEvent event428, boolean doubleClick428) {
        double mx = event428.x(), my = event428.y();
        int button = MouseButtons428.classic(event428);
        if (menu != null) {
            if (over(menuX, menuY, menuW, menuH, (int) mx, (int) my)) {
                if (button == 0) super.mouseClicked(event428, doubleClick428);
            } else {
                menu = null;
            }
            return true;
        }
        if (prompt != null && button == 0 && !over(promptX, promptY, promptW, promptH, (int) mx, (int) my)) {
            prompt = null;
            return true;
        }
        if (editing() && prompt == null && button == 0) {
            if (area.contains(mx, my)) {
                area.click(mx, my, minecraft != null && minecraft.hasShiftDown());
                areaPressed = true;
                return true;
            }
            // Clic fuera de la caja: el título se guarda; lo demás se cierra si no se ha escrito nada.
            if (hits.stream().noneMatch(h -> h.contains(mx, my))) {
                if (edit == Edit.TITULO) saveEdit();
                else if (!editDirty()) cancelEdit();
                else if (!over(modalX, modalY, modalW, modalH, (int) mx, (int) my)) {
                    setFooter("Guarda o cancela lo que estás escribiendo antes de cerrar la tarjeta.", true);
                    return true;
                }
            }
        }
        if (modal != null && prompt == null && button == 0 && !over(modalX, modalY, modalW, modalH, (int) mx, (int) my)
            && !over(panelX + panelW - 28, panelY + 10, 20, 20, (int) mx, (int) my)) {
            // Con la hoja, pulsar otra tarjeta del Tablero la abre en su lugar.
            Ranura r = ampliada || editing() ? null : ranuraEn(mx, my);
            Tablero t = r == null ? null : cache().state().tablero();
            Tablero.Lista l = t == null ? null : t.listaDe(r.card().id());
            Tablero.Tarjeta card = t == null ? null : t.tarjeta(r.card().id());
            if (l != null && card != null) openCard(card, l.name());
            else closeModal();
            return true;
        }
        if (modal == null && prompt == null && !changingBoard && (button == 0 || button == 1)) {
            Ranura r = ranuraEn(mx, my);
            if (r != null && button == 1) {
                if (canWrite()) {
                    String id = r.card().id();
                    openMenu("Tarjeta", (int) mx, (int) my, tb -> opcionesRapidas(tb, id));
                }
                return true;
            }
            if (r != null && !over(panelX + panelW - 28, panelY + 10, 20, 20, (int) mx, (int) my)) {
                // Se decide al soltar: si no se movió, se abre; si se movió, se arrastra.
                cogida = r;
                cogidaX = mx;
                cogidaY = my;
                arrastrando = false;
                return true;
            }
        }
        if (super.mouseClicked(event428, doubleClick428)) return true;
        if (button == 0 && modal == null && !changingBoard && my >= boardTop && my < boardBottom + 6
            && mx >= panelX && mx < panelX + panelW) {
            dragging = true;
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event428, double dx, double dy) {
        if (areaPressed) {
            area.drag(event428.x(), event428.y());
            return true;
        }
        if (cogida != null) {
            if (!arrastrando && canWrite() && Math.hypot(event428.x() - cogidaX, event428.y() - cogidaY) > 4) arrastrando = true;
            return true;
        }
        if (dragging) {
            boardScroll -= (int) Math.round(dx);
            return true;
        }
        return super.mouseDragged(event428, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event428) {
        if (areaPressed) {
            areaPressed = false;
            area.release();
            return true;
        }
        if (cogida != null) {
            if (arrastrando) soltar();
            else {
                Ranura r = cogida;
                cogida = null;
                Tablero t = cache().state().tablero();
                Tablero.Lista l = t == null ? null : t.listaDe(r.card().id());
                Tablero.Tarjeta card = t == null ? null : t.tarjeta(r.card().id());
                if (l != null && card != null) openCard(card, l.name());
            }
            return true;
        }
        dragging = false;
        return super.mouseReleased(event428);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double h, double v) {
        if (menu != null) {
            menuScroll -= (int) Math.signum(v);
            return true;
        }
        if (prompt != null) return true;
        if (modal != null && (ampliada || mx >= modalX)) {
            if (sideX >= 0 && mx >= sideX) sideScroll -= (int) Math.signum(v) * 24;
            else modalScroll -= (int) Math.signum(v) * 24;
            return true;
        }
        TableroCache.State st = listo() ? cache().state() : null;
        if (st == null || st.tablero() == null || changingBoard) return super.mouseScrolled(mx, my, h, v);
        boolean shift = minecraft != null && minecraft.hasShiftDown();
        if (shift || h != 0) {
            boardScroll -= (int) Math.signum(h != 0 ? h : v) * (COL_W / 3);
            return true;
        }
        int left = panelX + 10;
        int i = ((int) mx - left + boardScroll) / (COL_W + COL_GAP);
        int inCol = ((int) mx - left + boardScroll) % (COL_W + COL_GAP);
        List<Tablero.Lista> listas = st.tablero().listas();
        if (mx >= left && i >= 0 && i < listas.size() && inCol < COL_W) {
            String id = listas.get(i).id();
            listScroll.put(id, Math.max(0, listScroll.getOrDefault(id, 0) - (int) Math.signum(v) * 24));
            return true;
        }
        return super.mouseScrolled(mx, my, h, v);
    }

    @Override
    public boolean keyPressed(KeyEvent event428) {
        int keyCode = event428.key();
        boolean enter = keyCode == InputConstants.KEY_RETURN || keyCode == InputConstants.KEY_NUMPADENTER;
        if (editing() && prompt == null) {
            // Mientras se escribe en la tarjeta, todas las teclas son para la caja.
            followCursor = true;
            if (keyCode == InputConstants.KEY_ESCAPE) {
                if (menu != null) menu = null;
                else cancelEdit();
            } else if (enter) {
                boolean multi = edit == Edit.DESCRIPCION || edit == Edit.COMENTARIO;
                if (multi && (minecraft == null || !minecraft.hasControlDown())) area.insert("\n");
                else saveEdit();
            } else {
                area.keyPressed(keyCode);
            }
            return true;
        }
        if (keyCode == InputConstants.KEY_ESCAPE) {
            if (cogida != null) { cogida = null; arrastrando = false; return true; }
            if (menu != null) { menu = null; return true; }
            if (prompt != null) { prompt = null; return true; }
            if (modal != null) { closeModal(); return true; }
            if (changingBoard) { changingBoard = false; return true; }
        }
        if (enter && field.isFocused()) {
            if (prompt != null) submitPrompt();
            else if (changingBoard) submitBoard();
            else if (TrelloLogin428.phase() == TrelloLogin428.Phase.PEGAR) submitPasted();
            return true;
        }
        return super.keyPressed(event428);
    }

    @Override
    public boolean charTyped(CharacterEvent event428) {
        if (editing() && prompt == null) {
            area.charTyped(event428.codepoint());
            followCursor = true;
            return true;
        }
        return super.charTyped(event428);
    }
}
