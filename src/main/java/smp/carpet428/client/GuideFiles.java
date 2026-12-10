package smp.carpet428.client;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import net.minecraft.client.Minecraft;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.sdl.SDLDialog;
import org.lwjgl.sdl.SDLMisc;
import org.lwjgl.sdl.SDL_DialogFileCallback;
import org.lwjgl.sdl.SDL_DialogFileFilter;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.system.Pointer;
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
        show(Kind.OPEN, new String[][] {{"Markdown", "md;markdown;txt"}}, home(), done);
    }

    /** Pregunta dónde guardar un .md; null si se cancela. */
    static void pickSaveFile(String suggested, Consumer<@Nullable Path> done) {
        show(Kind.SAVE, new String[][] {{"Markdown", "md"}}, home() + suggested + ".md", paths -> {
            if (paths == null || paths.isEmpty()) { done.accept(null); return; }
            String r = paths.get(0).toString();
            done.accept(Path.of(r.toLowerCase().endsWith(".md") ? r : r + ".md"));
        });
    }

    /** Pregunta una carpeta; null si se cancela. */
    static void pickFolder(String title, Consumer<@Nullable Path> done) {
        show(Kind.FOLDER, null, home(), paths -> done.accept(paths == null || paths.isEmpty() ? null : paths.get(0)));
    }

    /** Carpeta de respaldo si los diálogos no funcionan: .minecraft/carpet428/guias. */
    static Path fallbackDir() {
        return Minecraft.getInstance().gameDirectory.toPath().resolve("carpet428").resolve("guias");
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
            Path dir = Files.isDirectory(path) ? path : path.toAbsolutePath().getParent();
            SDLMisc.SDL_OpenURL(dir.toUri().toString());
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

    private enum Kind { OPEN, SAVE, FOLDER }

    private static volatile boolean open;
    /** true si el último diálogo no se pudo abrir (sin diálogos nativos): toca usar la carpeta de respaldo. */
    static volatile boolean lastFailed;

    /**
     * Diálogos nativos de SDL3 (26.x ya no trae tinyfd). No bloquean: SDL llama al callback al cerrarse, quizá
     * desde otro hilo, y el resultado vuelve al hilo del juego. Cancelar da lista vacía; si falla, null.
     */
    private static void show(Kind kind, String @Nullable [][] filters, String location, Consumer<@Nullable List<Path>> done) {
        if (open) return;
        open = true;
        lastFailed = false;
        List<ByteBuffer> strings = new ArrayList<>();
        SDL_DialogFileFilter.Buffer buf = null;
        if (filters != null) {
            buf = SDL_DialogFileFilter.calloc(filters.length);
            for (int i = 0; i < filters.length; i++) {
                ByteBuffer name = MemoryUtil.memUTF8(filters[i][0]);
                ByteBuffer pattern = MemoryUtil.memUTF8(filters[i][1]);
                strings.add(name);
                strings.add(pattern);
                buf.get(i).name(name).pattern(pattern);
            }
        }
        SDL_DialogFileFilter.Buffer filterBuf = buf;
        SDL_DialogFileCallback[] cb = new SDL_DialogFileCallback[1];
        Runnable free = () -> {
            for (ByteBuffer b : strings) MemoryUtil.memFree(b);
            if (filterBuf != null) filterBuf.free();
            if (cb[0] != null) cb[0].free();
            open = false;
        };
        cb[0] = SDL_DialogFileCallback.create((userdata, filelist, filter) -> {
            List<Path> paths = null;
            if (filelist == 0L) {
                lastFailed = true;
            } else {
                paths = new ArrayList<>();
                for (int i = 0; ; i++) {
                    long p = MemoryUtil.memGetAddress(filelist + (long) i * Pointer.POINTER_SIZE);
                    if (p == 0L) break;
                    String s = MemoryUtil.memUTF8(p);
                    if (!s.isBlank()) paths.add(Path.of(s));
                }
            }
            List<Path> value = paths;
            // El callback no se puede liberar desde dentro de sí mismo: se hace en el hilo del juego.
            Minecraft.getInstance().execute(() -> {
                free.run();
                done.accept(value);
            });
        });
        String loc = location == null || location.isEmpty() ? null : location;
        try {
            switch (kind) {
                case OPEN -> SDLDialog.SDL_ShowOpenFileDialog(cb[0], 0L, 0L, filterBuf, loc, true);
                case SAVE -> SDLDialog.SDL_ShowSaveFileDialog(cb[0], 0L, 0L, filterBuf, loc);
                case FOLDER -> SDLDialog.SDL_ShowOpenFolderDialog(cb[0], 0L, 0L, loc, false);
            }
        } catch (Throwable t) {
            lastFailed = true;
            free.run();
            Minecraft.getInstance().execute(() -> done.accept(null));
        }
    }
}
