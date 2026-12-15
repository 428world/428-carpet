package smp.carpet428.client;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;
import com.mojang.blaze3d.platform.InputConstants;
import smp.carpet428.client.ui.Theme428;
import smp.carpet428.client.ui.UiTextField;
import smp.carpet428.network.ProjectUploadV2Payload;

/**
 * Elegir un placement activo de Litematica y subirlo como proyecto. Tabla con tamaño, bloques y fecha
 * (leídos de los metadatos del .litematic), orden por fecha o nombre y aviso si el nombre ya existe.
 */
public final class LitematicPickerScreen extends MenuSubScreen {
    private static final int MAX_UPLOAD_BYTES = 1_000_000;
    private static final int ROW_H = 30;
    private static final int GREEN = 0xFF5FD38A, GREEN_BG = 0xFF1F3A2A, GREEN_TEXT = 0xFFC8F5D8;
    private static final int AMBER = 0xFFF0B44C, RED = 0xFFE06464;
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yy").withZone(ZoneId.systemDefault());

    /** Metadatos del .litematic; size < 0 si no se pudieron leer. */
    private record Meta(int sx, int sy, int sz, int blocks, long modified, long bytes) {}

    private static final Map<Path, CompletableFuture<Meta>> META = new ConcurrentHashMap<>();

    private enum Sort { DATE, NAME }

    private List<LitematicaBridge.ActivePlacement> placements = new ArrayList<>();
    private @Nullable LitematicaBridge.ActivePlacement selected;
    private Sort sort = Sort.DATE;
    private UiTextField search;
    private UiTextField nameField;
    private String autoName = "";
    private int scroll;
    private @Nullable String tooltip;
    private long lastClick;

    public LitematicPickerScreen(@Nullable Screen parent) {
        super("Subir desde Litematica", parent);
        reload();
    }

    private void reload() {
        placements = LitematicaBridge.getActivePlacements();
        if (selected != null) {
            LitematicaBridge.ActivePlacement old = selected;
            selected = placements.stream()
                .filter(p -> p.name().equals(old.name()) && p.origin().equals(old.origin()))
                .findFirst().orElse(null);
        }
        for (var p : placements) META.remove(p.schematicFile());
    }

    @Override
    protected void init() {
        layout();
        String q = search != null ? search.getValue() : "";
        String n = nameField != null ? nameField.getValue() : "";
        search = new UiTextField(font, 0, 0, 100, 18, "Buscar por nombre o archivo…");
        search.setMaxLength(80);
        search.setValue(q);
        search.setResponder(s -> scroll = 0);
        addWidget(search);
        nameField = new UiTextField(font, 0, 0, 100, 18, "Título del proyecto");
        nameField.setMaxLength(48);
        nameField.setValue(n);
        addWidget(nameField);
        setFocused(search);
    }

    // ---------------------------------------------------------------- datos

    private static Meta meta(Path file) {
        CompletableFuture<Meta> f = META.computeIfAbsent(file, p -> CompletableFuture.supplyAsync(() -> readMeta(p)));
        return f.getNow(null);
    }

    private static Meta readMeta(Path p) {
        long bytes = -1, mtime = 0;
        try {
            bytes = Files.size(p);
            mtime = Files.getLastModifiedTime(p).toMillis();
            CompoundTag root = NbtIo.readCompressed(p, NbtAccounter.unlimitedHeap());
            CompoundTag m = root.getCompoundOrEmpty("Metadata");
            CompoundTag size = m.getCompoundOrEmpty("EnclosingSize");
            long mod = m.getLongOr("TimeModified", 0L);
            return new Meta(Math.abs(size.getIntOr("x", -1)), Math.abs(size.getIntOr("y", -1)), Math.abs(size.getIntOr("z", -1)),
                m.getIntOr("TotalBlocks", -1), mod > 0 ? mod : mtime, bytes);
        } catch (Exception e) {
            return new Meta(-1, -1, -1, -1, mtime, bytes);
        }
    }

    private long modified(LitematicaBridge.ActivePlacement p) {
        Meta m = meta(p.schematicFile());
        if (m != null) return m.modified();
        try {
            return Files.getLastModifiedTime(p.schematicFile()).toMillis();
        } catch (IOException e) {
            return 0;
        }
    }

    private List<LitematicaBridge.ActivePlacement> shown() {
        String q = search != null ? search.getValue().strip().toLowerCase(Locale.ROOT) : "";
        List<LitematicaBridge.ActivePlacement> out = new ArrayList<>();
        for (var p : placements) {
            String file = p.schematicFile().getFileName().toString().toLowerCase(Locale.ROOT);
            if (q.isEmpty() || p.name().toLowerCase(Locale.ROOT).contains(q) || file.contains(q)) out.add(p);
        }
        if (sort == Sort.NAME) out.sort(Comparator.comparing(p -> p.name().toLowerCase(Locale.ROOT)));
        else out.sort(Comparator.comparingLong(this::modified).reversed());
        return out;
    }

    /** Igual que MaterialsStore.sanitizeName: es el nombre con el que se guardará en el servidor. */
    private static String sanitize(String raw) {
        String s = raw.trim().replaceAll("(?i)\\.litematic$", "");
        return s.replaceAll("[^a-zA-Z0-9_-]", "_").replaceAll("^_+|_+$", "");
    }

    private Set<String> existing() {
        return parent instanceof MaterialsScreen m ? m.projectNames() : Set.of();
    }

    private void select(LitematicaBridge.ActivePlacement p) {
        selected = p;
        String current = nameField.getValue().strip();
        if (current.isEmpty() || current.equals(autoName)) {
            autoName = sanitize(p.name());
            nameField.setValue(autoName);
        }
        setFooter(null, false);
    }

    private @Nullable String uploadProblem() {
        if (selected == null) return "Elige un placement de la lista";
        if (sanitize(nameField.getValue()).isEmpty()) return "Escribe un título para el proyecto";
        Meta m = meta(selected.schematicFile());
        if (m != null && m.bytes() > MAX_UPLOAD_BYTES) return "El archivo pesa " + (m.bytes() / 1024) + " KB; el máximo es 976 KB";
        return null;
    }

    private void upload() {
        if (uploadProblem() != null || selected == null) return;
        String name = nameField.getValue().strip();
        try {
            byte[] bytes = Files.readAllBytes(selected.schematicFile());
            if (bytes.length > MAX_UPLOAD_BYTES) {
                setFooter("El archivo pesa " + (bytes.length / 1024) + " KB; el máximo es 976 KB.", true);
                return;
            }
            ClientPlayNetworking.send(new ProjectUploadV2Payload(name, bytes, true, selected.dimension(),
                selected.origin().getX(), selected.origin().getY(), selected.origin().getZ(),
                selected.rotation(), selected.mirror(), LitematicaBridge.serializeSubregions(selected.subregions())));
            onClose();
        } catch (IOException e) {
            setFooter("No se pudo leer el archivo: " + e.getMessage(), true);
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
        layout();
        List<LitematicaBridge.ActivePlacement> list = shown();
        String sub = !LitematicaBridge.isLitematicaLoaded() ? "Litematica no está instalado"
            : placements.size() + (placements.size() == 1 ? " placement activo" : " placements activos") + " en Litematica";
        drawFrame(c, "SUBIR DESDE LITEMATICA", sub,
            "Clic para elegir · doble clic o Enter sube · el título es el nombre del proyecto en el servidor", mx, my);

        int x = panelX + 12, w = panelW - 24;
        int y = bodyTop() + 8;

        // Buscar · orden · actualizar
        int refreshW = font.width("Actualizar") + 16;
        int sortW = 64;
        int searchW = w - refreshW - sortW * 2 - 18;
        search.setBoxBounds(x, y, searchW, 18);
        search.renderBox(c, x, y, searchW, 18, mx, my, delta);
        int sx = x + searchW + 6;
        button(c, sx, y, sortW, 18, "Recientes", sort == Sort.DATE, mx, my, () -> sort = Sort.DATE);
        button(c, sx + sortW + 2, y, sortW, 18, "Nombre", sort == Sort.NAME, mx, my, () -> sort = Sort.NAME);
        button(c, x + w - refreshW, y, refreshW, 18, "Actualizar", false, mx, my, () -> {
            reload();
            setFooter("Lista actualizada desde Litematica.", false);
        });
        y += 26;

        // Pie del cuerpo: título + subir
        int bottomY = bodyBottom() - 30;
        int listBottom = bottomY - 6;

        // Cabecera de columnas
        int colSize = x + w - 210, colBlocks = x + w - 130, colDate = x + w - 62;
        label(c, "NOMBRE", x + 8, y);
        label(c, "TAMAÑO", colSize, y);
        label(c, "BLOQUES", colBlocks, y);
        label(c, "FECHA", colDate, y);
        y += 12;
        int listTop = y;
        drawRows(c, list, x, w, listTop, listBottom, colSize, colBlocks, colDate, mx, my);
        drawUploadRow(c, x, bottomY, w, mx, my, delta);
        if (tooltip != null) c.setTooltipForNextFrame(font, Component.literal(tooltip), mx, my);
    }

    private void drawRows(GuiGraphicsExtractor c, List<LitematicaBridge.ActivePlacement> list, int x, int w, int top, int bottom,
                          int colSize, int colBlocks, int colDate, int mx, int my) {
        int view = bottom - top;
        int contentH = list.size() * ROW_H;
        scroll = Math.max(0, Math.min(scroll, Math.max(0, contentH - view)));
        boolean bar = contentH > view;
        int rw = bar ? w - 8 : w;
        if (!LitematicaBridge.isLitematicaLoaded()) {
            c.centeredText(font, "Instala Litematica en este cliente para subir proyectos desde aquí.", x + w / 2, top + view / 2 - 4, Theme428.TEXT_SECONDARY);
            return;
        }
        if (list.isEmpty()) {
            boolean filtering = !search.getValue().isBlank();
            c.centeredText(font, filtering ? "Ningún placement coincide con la búsqueda." : "No hay placements activos en Litematica.",
                x + w / 2, top + view / 2 - 10, Theme428.TEXT_SECONDARY);
            if (!filtering) c.centeredText(font, "Carga y coloca el plano en Litematica y pulsa Actualizar.", x + w / 2, top + view / 2 + 4, Theme428.TEXT_MUTED);
            return;
        }
        boolean inList = my >= top && my < bottom;
        c.enableScissor(x, top, x + w, bottom);
        for (int i = 0; i < list.size(); i++) {
            int ry = top + i * ROW_H - scroll;
            if (ry + ROW_H < top || ry > bottom) continue;
            var p = list.get(i);
            boolean sel = p == selected;
            boolean hover = inList && over(x, ry, rw, ROW_H - 2, mx, my);
            Theme428.drawCard(c, x, ry, rw, ROW_H - 2, sel ? Theme428.CARD_SELECTED : hover ? Theme428.CARD_HOVER : Theme428.CARD_BG,
                sel ? GREEN : hover ? Theme428.BORDER_BRIGHT : Theme428.BORDER_SUBTLE);
            Meta m = meta(p.schematicFile());
            c.text(font, Theme428.ellipsize(font, p.name(), colSize - x - 16), x + 8, ry + 5, Theme428.TEXT_PRIMARY);
            String fileName = p.schematicFile().getFileName().toString();
            String sub = p.origin().getX() + " " + p.origin().getY() + " " + p.origin().getZ() + " · " + rotLabel(p.rotation()) + " · " + fileName;
            c.text(font, Theme428.ellipsize(font, sub, colSize - x - 16), x + 8, ry + 16, Theme428.TEXT_MUTED, false);
            if (m == null) {
                c.text(font, "…", colSize, ry + 10, Theme428.TEXT_MUTED, false);
            } else {
                String size = m.sx() > 0 ? m.sx() + "×" + m.sy() + "×" + m.sz() : "—";
                c.text(font, size, colSize, ry + 5, Theme428.TEXT_SECONDARY, false);
                boolean big = m.bytes() > MAX_UPLOAD_BYTES;
                String kb = m.bytes() >= 0 ? Math.max(1, m.bytes() / 1024) + " KB" : "";
                c.text(font, kb, colSize, ry + 16, big ? RED : Theme428.TEXT_MUTED, false);
                if (big && over(colSize, ry + 14, font.width(kb), 10, mx, my)) tooltip = "Demasiado grande para subir (máx 976 KB)";
                c.text(font, m.blocks() >= 0 ? String.format(Locale.ROOT, "%,d", m.blocks()).replace(',', '.') : "—", colBlocks, ry + 10, Theme428.TEXT_SECONDARY, false);
                c.text(font, ago(m.modified()), colDate, ry + 10, Theme428.TEXT_SECONDARY, false);
            }
            if (inList) {
                final var pick = p;
                hits.add(new Hit(x, ry, rw, ROW_H - 2, () -> {
                    long now = System.currentTimeMillis();
                    boolean dbl = pick == selected && now - lastClick < 350;
                    lastClick = now;
                    if (dbl) upload();
                    else select(pick);
                }));
            }
        }
        c.disableScissor();
        if (bar) Theme428.drawScrollbar(c, x + w - 4, top, bottom, contentH, view, scroll, false);
    }

    private void drawUploadRow(GuiGraphicsExtractor c, int x, int y, int w, int mx, int my, float delta) {
        String problem = uploadProblem();
        int btnW = font.width("Subir proyecto") + 20;
        int fieldW = w - btnW - 8;
        nameField.setBoxBounds(x, y + 10, fieldW, 18);
        nameField.renderBox(c, x, y + 10, fieldW, 18, mx, my, delta);
        String saved = sanitize(nameField.getValue());
        String note;
        int noteColor = Theme428.TEXT_MUTED;
        if (!saved.isEmpty() && existing().contains(saved.toLowerCase(Locale.ROOT))) {
            note = "Ya existe un proyecto «" + saved + "»: se reemplazará";
            noteColor = AMBER;
        } else if (!saved.isEmpty() && !saved.equals(nameField.getValue().strip())) {
            note = "Se guardará como «" + saved + "»";
        } else {
            note = problem != null ? problem : "TÍTULO DEL PROYECTO";
            if (problem != null && selected != null) noteColor = problem.startsWith("El archivo") ? RED : Theme428.TEXT_MUTED;
        }
        c.text(font, Theme428.ellipsize(font, note, fieldW), x, y, noteColor, false);
        if (problem == null) {
            int bx = x + w - btnW;
            boolean h = over(bx, y + 9, btnW, 20, mx, my);
            Theme428.drawCard(c, bx, y + 9, btnW, 20, h ? 0xFF28503A : GREEN_BG, GREEN);
            c.text(font, "Subir proyecto", bx + 10, y + 15, GREEN_TEXT, false);
            hits.add(new Hit(bx, y + 9, btnW, 20, this::upload));
        }
    }

    private static String ago(long ms) {
        if (ms <= 0) return "—";
        long s = (System.currentTimeMillis() - ms) / 1000;
        if (s < 60) return "ahora";
        if (s < 3600) return "hace " + s / 60 + " min";
        if (s < 86400) return "hace " + s / 3600 + " h";
        if (s < 7 * 86400) return "hace " + s / 86400 + " d";
        return DATE.format(Instant.ofEpochMilli(ms));
    }

    private static String rotLabel(String rot) {
        return switch (rot) {
            case "CLOCKWISE_90" -> "90°";
            case "CLOCKWISE_180" -> "180°";
            case "COUNTERCLOCKWISE_90" -> "270°";
            default -> "0°";
        };
    }

    // ---------------------------------------------------------------- entrada

    @Override
    public boolean mouseScrolled(double mx, double my, double h, double v) {
        scroll = Math.max(0, scroll - (int) Math.signum(v) * ROW_H);
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event428) {
        int keyCode = event428.key(), scanCode = event428.keycode(), modifiers = event428.modifiers();
        if ((keyCode == InputConstants.KEY_RETURN || keyCode == InputConstants.KEY_NUMPADENTER) && uploadProblem() == null) {
            upload();
            return true;
        }
        return super.keyPressed(event428);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event428, boolean doubleClick428) {
        double mx = event428.x(), my = event428.y(); int button = MouseButtons428.classic(event428);
        boolean r = super.mouseClicked(event428, doubleClick428);
        // Foco al campo pulsado (los campos son hijos seleccionables sin posición fija).
        if (button == 0) {
            if (search.isMouseOver(mx, my)) { setFocused(search); search.setFocused(true); nameField.setFocused(false); return true; }
            if (nameField.isMouseOver(mx, my)) { setFocused(nameField); nameField.setFocused(true); search.setFocused(false); return true; }
        }
        return r;
    }
}
