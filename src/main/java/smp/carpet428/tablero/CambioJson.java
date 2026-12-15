package smp.carpet428.tablero;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.time.Instant;
import java.util.Locale;
import org.jetbrains.annotations.Nullable;

/**
 * Un {@link Cambio} por la red: el cliente lo manda con ids y el servidor lo rehace contra su copia del
 * Tablero. El servidor no se fía del cliente: todo id tiene que ser de este Tablero (ADR 0003), para que
 * nadie use la Cuenta del servidor para tocar otro tablero.
 */
public final class CambioJson {
    /** Lo más largo que admite Trello en un título, una descripción o un comentario. */
    static final int MAX_TEXTO = 16_384;

    private CambioJson() {}

    public static String toJson(Cambio cambio) {
        JsonObject o = new JsonObject();
        o.addProperty("t", cambio.getClass().getSimpleName());
        switch (cambio) {
            case Cambio.MarcarItem c -> { o.addProperty("tarjeta", c.tarjeta()); o.addProperty("item", c.item()); o.addProperty("hecho", c.hecho()); }
            case Cambio.NuevoItem c -> { o.addProperty("tarjeta", c.tarjeta()); o.addProperty("checklist", c.checklist()); o.addProperty("texto", c.nombre()); }
            case Cambio.NuevaChecklist c -> { o.addProperty("tarjeta", c.tarjeta()); o.addProperty("texto", c.nombre()); }
            case Cambio.Completar c -> { o.addProperty("tarjeta", c.tarjeta()); o.addProperty("hecho", c.hecho()); }
            case Cambio.Vencer c -> { o.addProperty("tarjeta", c.tarjeta()); if (c.due() != null) o.addProperty("due", c.due().toString()); }
            case Cambio.Renombrar c -> { o.addProperty("tarjeta", c.tarjeta()); o.addProperty("texto", c.nombre()); }
            case Cambio.Describir c -> { o.addProperty("tarjeta", c.tarjeta()); o.addProperty("texto", c.desc()); }
            case Cambio.Archivar c -> o.addProperty("tarjeta", c.tarjeta());
            case Cambio.Mover c -> { o.addProperty("tarjeta", c.tarjeta()); o.addProperty("lista", c.lista()); o.addProperty("pos", c.pos()); }
            case Cambio.Comentar c -> { o.addProperty("tarjeta", c.tarjeta()); o.addProperty("texto", c.texto()); }
            case Cambio.Asignar c -> { o.addProperty("tarjeta", c.tarjeta()); o.addProperty("miembro", c.miembro().id()); o.addProperty("hecho", c.poner()); }
            case Cambio.Etiquetar c -> { o.addProperty("tarjeta", c.tarjeta()); o.addProperty("etiqueta", c.etiqueta().id()); o.addProperty("hecho", c.poner()); }
            case Cambio.Crear c -> { o.addProperty("lista", c.lista()); o.addProperty("texto", c.nombre()); }
        }
        return o.toString();
    }

    /**
     * Rehace el cambio que pide {@code nick} contra el Tablero {@code t}. Los comentarios llevan
     * delante el nick, porque en Trello los escribe la Cuenta del servidor.
     * @throws IllegalArgumentException si no es un cambio válido para este Tablero
     */
    public static Cambio fromJson(String json, Tablero t, String nick) {
        JsonObject o;
        try {
            o = JsonParser.parseString(json).getAsJsonObject();
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("cambio ilegible");
        }
        String tipo = str(o, "t");
        if (tipo.equals("Crear")) return new Cambio.Crear(lista(t, str(o, "lista")), texto(o, false));
        if (tipo.equals("Mover")) {
            double pos = o.has("pos") ? o.get("pos").getAsDouble() : -1;
            if (!Double.isFinite(pos) || pos <= 0) throw new IllegalArgumentException("posición no válida");
            return new Cambio.Mover(tarjeta(t, o).id(), lista(t, str(o, "lista")), pos);
        }
        Tablero.Tarjeta card = tarjeta(t, o);
        String id = card.id();
        return switch (tipo) {
            case "MarcarItem" -> {
                String item = str(o, "item");
                boolean existe = card.checklists().stream().flatMap(k -> k.items().stream()).anyMatch(i -> i.id().equals(item) && !item.isEmpty());
                if (!existe) throw new IllegalArgumentException("elemento de otra tarjeta");
                yield new Cambio.MarcarItem(id, item, bool(o, "hecho"));
            }
            case "NuevoItem" -> {
                String k = str(o, "checklist");
                if (k.isEmpty() || card.checklists().stream().noneMatch(c -> c.id().equals(k))) throw new IllegalArgumentException("checklist de otra tarjeta");
                yield new Cambio.NuevoItem(id, k, texto(o, false));
            }
            case "NuevaChecklist" -> new Cambio.NuevaChecklist(id, texto(o, false));
            case "Completar" -> new Cambio.Completar(id, bool(o, "hecho"));
            case "Vencer" -> new Cambio.Vencer(id, due(o));
            case "Renombrar" -> new Cambio.Renombrar(id, texto(o, false));
            case "Describir" -> new Cambio.Describir(id, texto(o, true));
            case "Archivar" -> new Cambio.Archivar(id);
            case "Comentar" -> new Cambio.Comentar(id, "[" + nick + "] " + texto(o, false), nick);
            case "Asignar" -> {
                String m = str(o, "miembro");
                Tablero.Miembro miembro = t.miembros().stream().filter(x -> x.id().equals(m) && !m.isEmpty()).findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("no es miembro del Tablero"));
                yield new Cambio.Asignar(id, miembro, bool(o, "hecho"));
            }
            case "Etiquetar" -> {
                String e = str(o, "etiqueta");
                Tablero.Etiqueta etiqueta = t.etiquetas().stream().filter(x -> x.id().equals(e) && !e.isEmpty()).findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("no es etiqueta del Tablero"));
                yield new Cambio.Etiquetar(id, etiqueta, bool(o, "hecho"));
            }
            default -> throw new IllegalArgumentException("cambio desconocido");
        };
    }

    /** Qué hace el cambio, para el log del servidor (sin textos largos). */
    public static String describir(Cambio c) {
        return c.getClass().getSimpleName().toLowerCase(Locale.ROOT) + " " + c.path();
    }

    private static Tablero.Tarjeta tarjeta(Tablero t, JsonObject o) {
        String id = str(o, "tarjeta");
        Tablero.Tarjeta card = id.isEmpty() ? null : t.tarjeta(id);
        if (card == null) throw new IllegalArgumentException("tarjeta de otro tablero");
        return card;
    }

    private static String lista(Tablero t, String id) {
        if (id.isEmpty() || t.listas().stream().noneMatch(l -> l.id().equals(id))) throw new IllegalArgumentException("lista de otro tablero");
        return id;
    }

    private static String texto(JsonObject o, boolean vacioVale) {
        String s = str(o, "texto");
        if (s.length() > MAX_TEXTO) throw new IllegalArgumentException("texto demasiado largo");
        if (!vacioVale && s.isBlank()) throw new IllegalArgumentException("texto vacío");
        return s;
    }

    private static @Nullable Instant due(JsonObject o) {
        String s = str(o, "due");
        if (s.isEmpty()) return null;
        try {
            return Instant.parse(s);
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("fecha no válida");
        }
    }

    private static boolean bool(JsonObject o, String k) {
        JsonElement e = o.get(k);
        return e != null && e.isJsonPrimitive() && e.getAsBoolean();
    }

    private static String str(JsonObject o, String k) {
        JsonElement e = o.get(k);
        return e == null || !e.isJsonPrimitive() ? "" : e.getAsString();
    }
}
