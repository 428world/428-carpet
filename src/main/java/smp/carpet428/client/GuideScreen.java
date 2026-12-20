package smp.carpet428.client;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Stream;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import org.jetbrains.annotations.Nullable;
import com.mojang.blaze3d.platform.InputConstants;
import smp.carpet428.client.ui.Theme428;
import smp.carpet428.client.ui.UiButton;
import smp.carpet428.client.ui.UiScreen;
import smp.carpet428.client.ui.UiTextField;
import smp.carpet428.guides.GuideDocument;
import smp.carpet428.guides.GuideLibrary;

/**
 * Biblioteca de guías en Markdown, ordenadas en carpetas. Todos pueden leer y exportar;
 * los OP pueden editar, mover, crear carpetas e importar archivos .md (botón o arrastrándolos a la ventana).
 */
public final class GuideScreen extends UiScreen {
    private static final Gson GSON = new Gson();
    private static final int SIDEBAR_W = 170;
    private static final int GUIDE_ROW_H = 20;
    private static final int FOLDER_ROW_H = 20;
    private static final int LINE_H = 11;
    private static final int INDEX_W = 120;
    private static final int HIGHLIGHT = 0x40FFFFFF;
    private static final int CODE_BG = 0xFF0E0E12;
    private static final int TABLE_HEAD_BG = 0xFF1F1F27;

    private List<GuideDocument> guides = new ArrayList<>();
    private List<String> folders = new ArrayList<>();
    private boolean canEdit, editing, helpOpen, dirty;
    private int selected;
    /** Carpeta seleccionada en modo edición (muestra su panel en vez de una guía). */
    private @Nullable String folderSel;
    private final Set<String> collapsed = new HashSet<>();
    private @Nullable String[] pendingSelect;
    private boolean expectNewGuide, expectNewFolder;
    private String shownKey = "";

    private double sidebarScroll, targetSidebarScroll;
    private double readerScroll, targetReaderScroll;
    private boolean draggingReaderScrollbar;

    private UiTextField searchField;
    private @Nullable UiTextField titleField, folderNameField;
    private @Nullable MultiLineEditBox editor;
    private @Nullable UiButton renameButton, refreshButton, deleteButton, helpButton, folderButton, exportButton;
    private @Nullable UiButton folderRenameButton, folderDeleteButton, importButton;
    private UiButton esButton, enButton;
    private long saveAt, refreshEnableAt;
    private String currentLang = "es";
    private @Nullable String flash;
    private long flashUntil;

    private record Row(int guide, @Nullable String folder, int y, int h, int depth, int matches) {}

    private record Hit(int x, int y, int w, int h, Runnable action, @Nullable String tip) {
        boolean contains(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }

    private record Entry(String label, Runnable action, boolean danger) {}

    /** Menú flotante pequeño (exportar, mover a carpeta). */
    private record Popup(int x, int y, int w, List<Entry> entries) {
        int h() { return entries.size() * 16 + 6; }
    }

    private @Nullable GuideMarkdown.Result model;
    private boolean modelIndex;
    private @Nullable String modelKey;
    private final List<Row> rows = new ArrayList<>();
    private final List<Hit> readerHits = new ArrayList<>();
    private int sidebarContentH;
    private int drawnStartLine, drawnFrac;
    private @Nullable Popup popup;

    public GuideScreen(String json, boolean canEdit, String lang) {
        super(Component.literal("Guias"));
        decode(json);
        this.canEdit = canEdit;
        this.currentLang = lang;
        selected = guides.isEmpty() ? -1 : 0;
    }

    public void replaceData(String json, boolean canEdit, String lang) {
        if (!lang.equals(currentLang)) return;
        if (editing && dirty) return;
        GuideDocument cur = current();
        String curFolder = cur == null ? null : cur.folder, curTitle = cur == null ? null : cur.title;
        Set<String> oldGuides = new HashSet<>();
        for (GuideDocument g : guides) oldGuides.add(key(g.folder, g.title));
        Set<String> oldFolders = new HashSet<>(folders);

        decode(json);
        boolean editChanged = this.canEdit != canEdit;
        this.canEdit = canEdit;
        if (!canEdit) editing = false;
        model = null;

        int target = -1;
        if (pendingSelect != null) {
            target = find(pendingSelect[0], pendingSelect[1]);
            if (target >= 0) {
                pendingSelect = null;
                folderSel = null;
            }
        }
        if (target < 0 && expectNewFolder) {
            for (String f : folders) {
                if (!oldFolders.contains(f)) {
                    expectNewFolder = false;
                    folderSel = f;
                    collapsed.remove(f);
                    selected = -1;
                    refreshEditWidgets(editChanged);
                    return;
                }
            }
        }
        if (target < 0 && expectNewGuide) {
            for (int i = 0; i < guides.size(); i++) {
                if (!oldGuides.contains(key(guides.get(i).folder, guides.get(i).title))) {
                    target = i;
                    expectNewGuide = false;
                    folderSel = null;
                    collapsed.remove(guides.get(i).folder);
                    break;
                }
            }
        }
        if (target < 0 && folderSel != null) {
            if (folders.contains(folderSel)) {
                selected = -1;
                refreshEditWidgets(editChanged);
                return;
            }
            folderSel = null;
        }
        if (target < 0 && curTitle != null) target = find(curFolder, curTitle);
        if (target < 0) target = guides.isEmpty() ? -1 : Math.min(Math.max(selected, 0), guides.size() - 1);
        selected = target;
        refreshEditWidgets(editChanged);
    }

    /** Reconstruye los campos de edición solo si cambió lo que muestran, para no mover el cursor al guardar. */
    private void refreshEditWidgets(boolean force) {
        if (minecraft == null) return;
        if (force || !shownKey.equals(selectionKey())) build();
    }

    private void decode(String json) {
        String t = json == null ? "" : json.trim();
        List<GuideDocument> g;
        List<String> f;
        if (t.startsWith("[")) {
            g = GSON.fromJson(t, new TypeToken<List<GuideDocument>>() {}.getType());
            f = new ArrayList<>();
        } else {
            GuideLibrary lib = GSON.fromJson(t, GuideLibrary.class);
            g = lib == null ? null : lib.guides;
            f = lib == null || lib.folders == null ? new ArrayList<>() : new ArrayList<>(lib.folders);
        }
        guides = g == null ? new ArrayList<>() : new ArrayList<>(g);
        for (GuideDocument d : guides) {
            if (d.folder == null) d.folder = "";
            if (d.markdown == null) d.markdown = "";
            if (!d.folder.isEmpty() && !f.contains(d.folder)) f.add(d.folder);
        }
        folders = f;
    }

    private static String key(String folder, String title) { return folder + "/" + title; }

    private int find(@Nullable String folder, String title) {
        for (int i = 0; i < guides.size(); i++) {
            GuideDocument g = guides.get(i);
            if (g.title.equals(title) && (folder == null || g.folder.equals(folder))) return i;
        }
        return -1;
    }

    private String selectionKey() {
        if (!editing) return "read";
        if (folderSel != null) return "F:" + folderSel;
        GuideDocument g = current();
        return g == null ? "" : "G:" + key(g.folder, g.title);
    }

    @Override
    protected void init() {
        build();
    }

    private void layoutPanel() {
        computeStandardPanel();
    }

    private boolean en() { return currentLang.equals("en"); }

    private String tr(String es, String en) { return en() ? en : es; }

    private int contentX() { return panelX + SIDEBAR_W + 10; }
    private int contentW() { return panelW - SIDEBAR_W - 22; }

    private void build() {
        String prevFilter = searchField != null ? searchField.getValue() : "";
        clearWidgets();
        editor = null;
        titleField = null;
        folderNameField = null;
        renameButton = refreshButton = deleteButton = helpButton = folderButton = exportButton = null;
        folderRenameButton = folderDeleteButton = importButton = null;
        model = null;
        popup = null;
        shownKey = selectionKey();

        layoutPanel();

        int langX = panelX + panelW - 36 - 58;
        esButton = UiButton.secondary(langX, panelY + 11, 28, 22, "ES", b -> switchLang("es"));
        enButton = UiButton.secondary(langX + 30, panelY + 11, 28, 22, "EN", b -> switchLang("en"));
        esButton.setVariant(currentLang.equals("es") ? UiButton.Variant.PRIMARY : UiButton.Variant.SECONDARY);
        enButton.setVariant(currentLang.equals("en") ? UiButton.Variant.PRIMARY : UiButton.Variant.SECONDARY);
        addRenderableWidget(esButton);
        addRenderableWidget(enButton);

        searchField = new UiTextField(font, panelX + 8, panelY + 52, SIDEBAR_W - 16, 18,
            tr("Buscar en guías…  ( / )", "Search guides…  ( / )"));
        searchField.setMaxLength(64);
        searchField.setValue(prevFilter);
        searchField.setResponder(s -> {
            targetSidebarScroll = 0;
            sidebarScroll = 0;
            model = null;
            jumpToFirstMatch();
        });
        addRenderableWidget(searchField);

        int cx = contentX(), cw = contentW();
        int footerY = panelY + panelH - 28;
        int right = panelX + panelW - 12;

        if (editing && canEdit) {
            if (folderSel != null) {
                buildFolderPanel(cx, cw);
            } else if (current() != null) {
                GuideDocument g = current();
                int folderW = 104;
                titleField = new UiTextField(font, cx, panelY + 52, cw - 24 - folderW - 8, 20, tr("Título de la guía", "Guide title"));
                titleField.setValue(g.title);
                titleField.setMaxLength(64);
                addRenderableWidget(titleField);

                folderButton = UiButton.secondary(cx + cw - 24 - folderW - 4, panelY + 52, folderW, 20,
                    Theme428.ellipsize(font, "▤ " + (g.folder.isEmpty() ? tr("Sin carpeta", "No folder") : g.folder), folderW - 16) + " ▾",
                    b -> openFolderMenu(b));
                addRenderableWidget(folderButton);

                renameButton = UiButton.success(cx + cw - 24, panelY + 52, 24, 20, "✓", b -> renameGuide());
                renameButton.active = false;
                addRenderableWidget(renameButton);

                int editorH = panelH - 118;
                editor = MultiLineEditBox.builder().setX(cx).setY(panelY + 78).setShowDecorations(false)
                    .build(font, cw, Math.max(80, editorH), Component.literal("Texto de guia"));
                editor.setCharacterLimit(GuideFiles.MAX_CHARS);
                editor.setValue(g.markdown);
                editor.setValueListener(v -> {
                    dirty = true;
                    saveAt = System.currentTimeMillis() + 700;
                });
                addRenderableWidget(editor);
            }

            int x = panelX + 10;
            addRenderableWidget(UiButton.primary(x, footerY, 50, 20, tr("+ Guía", "+ Guide"), b -> newGuide(contextFolder())));
            x += 54;
            addRenderableWidget(UiButton.secondary(x, footerY, 64, 20, tr("+ Carpeta", "+ Folder"), b -> newFolder()));
            x += 68;
            importButton = UiButton.secondary(x, footerY, 58, 20, tr("Importar", "Import"), b -> importDialog(contextFolder()));
            addRenderableWidget(importButton);
            x += 62;
            helpButton = UiButton.secondary(x, footerY, 20, 20, "?", b -> helpOpen = !helpOpen);
            addRenderableWidget(helpButton);
            x += 24;
            if (folderSel == null && current() != null) {
                deleteButton = UiButton.danger(x, footerY, 20, 20, "×", b -> {
                    if (net.minecraft.client.Minecraft.getInstance().hasShiftDown() && current() != null) {
                        dirty = false;
                        GuideRequest.send("delete", current().folder, current().title, "", currentLang);
                    }
                });
                deleteButton.active = false;
                addRenderableWidget(deleteButton);
            }

            addRenderableWidget(UiButton.secondary(right - 72, footerY, 72, 20, tr("Leer", "Read"), b -> {
                flushSave();
                editing = false;
                helpOpen = false;
                folderSel = null;
                if (selected < 0 && !guides.isEmpty()) selected = 0;
                build();
            }));
        } else {
            int x = right;
            if (canEdit) {
                addRenderableWidget(UiButton.primary(x - 72, footerY, 72, 20, tr("Editar", "Edit"), b -> {
                    editing = true;
                    build();
                }));
                x -= 76;
                refreshButton = UiButton.secondary(x - 76, footerY, 76, 20, tr("Refrescar", "Refresh"), b -> {
                    b.active = false;
                    b.setFocused(false);
                    refreshEnableAt = System.currentTimeMillis() + 150;
                    GuideRequest.send("reload", "", "", "", currentLang);
                });
                addRenderableWidget(refreshButton);
                x -= 80;
            }
            exportButton = UiButton.secondary(x - 76, footerY, 76, 20, tr("Exportar ▴", "Export ▴"), this::openExportMenu);
            addRenderableWidget(exportButton);
        }
    }

    private void buildFolderPanel(int cx, int cw) {
        String name = folderSel;
        folderNameField = new UiTextField(font, cx, panelY + 70, cw - 28, 20, tr("Nombre de la carpeta", "Folder name"));
        folderNameField.setValue(name);
        folderNameField.setMaxLength(64);
        addRenderableWidget(folderNameField);
        folderRenameButton = UiButton.success(cx + cw - 24, panelY + 70, 24, 20, "✓", b -> {
            String n = folderNameField.getValue().trim();
            if (!n.isEmpty() && !n.equals(folderSel)) {
                GuideRequest.send("folder_rename", "", folderSel, n, currentLang);
                if (collapsed.remove(folderSel)) collapsed.add(n);
                folderSel = n;
            }
        });
        folderRenameButton.active = false;
        addRenderableWidget(folderRenameButton);

        int y = panelY + 100;
        addRenderableWidget(UiButton.primary(cx, y, 92, 20, tr("+ Guía aquí", "+ Guide here"), b -> newGuide(name)));
        addRenderableWidget(UiButton.secondary(cx + 96, y, 96, 20, tr("Importar aquí", "Import here"), b -> importDialog(name)));
        addRenderableWidget(UiButton.secondary(cx + 196, y, 76, 20, tr("Exportar", "Export"), b -> exportFolder(name)));
        folderDeleteButton = UiButton.danger(cx + cw - 110, y, 110, 20, tr("Eliminar carpeta", "Delete folder"), b -> {
            if (net.minecraft.client.Minecraft.getInstance().hasShiftDown()) GuideRequest.send("folder_delete", "", name, "", currentLang);
        });
        folderDeleteButton.active = false;
        addRenderableWidget(folderDeleteButton);
    }

    private void switchLang(String lang) {
        if (currentLang.equals(lang)) return;
        flushSave();
        currentLang = lang;
        folderSel = null;
        GuideRequest.send("reload", "", "", "", currentLang);
        build();
    }

    private @Nullable GuideDocument current() {
        return selected >= 0 && selected < guides.size() ? guides.get(selected) : null;
    }

    /** Carpeta donde van las guías nuevas o importadas: la seleccionada, o la de la guía abierta. */
    private String contextFolder() {
        if (folderSel != null) return folderSel;
        GuideDocument g = current();
        return g == null ? "" : g.folder;
    }

    private String query() {
        return searchField != null ? searchField.getValue().trim().toLowerCase(Locale.ROOT) : "";
    }

    // ---- Acciones ----

    private void flushSave() {
        if (dirty && editor != null && current() != null) {
            GuideRequest.send("save", current().folder, current().title, editor.getValue(), currentLang);
        }
        dirty = false;
    }

    private void newGuide(String folder) {
        flushSave();
        expectNewGuide = true;
        GuideRequest.send("create", folder, tr("Guía nueva", "New guide"), "", currentLang);
    }

    private void newFolder() {
        flushSave();
        expectNewFolder = true;
        GuideRequest.send("folder_create", "", tr("Carpeta nueva", "New folder"), "", currentLang);
    }

    private void renameGuide() {
        GuideDocument g = current();
        if (g == null || titleField == null) return;
        String n = titleField.getValue().trim();
        if (n.isEmpty() || n.equals(g.title)) return;
        flushSave();
        pendingSelect = new String[] {g.folder, n};
        GuideRequest.send("rename", g.folder, g.title, n, currentLang);
    }

    private void openFolderMenu(UiButton b) {
        GuideDocument g = current();
        if (g == null) return;
        List<Entry> entries = new ArrayList<>();
        if (!g.folder.isEmpty()) entries.add(new Entry(tr("Sin carpeta", "No folder"), () -> moveTo(g, ""), false));
        for (String f : folders) if (!f.equals(g.folder)) entries.add(new Entry("▤ " + f, () -> moveTo(g, f), false));
        if (entries.isEmpty()) {
            showFlash(tr("Crea una carpeta primero con «+ Carpeta».", "Create a folder first with \"+ Folder\"."));
            return;
        }
        popup = new Popup(b.getX(), b.getY() + b.getHeight() + 2, Math.max(b.getWidth(), 140), entries);
    }

    private void moveTo(GuideDocument g, String folder) {
        flushSave();
        pendingSelect = new String[] {folder, g.title};
        collapsed.remove(folder);
        GuideRequest.send("set_folder", g.folder, g.title, folder, currentLang);
    }

    private void openExportMenu(UiButton b) {
        List<Entry> entries = new ArrayList<>();
        GuideDocument g = current();
        if (g != null) entries.add(new Entry(tr("Esta guía (.md)", "This guide (.md)"), () -> exportGuide(g), false));
        String folder = contextFolder();
        if (!folder.isEmpty()) entries.add(new Entry(tr("Carpeta «", "Folder \"") + folder + tr("»", "\""), () -> exportFolder(folder), false));
        if (!guides.isEmpty()) entries.add(new Entry(tr("Todas las guías", "All guides"), this::exportAll, false));
        if (entries.isEmpty()) {
            showFlash(tr("No hay guías que exportar.", "Nothing to export."));
            return;
        }
        int w = 150;
        popup = new Popup(b.getX() + b.getWidth() - w, b.getY() - entries.size() * 16 - 8, w, entries);
    }

    private void exportGuide(GuideDocument g) {
        GuideDocument copy = new GuideDocument(g.folder, g.title, g.markdown);
        GuideFiles.pickSaveFile(copy.title, path -> {
            Path target = path;
            if (target == null) {
                if (!GuideFiles.lastFailed) return;
                target = GuideFiles.fallbackDir().resolve(currentLang).resolve(copy.title + ".md");
            }
            try {
                GuideFiles.writeGuide(target, copy);
                exported(target);
            } catch (Exception e) {
                showFlash(tr("No se pudo exportar: ", "Export failed: ") + e.getMessage());
            }
        });
    }

    private void exportFolder(String folder) {
        List<GuideDocument> list = guides.stream().filter(d -> d.folder.equals(folder)).map(d -> new GuideDocument(d.folder, d.title, d.markdown)).toList();
        if (list.isEmpty()) {
            showFlash(tr("Esa carpeta está vacía.", "That folder is empty."));
            return;
        }
        GuideFiles.pickFolder(tr("Exportar carpeta «", "Export folder \"") + folder + tr("» a…", "\" to…"), dir -> {
            Path base = dir;
            if (base == null) {
                if (!GuideFiles.lastFailed) return;
                base = GuideFiles.fallbackDir().resolve(currentLang);
            }
            try {
                Path target = base.resolve(folder);
                GuideFiles.writeAll(target, list, false);
                exported(target);
            } catch (Exception e) {
                showFlash(tr("No se pudo exportar: ", "Export failed: ") + e.getMessage());
            }
        });
    }

    private void exportAll() {
        List<GuideDocument> list = guides.stream().map(d -> new GuideDocument(d.folder, d.title, d.markdown)).toList();
        String lang = currentLang;
        GuideFiles.pickFolder(tr("Exportar todas las guías a…", "Export all guides to…"), dir -> {
            Path base = dir;
            if (base == null) {
                if (!GuideFiles.lastFailed) return;
                base = GuideFiles.fallbackDir();
            }
            try {
                Path target = base.resolve("Guías 428 (" + lang + ")");
                GuideFiles.writeAll(target, list, true);
                exported(target);
            } catch (Exception e) {
                showFlash(tr("No se pudo exportar: ", "Export failed: ") + e.getMessage());
            }
        });
    }

    private void exported(Path target) {
        showFlash(tr("Exportado en ", "Exported to ") + target.toAbsolutePath());
        GuideFiles.open(target);
    }

    private void importDialog(String folder) {
        GuideFiles.pickMarkdown(paths -> {
            if (paths == null || paths.isEmpty()) {
                if (GuideFiles.lastFailed) showFlash(tr("No se pudo abrir el selector: arrastra los .md a esta ventana.", "Couldn't open the picker: drag the .md files onto this window."));
                return;
            }
            importPaths(paths, folder);
        });
    }

    @Override
    public void onFilesDrop(List<Path> paths) {
        if (!canEdit) {
            showFlash(tr("Solo los OP pueden importar guías.", "Only operators can import guides."));
            return;
        }
        importPaths(paths, contextFolder());
    }

    /** Cada .md pasa a ser una guía nueva; una carpeta soltada se convierte en carpeta de guías. */
    private void importPaths(List<Path> paths, String folder) {
        flushSave();
        int ok = 0, bad = 0;
        for (Path p : paths) {
            if (Files.isDirectory(p)) {
                String name = GuideFiles.title(p.getFileName().toString());
                if (!folders.contains(name)) GuideRequest.send("folder_create", "", name, "", currentLang);
                collapsed.remove(name);
                try (Stream<Path> files = Files.list(p)) {
                    for (Path f : files.filter(GuideFiles::isMarkdown).sorted().toList()) {
                        GuideFiles.Imported g = GuideFiles.read(f);
                        if (g == null) { bad++; continue; }
                        GuideRequest.send("import", name, g.title(), g.markdown(), currentLang);
                        ok++;
                    }
                } catch (Exception e) {
                    bad++;
                }
            } else if (GuideFiles.isMarkdown(p)) {
                GuideFiles.Imported g = GuideFiles.read(p);
                if (g == null) { bad++; continue; }
                GuideRequest.send("import", folder, g.title(), g.markdown(), currentLang);
                ok++;
            } else {
                bad++;
            }
        }
        if (ok > 0) {
            expectNewGuide = true;
            collapsed.remove(folder);
        }
        String msg = ok == 1 ? tr("1 guía importada", "1 guide imported") : ok + tr(" guías importadas", " guides imported");
        if (bad > 0) msg += "  ·  " + bad + tr(" archivo(s) ignorados (solo .md de hasta 100 000 caracteres)", " file(s) skipped (only .md up to 100,000 characters)");
        showFlash(msg);
    }

    private void showFlash(String text) {
        flash = text;
        flashUntil = System.currentTimeMillis() + 4000;
    }

    // ---- Búsqueda ----

    private static int contentMatches(GuideDocument g, String q) {
        if (q.isEmpty() || g.markdown == null) return 0;
        int n = 0;
        for (String raw : g.markdown.split("\\R")) if (GuideMarkdown.plain(raw).toLowerCase(Locale.ROOT).contains(q)) n++;
        return n;
    }

    private boolean visible(GuideDocument g, String q) {
        return q.isEmpty() || g.title.toLowerCase(Locale.ROOT).contains(q) || contentMatches(g, q) > 0;
    }

    private List<Integer> filteredIndices() {
        String q = query();
        List<Integer> out = new ArrayList<>();
        for (int i = 0; i < guides.size(); i++) if (visible(guides.get(i), q)) out.add(i);
        return out;
    }

    // ---- Modelo del lector ----

    private int chipW() { return font.width("Copiar") + 10; }

    private int readerTextW(boolean showIndex) {
        return readerW() - 10 - (showIndex ? INDEX_W + 12 : 0);
    }

    private GuideMarkdown.Result model() {
        GuideDocument g = current();
        String q = query();
        String k = (g == null ? "" : g.folder + "\u0000" + g.title + "\u0000" + g.markdown) + "\u0000" + readerW() + "\u0000" + q;
        if (model != null && k.equals(modelKey)) return model;
        modelKey = k;
        if (g == null) {
            modelIndex = false;
            return model = new GuideMarkdown.Result(List.of(), List.of(), -1);
        }
        int headingCount = 0;
        boolean inCode = false;
        for (String raw : g.markdown.split("\\R")) {
            if (raw.trim().startsWith("```") || raw.trim().startsWith("~~~")) inCode = !inCode;
            else if (!inCode && GuideMarkdown.isHeading(raw)) headingCount++;
        }
        modelIndex = headingCount >= 2 && readerW() >= 380;
        int textW = Math.max(60, readerTextW(modelIndex));
        return model = GuideMarkdown.render(font, g.markdown, textW - 4, q, chipW(), en());
    }

    private void jumpToFirstMatch() {
        if (editing || current() == null || query().isEmpty()) return;
        GuideMarkdown.Result m = model();
        if (m.firstMatch() >= 0) targetReaderScroll = Math.max(0, Math.min(maxReaderScroll(), m.firstMatch() - 1));
    }

    @Override
    public void tick() {
        if (refreshButton != null && !refreshButton.active && System.currentTimeMillis() >= refreshEnableAt) {
            refreshButton.active = true;
        }
        if (dirty && editor != null && System.currentTimeMillis() >= saveAt && current() != null) {
            GuideRequest.send("save", current().folder, current().title, editor.getValue(), currentLang);
            dirty = false;
        }
    }

    private int sidebarTop() { return panelY + 76; }
    private int sidebarBottom() { return panelY + panelH - 40; }
    private int readerTop() { return panelY + 52; }
    private int readerBottom() { return panelY + panelH - 42; }
    private int readerX() { return panelX + SIDEBAR_W + 12; }
    private int readerW() { return panelW - SIDEBAR_W - 32; }

    // ---- Dibujo ----

    @Override
    public void extractRenderState(GuiGraphicsExtractor c) {
        int mx = c.mouseX();
        int my = c.mouseY();
        float d = c.partialTicks();
        // Sin entrada de texto activa, SDL no manda caracteres y el atajo "/" no llega a charTyped.
        if (!editing && searchField != null && !searchField.isFocused()) minecraft.textInputManager().startTextInput(this);
        else minecraft.textInputManager().stopTextInput(this);
        layoutPanel();
        extractBackground(c);

        String subTitle;
        GuideDocument cur = current();
        if (editing && folderSel != null) {
            subTitle = "▤ " + folderSel;
        } else if (cur != null) {
            subTitle = (cur.folder.isEmpty() ? "" : cur.folder + "  ›  ") + cur.title;
        } else {
            subTitle = guides.size() + tr(" guías", " guides");
        }
        drawWindowFrame(c, tr("GUÍAS", "GUIDES"), Theme428.ellipsize(font, subTitle, panelW - 250));
        drawCloseButton(c, mx, my);

        c.fill(panelX + 1, panelY + 44, panelX + SIDEBAR_W, panelY + panelH - 36, Theme428.SIDEBAR_BG);
        c.fill(panelX + SIDEBAR_W, panelY + 44, panelX + SIDEBAR_W + 1, panelY + panelH - 36, Theme428.BORDER_SUBTLE);
        renderSidebar(c, mx, my, d);

        readerHits.clear();
        if (!editing && cur != null) {
            renderReader(c, mx, my, d);
        } else if (!editing) {
            c.text(font, tr("Elige una guía de la lista.", "Pick a guide from the list."), readerX(), readerTop() + 4, Theme428.TEXT_MUTED, false);
            if (guides.isEmpty()) c.text(font, tr("Todavía no hay guías.", "No guides yet."), readerX(), readerTop() + 18, Theme428.TEXT_MUTED, false);
        } else if (folderSel != null) {
            renderFolderPanel(c);
        } else if (cur == null) {
            int y = readerTop() + 4;
            c.text(font, tr("Crea una guía o una carpeta con los botones de abajo,", "Create a guide or folder with the buttons below,"), readerX(), y, Theme428.TEXT_SECONDARY, false);
            c.text(font, tr("o arrastra archivos .md a esta ventana para importarlos.", "or drag .md files onto this window to import them."), readerX(), y + 12, Theme428.TEXT_SECONDARY, false);
        }

        Theme428.drawFooter(c, panelX, panelY + panelH - 36, panelW, panelY + panelH);

        boolean flashing = flash != null && System.currentTimeMillis() < flashUntil;
        if (editing && canEdit) {
            if (renameButton != null && titleField != null && cur != null) {
                String t = titleField.getValue().trim();
                renameButton.active = !t.isEmpty() && !t.equals(cur.title);
            }
            if (folderRenameButton != null && folderNameField != null) {
                String t = folderNameField.getValue().trim();
                folderRenameButton.active = !t.isEmpty() && !t.equals(folderSel);
            }
            if (deleteButton != null) deleteButton.active = net.minecraft.client.Minecraft.getInstance().hasShiftDown();
            if (folderDeleteButton != null) folderDeleteButton.active = net.minecraft.client.Minecraft.getInstance().hasShiftDown();
            int leftEnd = panelX + 10 + 54 + 68 + 62 + 24 + (deleteButton != null ? 24 : 0) + 4;
            if (flashing) {
                c.text(font, Theme428.ellipsize(font, flash, panelX + panelW - 92 - leftEnd), leftEnd, panelY + panelH - 22, Theme428.TEXT_PRIMARY, false);
            } else if (editor != null) {
                String statusText = dirty ? tr("Guardando…", "Saving…") : tr("Guardado", "Saved");
                int statusBg = dirty ? Theme428.BRAND_BG : 0xFF152920;
                int statusFg = dirty ? Theme428.ACCENT_GOLD : Theme428.ACCENT_GREEN;
                int bw = font.width(statusText) + 10;
                Theme428.drawBadge(c, font, panelX + panelW - 92 - bw, panelY + panelH - 25, statusText, statusBg, statusFg);
            }
        } else {
            String hint;
            int color = Theme428.TEXT_MUTED;
            if (flashing) {
                hint = flash;
                color = Theme428.TEXT_PRIMARY;
            } else if (!query().isEmpty()) {
                int n = cur != null ? contentMatches(cur, query()) : 0;
                hint = n + tr(n == 1 ? " coincidencia en esta guía" : " coincidencias en esta guía", n == 1 ? " match in this guide" : " matches in this guide")
                    + tr("  ·  Enter: siguiente", "  ·  Enter: next");
                color = Theme428.TEXT_SECONDARY;
            } else {
                hint = tr("Rueda o ↑↓ para leer  ·  / buscar  ·  Esc cerrar", "Wheel or ↑↓ to read  ·  / search  ·  Esc close");
            }
            int maxW = (exportButton != null ? exportButton.getX() : panelX + panelW - 12) - panelX - 20;
            c.text(font, Theme428.ellipsize(font, hint, maxW), panelX + 12, panelY + panelH - 22, color, false);
        }

        if (searchField != null) searchField.renderBox(c, panelX + 8, panelY + 52, SIDEBAR_W - 16, 18, mx, my, d);
        if (titleField != null) titleField.renderBox(c, titleField.boxX(), titleField.boxY(), contentW() - 24 - 104 - 8, 20, mx, my, d);
        if (folderNameField != null) folderNameField.renderBox(c, folderNameField.boxX(), folderNameField.boxY(), contentW() - 28, 20, mx, my, d);
        super.extractRenderState(c);

        if (editing && canEdit && helpOpen) renderHelp(c);
        if (popup != null) renderPopup(c, mx, my);
        else renderTooltips(c, mx, my);
    }

    private void buildRows() {
        rows.clear();
        String q = query();
        boolean searching = !q.isEmpty();
        int y = 0;
        for (int i = 0; i < guides.size(); i++) {
            GuideDocument g = guides.get(i);
            if (g.folder.isEmpty() && visible(g, q)) {
                rows.add(new Row(i, null, y, GUIDE_ROW_H, 0, searching ? contentMatches(g, q) : 0));
                y += GUIDE_ROW_H;
            }
        }
        for (String f : folders) {
            List<Integer> inside = new ArrayList<>();
            for (int i = 0; i < guides.size(); i++) if (guides.get(i).folder.equals(f) && visible(guides.get(i), q)) inside.add(i);
            boolean nameMatch = searching && f.toLowerCase(Locale.ROOT).contains(q);
            if (searching && inside.isEmpty() && !nameMatch) continue;
            rows.add(new Row(-1, f, y, FOLDER_ROW_H, 0, inside.size()));
            y += FOLDER_ROW_H;
            if (searching || !collapsed.contains(f)) {
                for (int i : inside) {
                    rows.add(new Row(i, null, y, GUIDE_ROW_H, 1, searching ? contentMatches(guides.get(i), q) : 0));
                    y += GUIDE_ROW_H;
                }
            }
        }
        sidebarContentH = y;
    }

    private List<Integer> siblings(String folder) {
        List<Integer> out = new ArrayList<>();
        for (int i = 0; i < guides.size(); i++) if (guides.get(i).folder.equals(folder)) out.add(i);
        return out;
    }

    private void renderSidebar(GuiGraphicsExtractor c, int mx, int my, float d) {
        buildRows();
        int sTop = sidebarTop(), sBottom = sidebarBottom();
        int maxSidebarScroll = Math.max(0, sidebarContentH - (sBottom - sTop));
        targetSidebarScroll = Math.max(0, Math.min(targetSidebarScroll, maxSidebarScroll));
        sidebarScroll += (targetSidebarScroll - sidebarScroll) * Math.min(1.0, d * 0.45 + 0.25);

        if (guides.isEmpty() && folders.isEmpty()) {
            c.text(font, tr("Sin guías.", "No guides."), panelX + 12, sTop + 8, Theme428.TEXT_MUTED, false);
            return;
        }
        if (rows.isEmpty()) {
            c.text(font, tr("Sin coincidencias.", "No matches."), panelX + 12, sTop + 8, Theme428.TEXT_MUTED, false);
            return;
        }
        boolean arrows = canEdit && editing;
        c.enableScissor(panelX + 2, sTop, panelX + SIDEBAR_W - 1, sBottom);
        for (Row row : rows) {
            int ry = sTop + row.y - (int) Math.round(sidebarScroll);
            if (ry + row.h < sTop || ry > sBottom) continue;
            boolean hover = mx >= panelX + 4 && mx < panelX + SIDEBAR_W - 4 && my >= ry && my < ry + row.h - 2 && my >= sTop && my < sBottom;
            int right = panelX + SIDEBAR_W - 8;

            if (row.folder != null) {
                boolean isSel = editing && row.folder.equals(folderSel);
                boolean open = !query().isEmpty() || !collapsed.contains(row.folder);
                if (isSel) {
                    c.fill(panelX + 4, ry, panelX + SIDEBAR_W - 4, ry + row.h - 2, Theme428.CARD_SELECTED);
                    c.fill(panelX + 4, ry, panelX + 7, ry + row.h - 2, Theme428.ACCENT_GOLD);
                } else if (hover) {
                    c.fill(panelX + 4, ry, panelX + SIDEBAR_W - 4, ry + row.h - 2, Theme428.CARD_HOVER);
                }
                c.text(font, open ? "▾" : "▸", panelX + 10, ry + 6, Theme428.TEXT_SECONDARY, false);
                if (arrows) {
                    int fi = folders.indexOf(row.folder);
                    right = drawArrows(c, ry, fi > 0, fi < folders.size() - 1);
                } else {
                    String n = String.valueOf(row.matches);
                    int nw = font.width(n);
                    c.text(font, n, right - nw, ry + 6, Theme428.TEXT_MUTED, false);
                    right -= nw + 6;
                }
                String name = Theme428.ellipsize(font, row.folder, right - (panelX + 22));
                c.text(font, name, panelX + 21, ry + 6, Theme428.TEXT_PRIMARY);
                continue;
            }

            int idx = row.guide;
            GuideDocument g = guides.get(idx);
            boolean isSel = idx == selected && folderSel == null;
            int left = panelX + 4 + row.depth * 10;
            if (isSel) {
                c.fill(left, ry, panelX + SIDEBAR_W - 4, ry + row.h - 2, Theme428.CARD_SELECTED);
                c.fill(left, ry, left + 3, ry + row.h - 2, Theme428.ACCENT_GOLD);
            } else if (hover) {
                c.fill(left, ry, panelX + SIDEBAR_W - 4, ry + row.h - 2, Theme428.CARD_HOVER);
            }
            if (row.depth > 0) c.fill(panelX + 12, ry - 2, panelX + 13, ry + row.h - 2, Theme428.BORDER_SUBTLE);
            if (arrows) {
                List<Integer> sib = siblings(g.folder);
                int si = sib.indexOf(idx);
                right = drawArrows(c, ry, si > 0, si < sib.size() - 1);
            } else if (row.matches > 0) {
                String n = String.valueOf(row.matches);
                int nw = font.width(n);
                c.text(font, n, right - nw, ry + 6, Theme428.TEXT_MUTED, false);
                right -= nw + 6;
            }
            String title = Theme428.ellipsize(font, g.title, right - (left + 7));
            c.text(font, title, left + 7, ry + 6, isSel ? Theme428.TEXT_PRIMARY : Theme428.TEXT_SECONDARY);
        }
        c.disableScissor();
        Theme428.drawScrollbar(c, panelX + SIDEBAR_W - 5, sTop, sBottom, sidebarContentH, sBottom - sTop, sidebarScroll, false);
    }

    /** Dibuja ▲▼ (solo los que se pueden usar) y devuelve dónde termina el texto. */
    private int drawArrows(GuiGraphicsExtractor c, int ry, boolean up, boolean down) {
        int upX = panelX + SIDEBAR_W - 28, dnX = panelX + SIDEBAR_W - 16;
        if (up) c.text(font, "▲", upX, ry + 6, Theme428.TEXT_SECONDARY, false);
        if (down) c.text(font, "▼", dnX, ry + 6, Theme428.TEXT_SECONDARY, false);
        return upX - 4;
    }

    private void renderFolderPanel(GuiGraphicsExtractor c) {
        int cx = contentX();
        c.text(font, tr("CARPETA", "FOLDER"), cx, panelY + 57, Theme428.TEXT_MUTED, false);
        long count = guides.stream().filter(g -> g.folder.equals(folderSel)).count();
        int y = panelY + 134;
        String[] lines = {
            count == 1 ? tr("1 guía en esta carpeta.", "1 guide in this folder.") : count + tr(" guías en esta carpeta.", " guides in this folder."),
            "",
            tr("· Arrastra archivos .md a esta ventana para importarlos aquí.", "· Drag .md files onto this window to import them here."),
            tr("· Si arrastras una carpeta, se crea una carpeta de guías con sus .md.", "· Dropping a folder creates a guide folder with its .md files."),
            tr("· Para mover una guía, ábrela y usa el botón ▤ de arriba.", "· To move a guide, open it and use the ▤ button at the top."),
            tr("· Eliminar (con Shift) manda la carpeta y sus guías a .papelera del mundo.", "· Delete (hold Shift) moves the folder and its guides to the world's .papelera.")
        };
        for (String l : lines) {
            c.text(font, Theme428.ellipsize(font, l, contentW()), cx, y, Theme428.TEXT_SECONDARY, false);
            y += 12;
        }
    }

    private void renderReader(GuiGraphicsExtractor c, int mx, int my, float d) {
        int rTop = readerTop(), rBottom = readerBottom(), rX = readerX(), rW = readerW();
        GuideMarkdown.Result m = model();
        Theme428.drawCard(c, rX - 6, rTop - 4, rW + 12, rBottom - rTop + 8, Theme428.CARD_ALT_BG, Theme428.BORDER_SUBTLE);
        int textW = readerTextW(modelIndex);
        List<GuideMarkdown.Line> lines = m.lines();

        int viewLines = Math.max(1, (rBottom - rTop) / LINE_H);
        int maxScroll = Math.max(0, lines.size() - viewLines);
        targetReaderScroll = Math.max(0, Math.min(targetReaderScroll, maxScroll));
        readerScroll += (targetReaderScroll - readerScroll) * Math.min(1.0, d * 0.45 + 0.25);
        readerScroll = Math.max(0, Math.min(readerScroll, maxScroll));

        c.enableScissor(rX - 2, rTop, rX + textW + 4, rBottom);
        int startLine = (int) Math.floor(readerScroll);
        int fracPx = (int) Math.round((readerScroll - startLine) * LINE_H);
        drawnStartLine = startLine;
        drawnFrac = fracPx;
        int base = rX + 2;
        int chipW = chipW();
        for (int i = startLine; i < lines.size() && (i - startLine) * LINE_H - fracPx < (rBottom - rTop); i++) {
            GuideMarkdown.Line line = lines.get(i);
            int ly = rTop + (i - startLine) * LINE_H - fracPx;
            if (line.match) c.fill(rX - 2, ly - 1, rX + textW + 2, ly + LINE_H - 1, HIGHLIGHT);
            for (int q = 0; q < line.quote; q++) c.fill(base + q * 8, ly - 1, base + q * 8 + 2, ly + LINE_H - 1, line.quoteColor);

            switch (line.kind) {
                case RULE -> c.fill(base + line.indent, ly + 4, base + textW, ly + 5, Theme428.BORDER_BRIGHT);
                case CODE -> {
                    int top = line.first ? ly - 3 : ly - 1;
                    int bottom = line.last ? ly + LINE_H + 1 : ly + LINE_H - 1;
                    c.fill(base, top, base + textW, bottom, CODE_BG);
                    c.fill(base, top, base + 1, bottom, Theme428.BORDER_SUBTLE);
                    c.fill(base + textW - 1, top, base + textW, bottom, Theme428.BORDER_SUBTLE);
                    if (line.first) c.fill(base, top, base + textW, top + 1, Theme428.BORDER_SUBTLE);
                    if (line.last) c.fill(base, bottom - 1, base + textW, bottom, Theme428.BORDER_SUBTLE);
                }
                case TABLE -> {
                    int[] cols = line.cols;
                    int tw = cols[cols.length - 1];
                    if (line.header) c.fill(base, ly - 2, base + tw, ly + LINE_H - 1, TABLE_HEAD_BG);
                    if (line.first) c.fill(base, ly - 2, base + tw, ly - 1, Theme428.BORDER_BRIGHT);
                    if (line.level == 1) c.fill(base, ly + LINE_H - 2, base + tw, ly + LINE_H - 1, Theme428.BORDER_BRIGHT);
                    for (int b : cols) {
                        int x = Math.min(base + b, base + tw - 1);
                        c.fill(x, ly - 2, x + 1, ly + LINE_H - 1, Theme428.BORDER_SUBTLE);
                    }
                }
                default -> { }
            }
            for (GuideMarkdown.Seg seg : line.segs) c.text(font, seg.text(), base + seg.x(), ly, 0xFFFFFFFF);
            if (line.kind == GuideMarkdown.Kind.HEADING && line.level == 1 && line.last) {
                c.fill(base + line.indent, ly + LINE_H - 1, base + textW, ly + LINE_H, Theme428.BORDER_SUBTLE);
            }

            if (line.copy != null && line.first && ly >= rTop - 2 && ly + 9 <= rBottom) {
                String label = tr("Copiar", "Copy");
                int cw = Math.max(chipW, font.width(label) + 10);
                int cx = rX + textW - cw - (line.kind == GuideMarkdown.Kind.CODE ? 3 : 0);
                boolean hover = mx >= cx && mx < cx + cw && my >= ly - 1 && my < ly + 10;
                Theme428.drawCard(c, cx, ly - 1, cw, 11, hover ? Theme428.CARD_HOVER : Theme428.CARD_BG, hover ? Theme428.BORDER_BRIGHT : Theme428.BORDER_SUBTLE);
                c.text(font, label, cx + 5, ly + 1, hover ? Theme428.TEXT_PRIMARY : Theme428.TEXT_SECONDARY, false);
                String text = line.copy;
                boolean code = line.kind == GuideMarkdown.Kind.CODE;
                readerHits.add(new Hit(cx, ly - 1, cw, 11, () -> copy(text, code),
                    code ? tr("Copiar el bloque de código", "Copy the code block") : tr("Copiar ", "Copy ") + text));
            }
        }
        c.disableScissor();

        int barX = modelIndex ? rX + textW + 6 : rX + rW + 8;
        Theme428.drawScrollbar(c, barX, rTop, rBottom, lines.size(), viewLines, readerScroll, draggingReaderScrollbar);
        if (modelIndex) renderIndex(c, m, rX + textW + 16, rTop, rX + rW + 4, rBottom, mx, my);
    }

    /** "En esta guía": títulos de la guía; clic para saltar, resalta la sección que estás leyendo. */
    private void renderIndex(GuiGraphicsExtractor c, GuideMarkdown.Result m, int x, int top, int right, int bottom, int mx, int my) {
        c.fill(x - 6, top - 3, x - 5, bottom + 3, Theme428.BORDER_SUBTLE);
        c.text(font, tr("EN ESTA GUÍA", "IN THIS GUIDE"), x, top, Theme428.TEXT_MUTED, false);
        List<GuideMarkdown.Heading> hs = m.headings();
        int currentHeading = -1;
        for (int i = 0; i < hs.size(); i++) if (hs.get(i).line() <= Math.round(readerScroll) + 1) currentHeading = i;
        int y = top + 14;
        for (int i = 0; i < hs.size() && y + 10 <= bottom; i++) {
            GuideMarkdown.Heading h = hs.get(i);
            int indent = (Math.min(3, h.level()) - 1) * 6;
            int w = right - x - indent;
            boolean hover = mx >= x && mx < right && my >= y - 1 && my < y + 10;
            boolean cur = i == currentHeading;
            if (cur) c.fill(x - 5, y - 1, x - 3, y + 9, Theme428.TEXT_PRIMARY);
            c.text(font, Theme428.ellipsize(font, h.title(), w), x + indent, y, hover || cur ? Theme428.TEXT_PRIMARY : Theme428.TEXT_SECONDARY, false);
            int target = h.line();
            readerHits.add(new Hit(x - 4, y - 1, right - x + 4, 11, () -> targetReaderScroll = Math.max(0, Math.min(maxReaderScroll(), target)), null));
            y += 11;
        }
    }

    /** Estilo (enlace) bajo el ratón en el lector, o null. */
    private @Nullable Style styleAt(double mx, double my) {
        if (editing || current() == null || model == null) return null;
        int rTop = readerTop(), rBottom = readerBottom();
        if (my < rTop || my >= rBottom || mx < readerX() || mx > readerX() + readerTextW(modelIndex)) return null;
        int i = drawnStartLine + (int) Math.floor((my - rTop + drawnFrac) / LINE_H);
        if (i < 0 || i >= model.lines().size()) return null;
        GuideMarkdown.Line line = model.lines().get(i);
        GuideMarkdown.Seg best = null;
        int base = readerX() + 2;
        for (GuideMarkdown.Seg s : line.segs) if (mx >= base + s.x() && (best == null || s.x() > best.x())) best = s;
        if (best == null) return null;
        float target = (float) (mx - base - best.x());
        Style[] hit = {null};
        float[] acc = {0};
        best.text().accept((idx, style, cp) -> {
            float cw = font.width(net.minecraft.util.FormattedCharSequence.codepoint(cp, style));
            if (acc[0] + cw > target) { hit[0] = style; return false; }
            acc[0] += cw;
            return true;
        });
        Style st = hit[0];
        return st != null && (st.getClickEvent() != null || st.getHoverEvent() != null) ? st : null;
    }

    private void copy(String text, boolean code) {
        if (minecraft == null) return;
        minecraft.keyboardHandler.setClipboard(text);
        showFlash(code ? tr("Código copiado al portapapeles", "Code copied to clipboard") : tr("Copiado: ", "Copied: ") + text);
    }

    private void renderPopup(GuiGraphicsExtractor c, int mx, int my) {
        Popup p = popup;
        int x = Math.max(4, Math.min(p.x(), width - p.w() - 4));
        int y = Math.max(4, Math.min(p.y(), height - p.h() - 4));
        Theme428.drawCard(c, x, y, p.w(), p.h(), Theme428.CARD_BG, Theme428.BORDER_BRIGHT);
        for (int i = 0; i < p.entries().size(); i++) {
            Entry e = p.entries().get(i);
            int ey = y + 3 + i * 16;
            boolean hover = mx >= x && mx < x + p.w() && my >= ey && my < ey + 16;
            if (hover) c.fill(x + 1, ey, x + p.w() - 1, ey + 16, Theme428.CARD_HOVER);
            c.text(font, Theme428.ellipsize(font, e.label(), p.w() - 14), x + 7, ey + 4,
                e.danger() ? Theme428.ACCENT_RED : hover ? Theme428.TEXT_PRIMARY : Theme428.TEXT_SECONDARY, false);
        }
    }

    private boolean popupClick(double mx, double my) {
        Popup p = popup;
        popup = null;
        int x = Math.max(4, Math.min(p.x(), width - p.w() - 4));
        int y = Math.max(4, Math.min(p.y(), height - p.h() - 4));
        if (mx < x || mx >= x + p.w()) return true;
        int i = (int) Math.floor((my - y - 3) / 16);
        if (my >= y + 3 && i >= 0 && i < p.entries().size()) p.entries().get(i).action().run();
        return true;
    }

    private void renderHelp(GuiGraphicsExtractor c) {
        String[] help = {
            "# Título  ## Sección  ### Apartado   (van al índice)",
            "**negrita**  *cursiva*  ~~tachado~~  `código`",
            "[texto](https://…)  enlaces (piden confirmación)",
            "- lista   1. numerada   - [ ] tarea   - [x] hecha",
            "> cita     > [!NOTE] / [!TIP] / [!WARNING] avisos",
            "```  bloque de código (con botón Copiar)  ```",
            "| A | B |  y  |---|---|  para tablas",
            "---  separador      \\* escapa un símbolo",
            "`/comando` añade un botón Copiar a la línea",
            "Colores MOTD: \\gold \\aqua \\red … \\bold \\reset",
            "Importar: botón o arrastra .md / carpetas aquí"
        };
        int hw = 0;
        for (String h : help) hw = Math.max(hw, font.width(h));
        hw += 24;
        int hh = 40 + help.length * 16;
        int hx = panelX + SIDEBAR_W + (panelW - SIDEBAR_W - hw) / 2;
        int hy = panelY + (panelH - hh) / 2;
        Theme428.drawPanel(c, hx, hy, hw, hh);
        Theme428.drawHeader(c, hx, hy, hw, 28);
        c.text(font, "MARKDOWN", hx + 12, hy + 10, Theme428.ACCENT_GOLD);
        for (int i = 0; i < help.length; i++) c.text(font, help[i], hx + 12, hy + 36 + i * 16, Theme428.TEXT_SECONDARY, false);
    }

    private void renderTooltips(GuiGraphicsExtractor c, int mx, int my) {
        String tip = null;
        if (isCloseButtonHit(mx, my)) tip = tr("Cerrar", "Close");
        else if (esButton != null && esButton.isMouseOver(mx, my)) tip = "Cambiar idioma a Español";
        else if (enButton != null && enButton.isMouseOver(mx, my)) tip = "Switch language to English";
        else if (renameButton != null && renameButton.isMouseOver(mx, my)) tip = renameButton.active ? tr("Confirmar nuevo nombre", "Confirm new name") : tr("Escribe un nombre distinto para renombrar", "Type a different name to rename");
        else if (folderRenameButton != null && folderRenameButton.isMouseOver(mx, my)) tip = tr("Renombrar carpeta", "Rename folder");
        else if (folderButton != null && folderButton.isMouseOver(mx, my)) tip = tr("Mover a otra carpeta", "Move to another folder");
        else if (helpButton != null && helpButton.isMouseOver(mx, my)) tip = tr("Ver sintaxis Markdown", "Markdown syntax");
        else if (importButton != null && importButton.isMouseOver(mx, my)) tip = tr("Importar archivos .md como guías nuevas (también puedes arrastrarlos)", "Import .md files as new guides (or drag them here)");
        else if (deleteButton != null && deleteButton.isMouseOver(mx, my)) tip = net.minecraft.client.Minecraft.getInstance().hasShiftDown() ? tr("Eliminar esta guía (va a .papelera)", "Delete this guide (goes to .papelera)") : tr("Mantén Shift para eliminar", "Hold Shift to delete");
        else if (folderDeleteButton != null && folderDeleteButton.isMouseOver(mx, my)) tip = net.minecraft.client.Minecraft.getInstance().hasShiftDown() ? tr("Eliminar la carpeta y sus guías", "Delete the folder and its guides") : tr("Mantén Shift para eliminar", "Hold Shift to delete");
        else if (refreshButton != null && refreshButton.isMouseOver(mx, my)) tip = tr("Recargar guías desde el servidor", "Reload guides from the server");
        else if (exportButton != null && exportButton.isMouseOver(mx, my)) tip = tr("Guardar guías como archivos .md", "Save guides as .md files");
        if (tip != null) {
            c.setTooltipForNextFrame(font, Component.literal(tip), mx, my);
            return;
        }
        for (Hit h : readerHits) {
            if (h.tip != null && h.contains(mx, my)) {
                c.setTooltipForNextFrame(font, Component.literal(h.tip), mx, my);
                return;
            }
        }
        Style st = styleAt(mx, my);
        if (st != null && st.getHoverEvent() instanceof net.minecraft.network.chat.HoverEvent.ShowText show) c.setTooltipForNextFrame(font, show.value(), mx, my);
    }

    private int maxReaderScroll() {
        if (current() == null) return 0;
        int viewLines = Math.max(1, (readerBottom() - readerTop()) / LINE_H);
        return Math.max(0, model().lines().size() - viewLines);
    }

    private void selectGuide(int idx) {
        flushSave();
        selected = idx;
        folderSel = null;
        readerScroll = 0;
        targetReaderScroll = 0;
        model = null;
        if (editing) {
            helpOpen = false;
            build();
        } else {
            jumpToFirstMatch();
            readerScroll = targetReaderScroll;
        }
    }

    private void selectFolder(String folder) {
        flushSave();
        folderSel = folder;
        selected = -1;
        helpOpen = false;
        collapsed.remove(folder);
        build();
    }

    // ---- Entrada ----

    @Override
    public boolean mouseClicked(MouseButtonEvent event428, boolean doubleClick428) {
        double mx = event428.x(), my = event428.y(); int b = MouseButtons428.classic(event428);
        if (popup != null) return popupClick(mx, my);
        if (b == 0 && isCloseButtonHit(mx, my)) {
            minecraft.gui.setScreen(null);
            return true;
        }
        if (super.mouseClicked(event428, doubleClick428)) return true;
        if (b != 0) return false;

        if (!editing) {
            for (Hit h : List.copyOf(readerHits)) {
                if (h.contains(mx, my)) {
                    h.action.run();
                    return true;
                }
            }
            Style st = styleAt(mx, my);
            if (st != null && st.getClickEvent() != null) { defaultHandleClickEvent(st.getClickEvent(), minecraft, this); return true; }
        }

        int rTop = readerTop(), rBottom = readerBottom();
        if (!editing && current() != null && maxReaderScroll() > 0) {
            int barX = modelIndex ? readerX() + readerTextW(true) + 2 : readerX() + readerW() + 4;
            if (mx >= barX && mx <= barX + 12 && my >= rTop && my <= rBottom) {
                draggingReaderScrollbar = true;
                updateReaderScroll(my);
                return true;
            }
        }

        int sTop = sidebarTop(), sBottom = sidebarBottom();
        if (mx >= panelX + 2 && mx < panelX + SIDEBAR_W && my >= sTop && my < sBottom) {
            double ly = my - sTop + sidebarScroll;
            boolean arrows = canEdit && editing;
            boolean upZone = arrows && mx >= panelX + SIDEBAR_W - 30 && mx < panelX + SIDEBAR_W - 18;
            boolean downZone = arrows && mx >= panelX + SIDEBAR_W - 18 && mx < panelX + SIDEBAR_W - 4;
            for (Row row : rows) {
                if (ly < row.y || ly >= row.y + row.h) continue;
                if (row.folder != null) {
                    String f = row.folder;
                    if (upZone || downZone) {
                        GuideRequest.send(upZone ? "folder_up" : "folder_down", "", f, "", currentLang);
                    } else if (editing && canEdit && mx >= panelX + 22) {
                        selectFolder(f);
                    } else if (!collapsed.remove(f)) {
                        collapsed.add(f);
                    }
                    return true;
                }
                GuideDocument g = guides.get(row.guide);
                if (upZone || downZone) {
                    flushSave();
                    GuideRequest.send(upZone ? "move_up" : "move_down", g.folder, g.title, "", currentLang);
                    return true;
                }
                selectGuide(row.guide);
                return true;
            }
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double h, double v) {
        if (popup != null) return true;
        if (v == 0) return super.mouseScrolled(mx, my, h, v);
        if (mx >= panelX && mx < panelX + SIDEBAR_W && my >= sidebarTop() && my < sidebarBottom()) {
            int max = Math.max(0, sidebarContentH - (sidebarBottom() - sidebarTop()));
            targetSidebarScroll = Math.max(0, Math.min(max, targetSidebarScroll - v * 22));
            return true;
        }
        if (!editing && mx >= panelX + SIDEBAR_W && mx < panelX + panelW && my >= readerTop() && my < readerBottom() && current() != null) {
            targetReaderScroll = Math.max(0, Math.min(maxReaderScroll(), targetReaderScroll - v * 3));
            return true;
        }
        return super.mouseScrolled(mx, my, h, v);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event428, double dx, double dy) {
        double mx = event428.x(), my = event428.y(); int button = MouseButtons428.classic(event428);
        if (draggingReaderScrollbar && button == 0) {
            updateReaderScroll(my);
            return true;
        }
        return super.mouseDragged(event428, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event428) {
        double mx = event428.x(), my = event428.y(); int button = MouseButtons428.classic(event428);
        if (button == 0 && draggingReaderScrollbar) {
            draggingReaderScrollbar = false;
            return true;
        }
        return super.mouseReleased(event428);
    }

    private void updateReaderScroll(double my) {
        int max = maxReaderScroll();
        if (max == 0) return;
        int top = readerTop(), bottom = readerBottom(), track = bottom - top;
        int viewLines = Math.max(1, track / LINE_H);
        int bar = Math.max(22, track * viewLines / (max + viewLines));
        double f = (my - top - bar / 2.0) / Math.max(1, track - bar);
        targetReaderScroll = Math.max(0, Math.min(1, f)) * max;
        readerScroll = targetReaderScroll;
    }

    /** Salta a la siguiente línea que coincide con la búsqueda; al llegar al final vuelve a la primera. */
    private void nextMatch() {
        List<GuideMarkdown.Line> lines = model().lines();
        int from = (int) Math.round(targetReaderScroll) + 1;
        int found = -1;
        for (int i = 0; i < lines.size(); i++) {
            int at = (from + i) % Math.max(1, lines.size());
            GuideMarkdown.Line line = lines.get(at);
            if (line.match && (at == 0 || lines.get(at - 1).source != line.source)) {
                found = at;
                break;
            }
        }
        if (found >= 0) targetReaderScroll = Math.max(0, Math.min(maxReaderScroll(), found - 1));
    }

    @Override
    public boolean keyPressed(KeyEvent event428) {
        int keyCode = event428.key(), scanCode = event428.keycode(), modifiers = event428.modifiers();
        if (popup != null && keyCode == InputConstants.KEY_ESCAPE) {
            popup = null;
            return true;
        }
        if (!editing && current() != null) {
            boolean inSearch = searchField != null && searchField.isFocused();
            if ((keyCode == InputConstants.KEY_RETURN || keyCode == InputConstants.KEY_NUMPADENTER) && inSearch && !query().isEmpty()) {
                if (contentMatches(current(), query()) == 0) {
                    List<Integer> idx = filteredIndices();
                    if (!idx.isEmpty()) selectGuide(idx.get(0));
                } else {
                    nextMatch();
                }
                return true;
            }
            int page = Math.max(1, (readerBottom() - readerTop()) / LINE_H - 2);
            double delta = switch (keyCode) {
                case InputConstants.KEY_DOWN -> 3;
                case InputConstants.KEY_UP -> -3;
                case InputConstants.KEY_PAGEDOWN -> page;
                case InputConstants.KEY_PAGEUP -> -page;
                case InputConstants.KEY_HOME -> inSearch ? 0 : -1_000_000;
                case InputConstants.KEY_END -> inSearch ? 0 : 1_000_000;
                default -> 0;
            };
            if (delta != 0) {
                targetReaderScroll = Math.max(0, Math.min(maxReaderScroll(), targetReaderScroll + delta));
                return true;
            }
        }
        return super.keyPressed(event428);
    }

    @Override
    public boolean charTyped(CharacterEvent event428) {
        char chr = (char) event428.codepoint(); int modifiers = 0;
        if (chr == '/' && !editing && searchField != null && !searchField.isFocused()) {
            setFocused(searchField);
            searchField.setFocused(true);
            return true;
        }
        return super.charTyped(event428);
    }

    @Override
    public void onClose() {
        if (popup != null) {
            popup = null;
        } else if (editing) {
            flushSave();
            editing = false;
            helpOpen = false;
            folderSel = null;
            if (selected < 0 && !guides.isEmpty()) selected = 0;
            build();
        } else {
            minecraft.gui.setScreen(null);
        }
    }

    @Override
    public void removed() {
        flushSave();
        super.removed();
    }
}
