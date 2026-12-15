package smp.carpet428.tablero;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import com.google.gson.Gson;
import java.time.Duration;

/**
 * Lee y cambia el Tablero en la API de Trello con la API key y el token de la Cuenta del servidor.
 * El token va en la cabecera Authorization, nunca en la URL, para que no acabe en logs.
 */
public final class TrelloHttp implements TableroCache.Fetcher {
    private static final String API = "https://api.trello.com/1";
    private static final String BOARD_QUERY = "fields=name,url&lists=open&cards=open"
        + "&card_fields=name,desc,labels,start,due,dueComplete,dateLastActivity,cover,shortUrl,idMembers,idList,pos,closed"
        + "&card_attachments=true&card_attachment_fields=name,url,date,pos"
        + "&card_customFieldItems=true&customFields=true"
        + "&checklists=all&members=all&member_fields=initials,fullName&labels=all&label_fields=name,color"
        + "&actions=commentCard&actions_limit=1000&action_fields=type,date,data&action_memberCreator_fields=fullName";

    private static final Gson GSON = new com.google.gson.GsonBuilder().serializeNulls().create();

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private final String apiKey;

    public TrelloHttp(String apiKey) {
        this.apiKey = apiKey;
    }

    @Override
    public Tablero fetch(String boardId, String token) throws TrelloException {
        String raw = fetchRaw(boardId, token);
        try {
            return TableroParser.parse(raw);
        } catch (RuntimeException e) {
            throw new TrelloException(TrelloException.Kind.FALLO, "respuesta no esperada de Trello");
        }
    }

    /** La respuesta de Trello tal cual, para mandarla a los clientes. */
    public String fetchRaw(String boardId, String token) throws TrelloException {
        if (!boardId.matches("[A-Za-z0-9]+")) throw new TrelloException(TrelloException.Kind.SIN_ACCESO, "id no válido");
        HttpResponse<String> res = send(HttpRequest.newBuilder(URI.create(API + "/boards/" + boardId + "?" + BOARD_QUERY)).GET(), token);
        if (res.statusCode() != 200) throw TrelloException.fromResponse(res.statusCode(), res.body());
        return res.body();
    }

    /** El tablero en el que está ahora una tarjeta o lista ({@code tipo} "cards" o "lists"); "" si ya no existe. */
    public String idBoard(String tipo, String id, String token) throws TrelloException {
        if (!(tipo.equals("cards") || tipo.equals("lists")) || !id.matches("[A-Za-z0-9]+"))
            throw new TrelloException(TrelloException.Kind.RECHAZADO, "id no válido");
        HttpResponse<String> res = send(HttpRequest.newBuilder(URI.create(API + "/" + tipo + "/" + id + "?fields=idBoard")).GET(), token);
        if (res.statusCode() == 404) return "";
        if (res.statusCode() != 200) throw TrelloException.fromResponse(res.statusCode(), res.body());
        try {
            return GSON.fromJson(res.body(), com.google.gson.JsonObject.class).get("idBoard").getAsString();
        } catch (RuntimeException e) {
            throw new TrelloException(TrelloException.Kind.FALLO, "respuesta no esperada de Trello");
        }
    }

    @Override
    public void apply(Cambio cambio, String token) throws TrelloException {
        HttpRequest.BodyPublisher body = cambio.params().isEmpty()
            ? HttpRequest.BodyPublishers.noBody()
            : HttpRequest.BodyPublishers.ofString(GSON.toJson(cambio.params()), StandardCharsets.UTF_8);
        HttpRequest.Builder req = HttpRequest.newBuilder(URI.create(API + cambio.path())).method(cambio.method(), body);
        if (!cambio.params().isEmpty()) req.header("Content-Type", "application/json; charset=utf-8");
        HttpResponse<String> res = send(req, token);
        if (res.statusCode() != 200) throw TrelloException.fromResponse(res.statusCode(), res.body());
    }

    private HttpResponse<String> send(HttpRequest.Builder req, String token) throws TrelloException {
        req.timeout(Duration.ofSeconds(20))
            .header("Accept", "application/json")
            .header("Authorization", "OAuth oauth_consumer_key=\"" + apiKey + "\", oauth_token=\"" + token + "\"");
        try {
            return http.send(req.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new TrelloException(TrelloException.Kind.FALLO, "sin conexión con Trello");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new TrelloException(TrelloException.Kind.FALLO, "interrumpido");
        }
    }
}
