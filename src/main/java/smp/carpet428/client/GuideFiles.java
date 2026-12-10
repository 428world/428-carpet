package smp.carpet428.client;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import net.minecraft.client.MinecraftClient;
import net.minecraft.util.Util;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.util.tinyfd.TinyFileDialogs;
import smp.carpet428.guides.GuideDocument;

/** Importar y exportar guías como archivos .md, con los diálogos del sistema (fuera del hilo del juego). */
final class GuideFiles {
    static final int MAX_CHARS = 100_000;
    private static final Pattern BAD = Pattern.compile("[^\\p{L}\\p{N} _'(),.!¡&+\\-]");
    private static final Pattern RESERVED = Pattern.compile("(?i)(con|prn|aux|nul|com\\d|lpt\\d)");

    record Imported(String title, String markdown) {}

    private GuideFiles() {}

    /** Convierte un nombre de archivo en un título válido para el servidor. */
    static String title(String fileName) {
        String s = fileName;
        if (s.toLowerCase().endsWith(".md")) s = s.substring(0, s.length() - 3);
        else if (s.toLowerCase().endsWith(".markdown")) s = s.substring(0, s.length() - 9);
        s = BAD.matcher(s.replace('/', '-').replace('\\', '-').replace(':', '-')).replaceAll(" ");
        s = s.replaceAll("\\s+", " ").trim();
        while (s.startsWith(".")) s = s.substring(1).trim();
        if (s.length() > 64) s = s.substring(0, 64).trim();
        while (s.endsWith(".")) s = s.substring(0, s.length() - 1).trim();
        if (s.isEmpty() || RESERVED.matcher(s).matches()) s = "Guía importada";
        return s;
    }

    static boolean isMarkdown(Path p) {
        String n = p.getFileName().toString().toLowerCase();
        return Files.isRegularFile(p) && (n.endsWith(".md") || n.endsWith(".markdown") || n.endsWith(".txt"));
    }

    static @Nullable Imported read(Path p) {
        try {
            if (Files.size(p) > MAX_CHARS * 4L) return null;
            String text = Files.readString(p, StandardCharsets.UTF_8);
            if (text.startsWith("﻿")) text = text.substring(1);
            if (text.length() > MAX_CHARS) return null;
            return new Imported(title(p.getFileName().toString()), text.replace("\r\n", "\n"));
        } catch (Exception e) {
            return null;
        }
    }

    /** Abre el selector de archivos .md (varios a la vez) y devuelve las rutas en el hilo del juego. */
    static void pickMarkdown(Consumer<List<Path>> done) {
        runDialog(() -> {
            try (MemoryStack stack = MemoryStack.stackPush()) {
                PointerBuffer filters = stack.mallocPointer(3);
                filters.put(stack.UTF8("*.md")).put(stack.UTF8("*.markdown")).put(stack.UTF8("*.txt")).flip();
                String result = TinyFileDialogs.tinyfd_openFileDialog("Importar guías (.md)", home(), filters, "Markdown", true);
                List<Path> paths = new ArrayList<>();
                if (result != null) for (String s : result.split("\\|")) if (!s.isBlank()) paths.add(Path.of(s));
                return paths;
            }
        }, done);
    }

    /** Pregunta dónde guardar un .md; null si se cancela. */
    static void pickSaveFile(String suggested, Consumer<@Nullable Path> done) {
        runDialog(() -> {
            try (MemoryStack stack = MemoryStack.stackPush()) {
                PointerBuffer filters = stack.mallocPointer(1);
                filters.put(stack.UTF8("*.md")).flip();
                String result = TinyFileDialogs.tinyfd_saveFileDialog("Exportar guía", home() + suggested + ".md", filters, "Markdown");
                if (result == null) return null;
                return Path.of(result.toLowerCase().endsWith(".md") ? result : result + ".md");
            }
        }, done);
    }

    /** Pregunta una carpeta; null si se cancela. */
    static void pickFolder(String title, Consumer<@Nullable Path> done) {
        runDialog(() -> {
            String result = TinyFileDialogs.tinyfd_selectFolderDialog(title, home());
            return result == null ? null : Path.of(result);
        }, done);
    }

    /** Carpeta de respaldo si los diálogos no funcionan: .minecraft/carpet428/guias. */
    static Path fallbackDir() {
        return MinecraftClient.getInstance().runDirectory.toPath().resolve("carpet428").resolve("guias");
    }

    static void writeGuide(Path file, GuideDocument g) throws IOException {
        Files.createDirectories(file.toAbsolutePath().getParent());
        Files.writeString(file, g.markdown == null ? "" : g.markdown, StandardCharsets.UTF_8);
    }

    /** Escribe las guías dadas en {@code dir}, cada una dentro de su carpeta si la tiene. */
    static void writeAll(Path dir, List<GuideDocument> guides, boolean keepFolders) throws IOException {
        Files.createDirectories(dir);
        for (GuideDocument g : guides) {
            Path target = keepFolders && g.folder != null && !g.folder.isEmpty() ? dir.resolve(g.folder) : dir;
            writeGuide(target.resolve(g.title + ".md"), g);
        }
    }

    static void open(Path path) {
        try {
            Util.getOperatingSystem().open(Files.isDirectory(path) ? path : path.toAbsolutePath().getParent());
        } catch (Exception ignored) {
            // Abrir el explorador es un extra; si falla, el mensaje ya dice dónde quedó.
        }
    }

    private static String home() {
        String h = System.getProperty("user.home");
        Path docs = h == null ? null : Path.of(h, "Documents");
        String base = docs != null && Files.isDirectory(docs) ? docs.toString() : h == null ? "" : h;
        return base.isEmpty() ? "" : base + java.io.File.separator;
    }

    private interface Dialog<T> { T run(); }

    private static volatile boolean open;
    /** true si el último diálogo no se pudo abrir (sin diálogos nativos): toca usar la carpeta de respaldo. */
    static volatile boolean lastFailed;

    /** Los diálogos bloquean, así que van en otro hilo; el resultado vuelve al hilo del juego. */
    private static <T> void runDialog(Dialog<T> dialog, Consumer<T> done) {
        if (open) return;
        open = true;
        Thread t = new Thread(() -> {
            T result = null;
            lastFailed = false;
            try {
                result = dialog.run();
            } catch (Throwable ignored) {
                lastFailed = true;
            } finally {
                open = false;
            }
            T value = result;
            MinecraftClient.getInstance().execute(() -> done.accept(value));
        }, "carpet428-guide-dialog");
        t.setDaemon(true);
        t.start();
    }
}
