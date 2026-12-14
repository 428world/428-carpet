package smp.carpet428.tablero;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;
import org.jetbrains.annotations.Nullable;

/**
 * Un cambio que un jugador hace en el Tablero con su Sesión de Trello: la petición que se manda a la
 * API de Trello y cómo queda el Tablero en pantalla mientras Trello responde.
 */
public sealed interface Cambio {
    /** Método HTTP: PUT, POST o DELETE. */
    String method();

    /** Ruta de la API de Trello, sin /1 delante. */
    String path();

    /** Parámetros que van en el cuerpo JSON; un valor null se manda como null (para quitar algo). */
    Map<String, @Nullable String> params();

    /** El Tablero como queda tras el cambio, para enseñarlo sin esperar a Trello. */
    Tablero aplicarA(Tablero t);

    /** Marca o desmarca un elemento de una checklist. */
    record MarcarItem(String tarjeta, String item, boolean hecho) implements Cambio {
        public String method() { return "PUT"; }
        public String path() { return "/cards/" + id(tarjeta) + "/checkItem/" + id(item); }
        public Map<String, @Nullable String> params() { return Map.of("state", hecho ? "complete" : "incomplete"); }
        public Tablero aplicarA(Tablero t) {
            return editar(t, tarjeta, c -> c.withChecklists(c.checklists().stream().map(k -> new Tablero.Checklist(k.id(), k.name(),
                k.items().stream().map(i -> i.id().equals(item) ? new Tablero.Item(i.id(), i.name(), hecho, i.due(), i.miembro()) : i).toList()))
                .toList()));
        }
    }

    /** Añade un elemento al final de una checklist. */
    record NuevoItem(String tarjeta, String checklist, String nombre) implements Cambio {
        public String method() { return "POST"; }
        public String path() { return "/checklists/" + id(checklist) + "/checkItems"; }
        public Map<String, @Nullable String> params() { return ordered("name", nombre, "pos", "bottom"); }
        public Tablero aplicarA(Tablero t) {
            return editar(t, tarjeta, c -> c.withChecklists(c.checklists().stream().map(k -> {
                if (!k.id().equals(checklist)) return k;
                List<Tablero.Item> items = new ArrayList<>(k.items());
                items.add(new Tablero.Item("", nombre, false, null, null));
                return new Tablero.Checklist(k.id(), k.name(), List.copyOf(items));
            }).toList()));
        }
    }

    /** Añade una checklist vacía al final de la tarjeta. */
    record NuevaChecklist(String tarjeta, String nombre) implements Cambio {
        public String method() { return "POST"; }
        public String path() { return "/cards/" + id(tarjeta) + "/checklists"; }
        public Map<String, @Nullable String> params() { return ordered("name", nombre, "pos", "bottom"); }
        public Tablero aplicarA(Tablero t) {
            return editar(t, tarjeta, c -> {
                List<Tablero.Checklist> ks = new ArrayList<>(c.checklists());
                ks.add(new Tablero.Checklist("", nombre, List.of()));
                return c.withChecklists(List.copyOf(ks));
            });
        }
    }

    /** Marca el vencimiento de la tarjeta como completado, o lo desmarca. */
    record Completar(String tarjeta, boolean hecho) implements Cambio {
        public String method() { return "PUT"; }
        public String path() { return "/cards/" + id(tarjeta); }
        public Map<String, @Nullable String> params() { return Map.of("dueComplete", String.valueOf(hecho)); }
        public Tablero aplicarA(Tablero t) { return editar(t, tarjeta, c -> c.withDueComplete(hecho)); }
    }

    /** Pone, cambia o quita (null) el vencimiento. */
    record Vencer(String tarjeta, @Nullable Instant due) implements Cambio {
        public String method() { return "PUT"; }
        public String path() { return "/cards/" + id(tarjeta); }
        public Map<String, @Nullable String> params() {
            Map<String, @Nullable String> p = new HashMap<>();
            p.put("due", due == null ? null : due.toString());
            if (due == null) p.put("dueComplete", "false");
            return p;
        }
        public Tablero aplicarA(Tablero t) { return editar(t, tarjeta, c -> c.withDue(due)); }
    }

    /** Cambia el título de la tarjeta. */
    record Renombrar(String tarjeta, String nombre) implements Cambio {
        public String method() { return "PUT"; }
        public String path() { return "/cards/" + id(tarjeta); }
        public Map<String, @Nullable String> params() { return Map.of("name", nombre); }
        public Tablero aplicarA(Tablero t) { return editar(t, tarjeta, c -> c.withName(nombre)); }
    }

    /** Cambia la descripción de la tarjeta. */
    record Describir(String tarjeta, String desc) implements Cambio {
        public String method() { return "PUT"; }
        public String path() { return "/cards/" + id(tarjeta); }
        public Map<String, @Nullable String> params() { return Map.of("desc", desc); }
        public Tablero aplicarA(Tablero t) { return editar(t, tarjeta, c -> c.withDesc(desc)); }
    }

    /** Archiva la tarjeta (se puede devolver desde Trello). */
    record Archivar(String tarjeta) implements Cambio {
        public String method() { return "PUT"; }
        public String path() { return "/cards/" + id(tarjeta); }
        public Map<String, @Nullable String> params() { return Map.of("closed", "true"); }
        public Tablero aplicarA(Tablero t) {
            return t.withListas(t.listas().stream().map(l -> new Tablero.Lista(l.id(), l.name(),
                l.tarjetas().stream().filter(c -> !c.id().equals(tarjeta)).toList())).toList());
        }
    }

    /**
     * Lleva la tarjeta a una Lista, a la posición {@code pos} de Trello. Para dejarla en un hueco
     * concreto, {@link #a} calcula la posición a partir de las tarjetas vecinas.
     */
    record Mover(String tarjeta, String lista, double pos) implements Cambio {
        /** Paso entre posiciones que usa Trello al poner tarjetas al final. */
        static final double PASO = 65536;

        /** Mover la tarjeta para que quede la {@code indice}-ésima de la Lista (contando sin ella). */
        public static Mover a(Tablero t, String tarjeta, String lista, int indice) {
            List<Tablero.Tarjeta> otras = otras(t, tarjeta, lista);
            int i = Math.max(0, Math.min(indice, otras.size()));
            double antes = i > 0 ? otras.get(i - 1).pos() : 0;
            double pos = i < otras.size() ? (antes + otras.get(i).pos()) / 2 : antes + PASO;
            return new Mover(tarjeta, lista, pos);
        }

        public String method() { return "PUT"; }
        public String path() { return "/cards/" + id(tarjeta); }
        public Map<String, @Nullable String> params() {
            return ordered("idList", id(lista), "pos", BigDecimal.valueOf(pos).stripTrailingZeros().toPlainString());
        }
        public Tablero aplicarA(Tablero t) {
            Tablero.Tarjeta movida = t.tarjeta(tarjeta);
            if (movida == null || t.listas().stream().noneMatch(l -> l.id().equals(lista))) return t;
            List<Tablero.Lista> out = new ArrayList<>();
            for (Tablero.Lista l : t.listas()) {
                List<Tablero.Tarjeta> cards = new ArrayList<>(l.tarjetas().stream().filter(c -> !c.id().equals(tarjeta)).toList());
                if (l.id().equals(lista)) {
                    int i = 0;
                    while (i < cards.size() && cards.get(i).pos() <= pos) i++;
                    cards.add(i, movida.withPos(pos));
                }
                out.add(new Tablero.Lista(l.id(), l.name(), List.copyOf(cards)));
            }
            return t.withListas(List.copyOf(out));
        }

        private static List<Tablero.Tarjeta> otras(Tablero t, String tarjeta, String lista) {
            for (Tablero.Lista l : t.listas()) {
                if (l.id().equals(lista)) return l.tarjetas().stream().filter(c -> !c.id().equals(tarjeta)).toList();
            }
            return List.of();
        }
    }

    /** Añade un comentario a la tarjeta. */
    record Comentar(String tarjeta, String texto, String autor) implements Cambio {
        public String method() { return "POST"; }
        public String path() { return "/cards/" + id(tarjeta) + "/actions/comments"; }
        public Map<String, @Nullable String> params() { return Map.of("text", texto); }
        public Tablero aplicarA(Tablero t) {
            return editar(t, tarjeta, c -> {
                List<Tablero.Comentario> coms = new ArrayList<>();
                coms.add(new Tablero.Comentario(autor, Instant.now(), texto));
                coms.addAll(c.comentarios());
                return c.withComentarios(List.copyOf(coms));
            });
        }
    }

    /** Pone o quita a un miembro del Tablero en la tarjeta (también a uno mismo: unirse o salir). */
    record Asignar(String tarjeta, Tablero.Miembro miembro, boolean poner) implements Cambio {
        public String method() { return poner ? "POST" : "DELETE"; }
        public String path() { return "/cards/" + id(tarjeta) + "/idMembers" + (poner ? "" : "/" + id(miembro.id())); }
        public Map<String, @Nullable String> params() { return poner ? Map.of("value", id(miembro.id())) : Map.of(); }
        public Tablero aplicarA(Tablero t) {
            return editar(t, tarjeta, c -> {
                List<Tablero.Miembro> ms = new ArrayList<>(c.miembros().stream().filter(m -> !m.id().equals(miembro.id())).toList());
                if (poner) ms.add(miembro);
                return c.withMiembros(List.copyOf(ms));
            });
        }
    }

    /** Pone o quita una etiqueta del Tablero en la tarjeta. */
    record Etiquetar(String tarjeta, Tablero.Etiqueta etiqueta, boolean poner) implements Cambio {
        public String method() { return poner ? "POST" : "DELETE"; }
        public String path() { return "/cards/" + id(tarjeta) + "/idLabels" + (poner ? "" : "/" + id(etiqueta.id())); }
        public Map<String, @Nullable String> params() { return poner ? Map.of("value", id(etiqueta.id())) : Map.of(); }
        public Tablero aplicarA(Tablero t) {
            return editar(t, tarjeta, c -> {
                List<Tablero.Etiqueta> ls = new ArrayList<>(c.etiquetas().stream().filter(l -> !l.id().equals(etiqueta.id())).toList());
                if (poner) ls.add(etiqueta);
                return c.withEtiquetas(List.copyOf(ls));
            });
        }
    }

    /** Crea una tarjeta al final de una Lista. Aparece cuando Trello responde. */
    record Crear(String lista, String nombre) implements Cambio {
        public String method() { return "POST"; }
        public String path() { return "/cards"; }
        public Map<String, @Nullable String> params() { return ordered("idList", id(lista), "name", nombre, "pos", "bottom"); }
        public Tablero aplicarA(Tablero t) { return t; }
    }

    /** Los ids de Trello van en la ruta: solo letras y números, para que nadie cuele otra ruta. */
    private static String id(String s) {
        if (!s.matches("[A-Za-z0-9]+")) throw new IllegalArgumentException("id de Trello no válido");
        return s;
    }

    private static Map<String, @Nullable String> ordered(String... kv) {
        Map<String, @Nullable String> p = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) p.put(kv[i], kv[i + 1]);
        return p;
    }

    private static Tablero editar(Tablero t, String id, UnaryOperator<Tablero.Tarjeta> f) {
        return t.withListas(t.listas().stream().map(l -> new Tablero.Lista(l.id(), l.name(),
            l.tarjetas().stream().map(c -> c.id().equals(id) ? f.apply(c) : c).toList())).toList());
    }
}
