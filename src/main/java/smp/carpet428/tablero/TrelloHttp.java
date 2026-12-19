package smp.carpet428.tablero;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import com.google.gson.Gson;
import com.google.gson.JsonParser;
import java.time.Duration;
import org.jetbrains.annotations.Nullable;

/**
 * Lee y cambia el Tablero en la API de Trello con la API key del servidor y un token: el de la Cuenta
 * del servidor (solo para leer) o el del jugador en su PC.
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
    /** El id de miembro de quien tiene el token, por hash del token (el token no se guarda aquí). */
    private volatile int meFor;
    private volatile String me = "";

    public TrelloHttp(String apiKey) {
        this.apiKey = apiKey;
    }

    /**
     * Lo que el jugador abre en el navegador para dar a 428 Carpet permiso de lectura y escritura.
     * Sin returnUrl, Trello enseña el token en su página para copiarlo.
     */
    public static String authorizeUrl(String apiKey, @Nullable String returnUrl) {
        String url = "https://trello.com/1/authorize?expiration=never&scope=read,write&response_type=token"
            + "&name=" + enc("428 Carpet") + "&key=" + enc(apiKey);
        return returnUrl == null ? url : url + "&callback_method=fragment&return_url=" + enc(returnUrl);
    }

    @Override
    public Tablero fetch(String boardId, String token) throws TrelloException {
        String raw = fetchRaw(boardId, token);
        try {
            return TableroParser.parse(raw).withYo(me(token));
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

    /** El id de miembro de Trello del jugador, para saber en qué tarjetas está. "" si no se pudo leer. */
    private String me(String token) {
        if (meFor == token.hashCode() && !me.isEmpty()) return me;
        try {
            HttpResponse<String> res = send(HttpRequest.newBuilder(URI.create(API + "/members/me?fields=id")).GET(), token);
            if (res.statusCode() != 200) return "";
            String id = JsonParser.parseString(res.body()).getAsJsonObject().get("id").getAsString();
            me = id;
            meFor = token.hashCode();
            return id;
        } catch (TrelloException | RuntimeException e) {
            return "";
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

    /** "Cerrar sesión": anula el token en Trello. Devuelve true si Trello lo dio por anulado. */
    public boolean revoke(String token) {
        try {
            HttpResponse<String> res = send(HttpRequest.newBuilder(URI.create(API + "/tokens/" + enc(token))).DELETE(), token);
            return res.statusCode() == 200 || res.statusCode() == 401 || res.statusCode() == 404;
        } catch (TrelloException e) {
            return false;
        }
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

    private static String enc(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8);
    }
}
