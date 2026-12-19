package smp.carpet428.tablero;

import java.util.Locale;

/** Un error al leer el Tablero. El mensaje nunca lleva el token. */
public final class TrelloException extends Exception {
    public enum Kind {
        /** El token ya no vale (anulado o revocado): el jugador inicia sesión otra vez, o un admin cambia el del servidor. */
        SESION_INVALIDA,
        /** La cuenta no tiene acceso a este Tablero, el Tablero no existe o falta configurarlo. */
        SIN_ACCESO,
        /** Red, límite de peticiones o error de Trello: se reintenta al volver a abrir. */
        FALLO
    }

    private final Kind kind;

    public TrelloException(Kind kind, String message) {
        super(message);
        this.kind = kind;
    }

    public Kind kind() { return kind; }

    /** Clasifica una respuesta de error de la API de Trello. */
    public static TrelloException fromResponse(int status, String body) {
        String b = body == null ? "" : body.strip();
        String lower = b.toLowerCase(Locale.ROOT);
        String msg = "HTTP " + status + (b.isEmpty() ? "" : ": " + (b.length() > 120 ? b.substring(0, 120) : b));
        if (status == 401 && lower.contains("token")) return new TrelloException(Kind.SESION_INVALIDA, msg);
        if (status == 400 || status == 401 || status == 403 || status == 404) return new TrelloException(Kind.SIN_ACCESO, msg);
        return new TrelloException(Kind.FALLO, msg);
    }
}
