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
import java.util.Locale;
import java.util.stream.Stream;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Decide qué Mapa y qué favoritos tocan en cada conexión a partir de la Identidad del servidor (ADR 0005). No usa clases de Minecraft:
 * quien la llama le da los datos de la conexión y la carpeta de los Mapas. Se puede usar desde cualquier hilo.
 */
public final class IdentidadServidor {
    /** Longitud máxima de cada id que manda el servidor. */
    public static final int MAX_ID = 64;

    /** Lo que manda el servidor: {@code servidor} lo distingue de los demás y {@code mapa}, además, distingue su semilla. */
    public record Ids(String servidor, String mapa) {
        private boolean valen() { return vale(servidor) && vale(mapa); }
        private static boolean vale(String id) { return id != null && !id.isBlank() && id.length() <= MAX_ID; }
    }

    /** Spawn del mundo que manda el servidor al entrar. Lo tiene cualquier servidor, también sin el mod. */
    public record Spawn(String dimension, int x, int y, int z) { }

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
        private volatile Favoritos.Clave favoritos;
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

    private static final SecureRandom RANDOM = new SecureRandom();

    /** Secreto aleatorio para un servidor que aún no lo tiene. */
    public static String nuevoSecreto() {
        byte[] b = new byte[32]; RANDOM.nextBytes(b);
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

    /**
     * Fija el Mapa de un servidor cuando llega su spawn, también si ha mandado ids; {@code direccion} es {@code null} si no
     * se conoce. Vale el primer spawn de la conexión: los siguientes no cambian nada.
     */
    public synchronized void resolverServidor(String direccion, Spawn spawn) {
        String clave = direccion != null ? "mp:" + direccion : "?", antigua = carpetaAntigua(clave);
        String porSpawn = "spawn-" + sha256(spawn.x + " " + spawn.y + " " + spawn.z + " " + spawn.dimension + " " + clave);
        if (actual.ids != null) resolver("id-" + sha256(actual.ids.mapa), porSpawn, antigua);
        else resolver(porSpawn, antigua);
    }

    /**
     * Fija el Mapa del anfitrión de un mundo de un jugador: el de su carpeta y su semilla, para que un mundo recreado en la
     * misma carpeta tenga otro. Hereda el antiguo, que iba solo por carpeta. Los ids de su propio servidor no cuentan.
     */
    public synchronized void resolverUnJugador(String mundo, long semilla) { resolver("sp-" + sha256(semilla + ":" + mundo), carpetaAntigua("sp:" + mundo)); }

    /** {@code origenes}: carpetas de las que puede heredar, por orden de preferencia. */
    private void resolver(String carpeta, String... origenes) {
        if (actual.mapa != null) return;
        actual.origenes = Stream.of(origenes).map(o -> new Mapa(cache.resolve(o))).toList();
        actual.mapa = new Mapa(cache.resolve(carpeta)); // Lo último: al verlo otro hilo, lo demás ya está.
    }

    /**
     * Fija los favoritos al entrar a un servidor. No cambian con la semilla ni esperan al Mapa. Las direcciones van en
     * minúsculas, así que la mayúscula inicial de las demás claves evita que coincidan.
     */
    public synchronized void fijarFavoritosDeServidor(String direccion) {
        String antigua = direccion != null ? direccion.toLowerCase(Locale.ROOT) : "local";
        fijarFavoritos(actual.ids != null ? new Favoritos.Clave("Servidor:" + sha256(actual.ids.servidor), antigua) : new Favoritos.Clave(antigua, null));
    }

    /** Fija los favoritos del anfitrión de un mundo de un jugador: los de su carpeta, aunque cambie la semilla. */
    public synchronized void fijarFavoritosDeUnJugador(String mundo) { fijarFavoritos(new Favoritos.Clave("Mundo:" + mundo, "local")); }

    private void fijarFavoritos(Favoritos.Clave clave) { if (actual.favoritos == null) actual.favoritos = clave; }

    /** Los favoritos que se guardan en ese archivo. */
    public Favoritos favoritos(Path archivo) { return new Favoritos(archivo, () -> actual.favoritos); }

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
