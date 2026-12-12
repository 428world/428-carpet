package smp.carpet428;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.stream.Stream;

/**
 * Carpetas vacías para probar lo que los stores guardan en disco. Viven dentro de {@code build/tmp}: los stores
 * siguen apuntando a ellas después del test y así lo que escriban más tarde no acaba fuera del proyecto.
 */
public final class TestDirs {
    private TestDirs() {}

    public static Path fresh(String name) {
        Path dir = Path.of("build", "tmp", "stores", name).toAbsolutePath();
        try {
            if (Files.exists(dir)) {
                try (Stream<Path> walk = Files.walk(dir)) {
                    for (Path p : walk.sorted(Comparator.reverseOrder()).toList()) Files.delete(p);
                }
            }
            Files.createDirectories(dir);
            return dir;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public static Path write(Path file, String content) {
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, content);
            return file;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
