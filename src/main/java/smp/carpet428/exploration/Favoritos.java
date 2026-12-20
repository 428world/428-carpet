package smp.carpet428.exploration;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Un archivo con una lista de favoritos por clave. Siempre trabaja con la de la conexión en curso
 * ({@link IdentidadServidor#favoritos}); sin conexión, la lista está vacía y no se puede cambiar.
 */
public final class Favoritos {
    /** Qué lista toca y de cuál se copia la primera vez; {@code origen} es {@code null} si no se copia. */
    record Clave(String clave, String origen) { }

    private static final Gson GSON = new Gson();
    private final Path archivo;
    /** La clave de la conexión en curso, o {@code null} si no hay. */
    private final Supplier<Clave> enCurso;
    private Map<String, List<String>> listas;
    /** {@code false} si el archivo existe y no se pudo leer: entonces solo se escribe encima cuando el jugador cambia algo. */
    private boolean leido;

    Favoritos(Path archivo, Supplier<Clave> enCurso) { this.archivo = archivo; this.enCurso = enCurso; }

    /** Solo para leerla en el momento: en otra conexión es otra lista. */
    public synchronized List<String> lista() {
        List<String> lista = actual();
        return lista == null ? List.of() : Collections.unmodifiableList(lista);
    }

    public synchronized boolean tiene(String favorito) { return lista().contains(favorito); }

    /** Lo quita si estaba y, si no, lo añade al final. */
    public void alternar(String favorito) { cambiar(l -> { if (!l.remove(favorito)) l.add(favorito); }); }

    /** Cambia la lista y la guarda si ha quedado distinta. */
    public synchronized void cambiar(Consumer<List<String>> cambio) {
        List<String> lista = actual();
        if (lista == null) return;
        List<String> antes = new ArrayList<>(lista);
        cambio.accept(lista);
        if (!antes.equals(lista)) guardar();
    }

    private List<String> actual() {
        Clave clave = enCurso.get();
        if (clave == null) return null;
        if (listas == null) leer();
        List<String> lista = listas.get(clave.clave);
        if (lista == null) {
            lista = new ArrayList<>(clave.origen == null ? List.of() : listas.getOrDefault(clave.origen, List.of()));
            listas.put(clave.clave, lista);
            // La copia se guarda ya, aunque esté vacía: que la clave exista es lo que evita copiar otra vez.
            if (clave.origen != null && leido) guardar();
        }
        return lista;
    }

    private void leer() {
        listas = new LinkedHashMap<>();
        try {
            if (!Files.exists(archivo)) { leido = true; return; }
            Map<String, List<String>> leidas = GSON.fromJson(Files.readString(archivo), new TypeToken<Map<String, List<String>>>() { }.getType());
            if (leidas != null) leidas.forEach((k, v) -> listas.put(k, new ArrayList<>(v != null ? v : List.of())));
            leido = true;
        } catch (Exception ignored) { }
    }

    /** Escribe en un archivo aparte y lo pone en lugar del otro de una vez: un corte no deja a medias las listas de todos los servidores. */
    private void guardar() {
        try {
            Files.createDirectories(archivo.getParent());
            Path temp = Files.createTempFile(archivo.getParent(), archivo.getFileName().toString(), ".tmp");
            try {
                try (FileChannel canal = FileChannel.open(temp, StandardOpenOption.WRITE)) {
                    ByteBuffer bytes = StandardCharsets.UTF_8.encode(GSON.toJson(listas));
                    while (bytes.hasRemaining()) canal.write(bytes);
                    canal.force(true); // Que esté en el disco antes de sustituir el otro: si no, un corte de luz puede dejarlo vacío.
                }
                try { Files.move(temp, archivo, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING); }
                catch (AtomicMoveNotSupportedException e) { Files.move(temp, archivo, StandardCopyOption.REPLACE_EXISTING); }
            } finally { Files.deleteIfExists(temp); }
        } catch (Exception ignored) { }
    }
}
