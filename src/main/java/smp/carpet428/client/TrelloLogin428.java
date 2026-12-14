package smp.carpet428.client;

import com.sun.net.httpserver.HttpServer;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import com.mojang.blaze3d.Blaze3D;
import org.jetbrains.annotations.Nullable;
import smp.carpet428.tablero.TrelloHttp;

/**
 * "Iniciar sesión con Trello": abre el navegador y recoge el token en http://localhost:42800/callback
 * (el origen permitido de la API key). Si el puerto está ocupado o no llega nada en 2 minutos,
 * el jugador pega el token que le enseña Trello.
 */
public final class TrelloLogin428 {
    public static final int PORT = 42800;
    private static final String RETURN_URL = "http://localhost:" + PORT + "/callback";
    private static final long TIMEOUT_MIN = 2;

    public enum Phase { IDLE, ESPERANDO, PEGAR }

    private static Phase phase = Phase.IDLE;
    private static final List<HttpServer> servers = new ArrayList<>();
    private static @Nullable CompletableFuture<String> pending;

    /** Uno solo para todos los logins: crear un SecureRandom cada vez es caro y no da más azar. */
    private static final SecureRandom RANDOM = new SecureRandom();

    private TrelloLogin428() {}

    public static Phase phase() { return phase; }

    /** Abre el navegador y espera el token; al llegar se guarda y se llama a onToken en el hilo del juego. */
    public static synchronized void start(String apiKey, Consumer<String> onToken) {
        cancel();
        byte[] seed = new byte[16];
        RANDOM.nextBytes(seed);
        String nonce = HexFormat.of().formatHex(seed);
        CompletableFuture<String> result = new CompletableFuture<>();
        pending = result;
        // "localhost" puede ir a 127.0.0.1 o a ::1 según el navegador: se escucha en los dos.
        for (String host : new String[] {"127.0.0.1", "::1"}) {
            try {
                HttpServer s = HttpServer.create(new InetSocketAddress(InetAddress.getByName(host), PORT), 0);
                s.createContext("/callback", ex -> {
                    byte[] html = callbackPage(nonce).getBytes(StandardCharsets.UTF_8);
                    ex.getResponseHeaders().add("Content-Type", "text/html; charset=utf-8");
                    ex.getResponseHeaders().add("Cache-Control", "no-store");
                    ex.sendResponseHeaders(200, html.length);
                    ex.getResponseBody().write(html);
                    ex.close();
                });
                s.createContext("/token", ex -> {
                    String body = "POST".equals(ex.getRequestMethod())
                        ? new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8) : "";
                    ex.sendResponseHeaders(204, -1);
                    ex.close();
                    // Solo la página /callback conoce el nonce: otra web no puede colar su token.
                    if (body.startsWith(nonce + "\n")) result.complete(body.substring(nonce.length() + 1).strip());
                });
                s.start();
                servers.add(s);
            } catch (Exception ignored) { }
        }
        if (servers.isEmpty()) {
            paste(apiKey);
            return;
        }
        phase = Phase.ESPERANDO;
        Blaze3D.openUri(java.net.URI.create(TrelloHttp.authorizeUrl(apiKey, RETURN_URL)));
        result.orTimeout(TIMEOUT_MIN, TimeUnit.MINUTES).whenComplete((token, error) -> Minecraft.getInstance().execute(() -> {
            synchronized (TrelloLogin428.class) {
                if (pending != result) return;
                stopServers();
                pending = null;
                if (error == null && isToken(token)) {
                    phase = Phase.IDLE;
                    onToken.accept(token);
                } else if (error != null) {
                    paste(apiKey);
                } else {
                    phase = Phase.IDLE; // el jugador canceló en Trello
                }
            }
        }));
    }

    /** Plan B: Trello enseña el token en su página y el jugador lo pega. */
    public static synchronized void paste(String apiKey) {
        stopServers();
        phase = Phase.PEGAR;
        Blaze3D.openUri(java.net.URI.create(TrelloHttp.authorizeUrl(apiKey, null)));
    }

    /** El token que pegó el jugador; false si no parece un token. */
    public static synchronized boolean submitPasted(String text, Consumer<String> onToken) {
        String token = text == null ? "" : text.strip();
        if (!isToken(token)) return false;
        phase = Phase.IDLE;
        onToken.accept(token);
        return true;
    }

    public static synchronized void cancel() {
        stopServers();
        if (pending != null) pending.cancel(false);
        pending = null;
        phase = Phase.IDLE;
    }

    static boolean isToken(@Nullable String s) {
        return s != null && s.matches("[A-Za-z0-9]{32,256}");
    }

    private static void stopServers() {
        servers.forEach(s -> s.stop(0));
        servers.clear();
    }

    private static String callbackPage(String nonce) {
        return """
            <!doctype html><meta charset="utf-8"><title>428 Carpet</title>
            <body style="font-family:sans-serif;padding:2em;background:#1e1f22;color:#e8e8e8">
            <p id="m">Conectando con Minecraft…</p>
            <script>
              const p = new URLSearchParams(location.hash.slice(1));
              const t = p.get('token');
              history.replaceState(null, '', location.pathname);
              if (t) {
                fetch('/token', {method: 'POST', body: '%s\\n' + t})
                  .then(() => document.getElementById('m').textContent = 'Listo. Ya puedes cerrar esta pestaña y volver a Minecraft.')
                  .catch(() => document.getElementById('m').textContent = 'No se pudo avisar a Minecraft. Vuelve al juego e inténtalo otra vez.');
              } else {
                fetch('/token', {method: 'POST', body: '%s\\n'});
                document.getElementById('m').textContent = 'Autorización cancelada.';
              }
            </script>
            """.formatted(nonce, nonce);
    }
}
