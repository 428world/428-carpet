package smp.carpet428.exploration;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.List;
import java.util.stream.Stream;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Decide qué Mapa toca en cada conexión a partir de la Identidad del servidor (ADR 0005). No usa clases de Minecraft:
 * quien la llama le da los datos de la conexión y la carpeta de caché. Se puede usar desde cualquier hilo.
 */
public final class IdentidadServidor {
    /** Longitud máxima de cada id que manda el servidor. */
    public static final int MAX_ID = 64;

    /** Lo que manda el servidor: {@code servidor} lo distingue de los demás y {@code mapa}, además, distingue su semilla. */
    public record Ids(String servidor, String mapa) {
        private boolean valen() { return vale(servidor) && vale(mapa); }
        private static boolean vale(String id) { return id != null && !id.isBlank() && id.length() <= MAX_ID; }
    }

    /** Un Mapa guardado: la carpeta con las teselas de todas sus dimensiones. */
    public record Mapa(Path carpeta) { }

    /**
     * Una conexión. Su Mapa se fija una vez y ya no cambia, así que lo que empieza en ella (pintar, leer, guardar) se
     * queda con este objeto y sigue yendo a su Mapa aunque después se entre a otro servidor.
     */
    public static final class Conexion {
        private Ids ids;
        private List<Mapa> origenes = List.of();
        private volatile Mapa mapa;
        private Conexion() { }

        /** {@code null} hasta que la identidad está resuelta: mientras tanto no se lee ni se escribe ningún Mapa. */
        public Mapa mapa() { return mapa; }

        /** Mapas antiguos de los que puede heredar el suyo, por orden de preferencia. Vacío si no está resuelta. */
        public List<Mapa> origenes() { return mapa != null ? origenes : List.of(); }

        /**
         * Si su Mapa no existe todavía, le da el primero de los antiguos que haya. Lo mueve entero, así que solo lo hereda
         * uno. Hay que llamarlo antes de leer o escribir en él y sin nada a medias en los antiguos.
         *
         * @throws IOException si no se puede mover: el Mapa empieza vacío y el antiguo se queda donde estaba
         */
        public void heredar() throws IOException {
            if (mapa == null || Files.exists(mapa.carpeta, LinkOption.NOFOLLOW_LINKS)) return;
            for (Mapa origen : origenes) {
                if (!Files.isDirectory(origen.carpeta)) continue;
                // De una vez o nada: si no, Java podría copiarlo fichero a fichero y dejarlo a medias.
                Files.move(origen.carpeta, mapa.carpeta, StandardCopyOption.ATOMIC_MOVE);
                return;
            }
        }
    }

    // ---------- En el servidor ----------

    /** Secreto aleatorio para un servidor que aún no lo tiene. */
    public static String nuevoSecreto() {
        byte[] b = new byte[32]; new SecureRandom().nextBytes(b);
        return HexFormat.of().formatHex(b);
    }

    /**
     * Ids que manda un servidor con ese secreto y esa semilla, o {@code null} si no tiene secreto. Con ellos no se puede
     * comprobar si una semilla es la buena: haría falta el secreto, que nunca sale del servidor.
     */
    public static Ids ids(String secreto, long semilla) {
        if (secreto.isBlank()) return null;
        return new Ids(hmac(secreto, "servidor"), hmac(secreto, "mapa:" + semilla));
    }

    private static String hmac(String secreto, String texto) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secreto.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(texto.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) { throw new IllegalStateException(e); }
    }

    // ---------- En el cliente ----------

    private final Path cache;
    private volatile Conexion actual = new Conexion();

    public IdentidadServidor(Path cache) { this.cache = cache; }

    /** La conexión en curso; nunca {@code null}. */
    public Conexion conexion() { return actual; }

    /** Empieza otra conexión o se acaba la que había: no queda nada de la anterior. */
    public synchronized void olvidar() { actual = new Conexion(); }

    /** Ids que manda el servidor antes de entrar al mundo. Los que no valen se ignoran, como si no los mandara. */
    public synchronized void recibir(Ids ids) { if (actual.mapa == null && ids.valen()) actual.ids = ids; }

    /** Fija el Mapa al entrar a un servidor; {@code direccion} es {@code null} si no se conoce. */
    public synchronized void resolverServidor(String direccion) {
        String antigua = carpetaAntigua(direccion != null ? "mp:" + direccion : "?");
        if (actual.ids != null) resolver("id-" + sha256(actual.ids.mapa), antigua);
        else resolver(antigua);
    }

    /** Fija el Mapa del anfitrión de un mundo de un jugador; los ids de su propio servidor no cuentan. */
    public synchronized void resolverUnJugador(String mundo) { resolver(carpetaAntigua("sp:" + mundo)); }

    /** {@code origenes}: carpetas de las que puede heredar, por orden de preferencia. */
    private void resolver(String carpeta, String... origenes) {
        if (actual.mapa != null) return;
        actual.origenes = Stream.of(origenes).map(o -> new Mapa(cache.resolve(o))).toList();
        actual.mapa = new Mapa(cache.resolve(carpeta)); // Lo último: al verlo otro hilo, lo demás ya está.
    }

    /** Nombre de carpeta de antes de la Identidad del servidor (FNV-1a). No se puede cambiar: ya hay Mapas guardados así. */
    private static String carpetaAntigua(String clave) {
        long h = 0xcbf29ce484222325L; for (char ch : clave.toCharArray()) { h ^= ch; h *= 0x100000001b3L; }
        return Long.toHexString(h);
    }

    /** Lo que venga del servidor solo llega a una ruta pasado por aquí. */
    private static String sha256(String texto) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(texto.getBytes(StandardCharsets.UTF_8))); }
        catch (GeneralSecurityException e) { throw new IllegalStateException(e); }
    }
}
