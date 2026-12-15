package smp.carpet428.tablero;

import java.util.Locale;

/** Un error al leer el Tablero. El mensaje nunca lleva el token. */
public final class TrelloException extends Exception {
    public enum Kind {
        /** El token de la Cuenta del servidor ya no vale (anulado o revocado): lo tiene que cambiar un admin. */
        SESION_INVALIDA,
        /** La Cuenta del servidor no ve este Tablero, el Tablero no existe o falta configurarlo. */
        SIN_ACCESO,
        /** Red, límite de peticiones o error de Trello: se reintenta al volver a abrir. */
        FALLO,
        /** El servidor no aceptó el cambio: la regla tableroCambios no lo deja o no es de este Tablero. */
        RECHAZADO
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
