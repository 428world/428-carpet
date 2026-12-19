package smp.carpet428.tablero;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jetbrains.annotations.Nullable;

/** Convierte la respuesta de GET /1/boards/{id} en un {@link Tablero}. */
public final class TableroParser {
    private static final DateTimeFormatter FECHA = DateTimeFormatter.ofPattern("d/M/yyyy");

    /** "[nick] " al principio de un comentario: el jugador por el que lo escribió el servidor. */
    private static final Pattern NICK = Pattern.compile("^\\[([A-Za-z0-9_]{1,16})\\] ");

    private TableroParser() {}

    /** Lo que comparten todas las tarjetas del Tablero: miembros, checklists, campos y comentarios. */
    private record Contexto(Map<String, Tablero.Miembro> miembros, Map<String, List<Tablero.Checklist>> checklists,
                            List<JsonObject> campos, Map<String, List<Tablero.Comentario>> comentarios) {}

    public static Tablero parse(String json) {
        JsonObject board = JsonParser.parseString(json).getAsJsonObject();
        Map<String, Tablero.Miembro> miembros = new HashMap<>();
        for (JsonElement e : array(board, "members")) {
            JsonObject m = e.getAsJsonObject();
            miembros.put(str(m, "id"), new Tablero.Miembro(str(m, "id"), str(m, "initials"), str(m, "fullName")));
        }
        Map<String, List<Tablero.Checklist>> checklists = new HashMap<>();
        for (JsonObject k : open(board, "checklists")) {
            List<Tablero.Item> items = new ArrayList<>();
            for (JsonObject i : open(k, "checkItems")) {
                Tablero.Miembro m = miembros.get(str(i, "idMember"));
                items.add(new Tablero.Item(str(i, "id"), str(i, "name"), "complete".equals(str(i, "state")), instant(i, "due"),
                    m == null || m.nombre().isEmpty() ? null : m.nombre()));
            }
            checklists.computeIfAbsent(str(k, "idCard"), id -> new ArrayList<>()).add(new Tablero.Checklist(str(k, "id"), str(k, "name"), List.copyOf(items)));
        }
        Map<String, List<Tablero.Comentario>> comentarios = new HashMap<>();
        for (JsonElement e : array(board, "actions")) {
            JsonObject a = e.getAsJsonObject();
            if (!"commentCard".equals(str(a, "type"))) continue;
            JsonObject data = obj(a, "data");
            String autor = str(obj(a, "memberCreator"), "fullName");
            String texto = str(data, "text");
            // Los antiguos que escribió la Cuenta del servidor por un jugador llevan "[nick] " delante (ADR 0003).
            Matcher nick = NICK.matcher(texto);
            if (nick.find()) {
                autor = nick.group(1);
                texto = texto.substring(nick.end());
            }
            comentarios.computeIfAbsent(str(obj(data, "card"), "id"), id -> new ArrayList<>())
                .add(new Tablero.Comentario(autor, instant(a, "date"), texto));
        }
        // Del más nuevo al más viejo, como en Trello.
        Comparator<Tablero.Comentario> nuevo = Comparator.comparing(Tablero.Comentario::fecha, Comparator.nullsLast(Comparator.reverseOrder()));
        comentarios.values().forEach(l -> l.sort(nuevo));

        Contexto ctx = new Contexto(miembros, checklists, open(board, "customFields"), comentarios);
        List<JsonObject> cards = open(board, "cards");
        List<Tablero.Lista> listas = new ArrayList<>();
        for (JsonObject list : open(board, "lists")) {
            String id = str(list, "id");
            List<Tablero.Tarjeta> tarjetas = new ArrayList<>();
            for (JsonObject card : cards) {
                if (id.equals(str(card, "idList"))) tarjetas.add(tarjeta(card, ctx));
            }
            listas.add(new Tablero.Lista(id, str(list, "name"), List.copyOf(tarjetas)));
        }
        List<Tablero.Etiqueta> etiquetas = new ArrayList<>();
        for (JsonElement e : array(board, "labels")) etiquetas.add(etiqueta(e.getAsJsonObject()));
        List<Tablero.Miembro> todos = new ArrayList<>();
        for (JsonElement e : array(board, "members")) {
            Tablero.Miembro m = miembros.get(str(e.getAsJsonObject(), "id"));
            if (m != null) todos.add(m);
        }
        return new Tablero(str(board, "name"), str(board, "url"), List.copyOf(listas), "", List.copyOf(etiquetas), List.copyOf(todos));
    }

    private static Tablero.Etiqueta etiqueta(JsonObject l) {
        String color = str(l, "color");
        return new Tablero.Etiqueta(str(l, "id"), str(l, "name"), color.isEmpty() ? null : color);
    }

    private static Tablero.Tarjeta tarjeta(JsonObject card, Contexto ctx) {
        List<Tablero.Etiqueta> etiquetas = new ArrayList<>();
        for (JsonElement e : array(card, "labels")) etiquetas.add(etiqueta(e.getAsJsonObject()));
        List<Tablero.Miembro> miembros = new ArrayList<>();
        for (JsonElement e : array(card, "idMembers")) {
            Tablero.Miembro m = ctx.miembros().get(e.getAsString());
            if (m != null && !m.iniciales().isEmpty()) miembros.add(m);
        }
        List<Tablero.Adjunto> adjuntos = new ArrayList<>();
        for (JsonObject a : open(card, "attachments")) adjuntos.add(new Tablero.Adjunto(str(a, "name"), str(a, "url"), instant(a, "date")));
        String portada = str(obj(card, "cover"), "color");
        String id = str(card, "id");
        return new Tablero.Tarjeta(id, str(card, "name"), str(card, "desc"), str(card, "shortUrl"), List.copyOf(etiquetas),
            instant(card, "start"), instant(card, "due"), bool(card, "dueComplete"), instant(card, "dateLastActivity"),
            portada.isEmpty() ? null : portada, List.copyOf(miembros),
            List.copyOf(ctx.checklists().getOrDefault(id, List.of())), List.copyOf(adjuntos), campos(card, ctx.campos()),
            List.copyOf(ctx.comentarios().getOrDefault(id, List.of())), num(card, "pos"));
    }

    /** Los campos personalizados con valor en esta tarjeta, en el orden en que los define el Tablero. */
    private static List<Tablero.Campo> campos(JsonObject card, List<JsonObject> defs) {
        Map<String, JsonObject> valores = new HashMap<>();
        for (JsonElement e : array(card, "customFieldItems")) {
            JsonObject v = e.getAsJsonObject();
            valores.put(str(v, "idCustomField"), v);
        }
        List<Tablero.Campo> out = new ArrayList<>();
        for (JsonObject def : defs) {
            JsonObject v = valores.get(str(def, "id"));
            if (v == null) continue;
            String valor = valor(def, v);
            if (valor != null && !valor.isEmpty()) out.add(new Tablero.Campo(str(def, "name"), valor));
        }
        return List.copyOf(out);
    }

    private static @Nullable String valor(JsonObject def, JsonObject item) {
        JsonObject v = obj(item, "value");
        return switch (str(def, "type")) {
            case "list" -> {
                String opt = str(item, "idValue");
                for (JsonElement e : array(def, "options")) {
                    JsonObject o = e.getAsJsonObject();
                    if (opt.equals(str(o, "id"))) yield str(obj(o, "value"), "text");
                }
                yield null;
            }
            case "checkbox" -> "true".equals(str(v, "checked")) ? "Sí" : "No";
            case "date" -> {
                Instant d = instant(v, "date");
                yield d == null ? null : FECHA.format(d.atZone(ZoneId.systemDefault()));
            }
            case "number" -> str(v, "number");
            default -> str(v, "text");
        };
    }

    /** Los elementos no archivados de un array, ordenados por pos como en Trello. */
    private static List<JsonObject> open(JsonObject parent, String key) {
        List<JsonObject> out = new ArrayList<>();
        for (JsonElement e : array(parent, key)) {
            JsonObject o = e.getAsJsonObject();
            if (!bool(o, "closed")) out.add(o);
        }
        out.sort(Comparator.comparingDouble(o -> num(o, "pos")));
        return out;
    }

    private static JsonArray array(JsonObject o, String key) {
        JsonElement e = o.get(key);
        return e != null && e.isJsonArray() ? e.getAsJsonArray() : new JsonArray();
    }

    private static JsonObject obj(JsonObject o, String key) {
        JsonElement e = o.get(key);
        return e != null && e.isJsonObject() ? e.getAsJsonObject() : new JsonObject();
    }

    static String str(JsonObject o, String key) {
        JsonElement e = o.get(key);
        return e == null || e.isJsonNull() || !e.isJsonPrimitive() ? "" : e.getAsString();
    }

    private static @Nullable Instant instant(JsonObject o, String key) {
        String s = str(o, key);
        if (s.isEmpty()) return null;
        try {
            return Instant.parse(s);
        } catch (java.time.format.DateTimeParseException e) {
            return null;
        }
    }

    private static boolean bool(JsonObject o, String key) {
        JsonElement e = o.get(key);
        return e != null && !e.isJsonNull() && e.getAsBoolean();
    }

    private static double num(JsonObject o, String key) {
        JsonElement e = o.get(key);
        return e == null || e.isJsonNull() ? 0 : e.getAsDouble();
    }
}
