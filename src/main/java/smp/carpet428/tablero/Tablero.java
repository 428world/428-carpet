package smp.carpet428.tablero;

import java.time.Instant;
import java.util.List;
import org.jetbrains.annotations.Nullable;

/**
 * El Tablero de Trello del servidor: sus Listas en el orden de Trello, sin lo archivado.
 * {@code yo} es el id de miembro de Trello del jugador que lo lee, o "" si no se sabe.
 * {@code etiquetas} y {@code miembros} son los del Tablero entero, los que se pueden poner en una tarjeta.
 */
public record Tablero(String name, String url, List<Lista> listas, String yo, List<Etiqueta> etiquetas, List<Miembro> miembros) {
    public Tablero(String name, List<Lista> listas) { this(name, "", listas, ""); }

    public Tablero(String name, String url, List<Lista> listas) { this(name, url, listas, ""); }

    public Tablero(String name, String url, List<Lista> listas, String yo) { this(name, url, listas, yo, List.of(), List.of()); }

    public Tablero withYo(String yo) { return new Tablero(name, url, listas, yo, etiquetas, miembros); }

    public Tablero withListas(List<Lista> listas) { return new Tablero(name, url, listas, yo, etiquetas, miembros); }

    public @Nullable Lista listaDe(String tarjeta) {
        for (Lista l : listas) {
            for (Tarjeta c : l.tarjetas()) if (c.id().equals(tarjeta)) return l;
        }
        return null;
    }

    public @Nullable Tarjeta tarjeta(String id) {
        Lista l = listaDe(id);
        return l == null ? null : l.tarjetas().stream().filter(c -> c.id().equals(id)).findFirst().orElse(null);
    }

    /** Una columna del Tablero. */
    public record Lista(String id, String name, List<Tarjeta> tarjetas) {}

    /**
     * Un elemento de una Lista. {@code portada} es un color de Trello o null; {@code url} abre la tarjeta en Trello;
     * {@code pos} es su posición en la Lista, como la guarda Trello (menor, más arriba).
     */
    public record Tarjeta(String id, String name, String desc, String url, List<Etiqueta> etiquetas,
                          @Nullable Instant start, @Nullable Instant due, boolean dueComplete, @Nullable Instant actividad,
                          @Nullable String portada, List<Miembro> miembros, List<Checklist> checklists,
                          List<Adjunto> adjuntos, List<Campo> campos, List<Comentario> comentarios, double pos) {
        public Tarjeta(String id, String name, String desc, String url, List<Etiqueta> etiquetas,
                       @Nullable Instant start, @Nullable Instant due, boolean dueComplete, @Nullable Instant actividad,
                       @Nullable String portada, List<Miembro> miembros, List<Checklist> checklists,
                       List<Adjunto> adjuntos, List<Campo> campos, List<Comentario> comentarios) {
            this(id, name, desc, url, etiquetas, start, due, dueComplete, actividad, portada, miembros, checklists, adjuntos, campos, comentarios, 0);
        }

        private Tarjeta with(String name, String desc, List<Etiqueta> etiquetas, @Nullable Instant due, boolean dueComplete,
                             List<Miembro> miembros, List<Checklist> checklists, List<Comentario> comentarios, double pos) {
            return new Tarjeta(id, name, desc, url, etiquetas, start, due, dueComplete, Instant.now(), portada, miembros, checklists,
                adjuntos, campos, comentarios, pos);
        }

        public Tarjeta withName(String v) { return with(v, desc, etiquetas, due, dueComplete, miembros, checklists, comentarios, pos); }
        public Tarjeta withDesc(String v) { return with(name, v, etiquetas, due, dueComplete, miembros, checklists, comentarios, pos); }
        public Tarjeta withEtiquetas(List<Etiqueta> v) { return with(name, desc, v, due, dueComplete, miembros, checklists, comentarios, pos); }
        public Tarjeta withDue(@Nullable Instant v) { return with(name, desc, etiquetas, v, v != null && dueComplete, miembros, checklists, comentarios, pos); }
        public Tarjeta withDueComplete(boolean v) { return with(name, desc, etiquetas, due, v, miembros, checklists, comentarios, pos); }
        public Tarjeta withMiembros(List<Miembro> v) { return with(name, desc, etiquetas, due, dueComplete, v, checklists, comentarios, pos); }
        public Tarjeta withChecklists(List<Checklist> v) { return with(name, desc, etiquetas, due, dueComplete, miembros, v, comentarios, pos); }
        public Tarjeta withComentarios(List<Comentario> v) { return with(name, desc, etiquetas, due, dueComplete, miembros, checklists, v, pos); }
        public Tarjeta withPos(double v) { return with(name, desc, etiquetas, due, dueComplete, miembros, checklists, comentarios, v); }
    }

    /** Color de Trello (red, green, sky…) o null si la etiqueta no tiene color. */
    public record Etiqueta(String id, String name, @Nullable String color) {
        public Etiqueta(String name, @Nullable String color) { this("", name, color); }
    }

    public record Miembro(String id, String iniciales, String nombre) {}

    public record Checklist(String id, String name, List<Item> items) {
        public long hechos() { return items.stream().filter(Item::hecho).count(); }
    }

    /** {@code miembro} es el nombre de quien lo tiene asignado, o null. */
    public record Item(String id, String name, boolean hecho, @Nullable Instant due, @Nullable String miembro) {}

    public record Adjunto(String name, String url, @Nullable Instant fecha) {}

    /** Campo personalizado con su valor ya en texto (número, opción de la lista, Sí/No, fecha…). */
    public record Campo(String nombre, String valor) {}

    public record Comentario(String autor, @Nullable Instant fecha, String texto) {}
}
