package smp.carpet428.tablero;

import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jetbrains.annotations.Nullable;

/** Saca el id del Tablero de lo que pega un OP en "Cambiar tablero": una URL de Trello o el id suelto. */
public final class TableroUrl {
    private static final Pattern URL = Pattern.compile("^(?:https?://)?(?:www\\.)?trello\\.com/b/([A-Za-z0-9]+)(?:[/?#].*)?$");
    /** Enlace corto (8 caracteres) o id completo (24 hexadecimales). */
    private static final Pattern ID = Pattern.compile("^[A-Za-z0-9]{8,24}$");

    private TableroUrl() {}

    public static @Nullable String boardId(@Nullable String text) {
        if (text == null) return null;
        String s = text.strip();
        Matcher url = URL.matcher(s);
        if (url.matches()) return ID.matcher(url.group(1)).matches() ? url.group(1) : null;
        return ID.matcher(s).matches() ? s : null;
    }
}
