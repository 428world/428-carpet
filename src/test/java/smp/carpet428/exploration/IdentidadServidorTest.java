package smp.carpet428.exploration;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import smp.carpet428.exploration.IdentidadServidor.Conexion;
import smp.carpet428.exploration.IdentidadServidor.Ids;
import smp.carpet428.exploration.IdentidadServidor.Mapa;
import smp.carpet428.exploration.IdentidadServidor.Spawn;

/** Qué Mapa y qué favoritos tocan en cada conexión. */
class IdentidadServidorTest {
    private static final String PROXY = "play.428.es";

    @TempDir Path cache;
    private IdentidadServidor identidad;

    @BeforeEach
    void crear() { identidad = new IdentidadServidor(cache); }

    private static final Spawn SPAWN = new Spawn("minecraft:overworld", 0, 64, 0), OTRO_SPAWN = new Spawn("minecraft:overworld", 100, 70, -200);

    private Mapa entrar(String direccion, Ids ids) { return entrar(direccion, ids, SPAWN); }

    private Mapa entrar(String direccion, Ids ids, Spawn spawn) {
        identidad.olvidar();
        if (ids != null) identidad.recibir(ids);
        identidad.resolverServidor(direccion, spawn);
        return identidad.conexion().mapa();
    }

    @Test
    void dosServidoresConLaMismaDireccionTienenMapasDistintos() {
        Mapa survival = entrar(PROXY, new Ids("survival", "mapa-survival"));
        Mapa creativo = entrar(PROXY, new Ids("creativo", "mapa-creativo"));
        assertNotEquals(survival, creativo);
        assertEquals(survival, entrar(PROXY, new Ids("survival", "mapa-survival")), "al volver está el mismo");
    }

    @Test
    void elMismoServidorTieneElMismoMapaPorCualquierDireccion() {
        Ids ids = new Ids("survival", "mapa-survival");
        assertEquals(entrar(PROXY, ids), entrar("10.0.0.5:25566", ids));
    }

    @Test
    void otraSemillaEnElMismoServidorEsOtroMapa() {
        assertNotEquals(entrar(PROXY, new Ids("survival", "temporada-1")), entrar(PROXY, new Ids("survival", "temporada-2")));
    }

    @Test
    void sinIdentidadLaMismaDireccionConOtroSpawnEsOtroMapa() {
        Mapa uno = entrar(PROXY, null, SPAWN);
        assertNotEquals(uno, entrar(PROXY, null, OTRO_SPAWN));
        assertNotEquals(uno, entrar(PROXY, null, new Spawn("minecraft:the_nether", 0, 64, 0)), "mismo sitio de otra dimensión");
        assertEquals(uno, entrar(PROXY, null, SPAWN), "al volver está el mismo");
    }

    @Test
    void sinIdentidadElMismoSpawnEnOtraDireccionEsOtroMapa() {
        assertNotEquals(entrar(PROXY, null), entrar("otra.direccion", null));
        assertNotEquals(entrar(PROXY, null), entrar(null, null), "sin dirección conocida");
    }

    @Test
    void conIdentidadElSpawnNoCambiaElMapa() {
        Ids ids = new Ids("survival", "mapa-survival");
        assertEquals(entrar(PROXY, ids, SPAWN), entrar(PROXY, ids, OTRO_SPAWN));
    }

    @Test
    void enCadaConexionValeElPrimerSpawn() {
        Mapa mapa = entrar(PROXY, null, SPAWN);
        identidad.resolverServidor(PROXY, OTRO_SPAWN);
        assertEquals(mapa, identidad.conexion().mapa());
        assertNotEquals(mapa, entrar(PROXY, null, OTRO_SPAWN), "en la siguiente conexión cuenta el nuevo");
    }

    private Mapa jugarSolo(String mundo, long semilla) {
        identidad.olvidar();
        identidad.resolverUnJugador(mundo, semilla);
        return identidad.conexion().mapa();
    }

    @Test
    void enUnJugadorLaMismaCarpetaConOtraSemillaEsOtroMapa() {
        Mapa casa = jugarSolo("/mundos/Casa", 1);
        assertNotEquals(casa, jugarSolo("/mundos/Casa", 2));
        assertNotEquals(casa, jugarSolo("/mundos/Pruebas", 1), "otra carpeta con la misma semilla");
        assertEquals(casa, jugarSolo("/mundos/Casa", 1), "al volver está el mismo");
    }

    @Test
    void elAnfitrionNoUsaLosIdsDeSuPropioServidor() {
        Mapa casa = jugarSolo("/mundos/Casa", 1);
        identidad.olvidar();
        identidad.recibir(new Ids("mi-pc", "mi-mundo"));
        identidad.resolverUnJugador("/mundos/Casa", 1);
        assertEquals(casa, identidad.conexion().mapa());
    }

    @Test
    void unInvitadoPorLanConservaElMapaAunqueCambieElPuerto() {
        Ids anfitrion = new Ids("mi-pc", "mi-mundo");
        assertEquals(entrar("192.168.1.10:51234", anfitrion), entrar("192.168.1.10:60001", anfitrion));
    }

    @Test
    void sinResolverNoHayMapa() {
        assertNull(identidad.conexion().mapa());
        identidad.recibir(new Ids("survival", "mapa-survival"));
        assertNull(identidad.conexion().mapa());
    }

    @Test
    void laIdentidadNoPasaALaSiguienteConexion() {
        Mapa conIdentidad = entrar(PROXY, new Ids("survival", "mapa-survival"));
        identidad.olvidar();
        assertNull(identidad.conexion().mapa());
        identidad.resolverServidor(PROXY, SPAWN);
        Mapa siguiente = identidad.conexion().mapa();
        assertNotEquals(conIdentidad, siguiente);
        assertEquals(entrar(PROXY, null), siguiente, "el de la dirección y el spawn");
    }

    @Test
    void unaVezResueltaLaIdentidadNoCambiaDuranteLaConexion() {
        Mapa mapa = entrar(PROXY, new Ids("survival", "mapa-survival"));
        identidad.recibir(new Ids("otro", "otro"));
        identidad.resolverServidor("otra.direccion", OTRO_SPAWN);
        assertEquals(mapa, identidad.conexion().mapa());
    }

    @Test
    void loEmpezadoEnUnServidorConservaSuMapaDespuesDeCambiar() {
        Mapa survival = entrar(PROXY, new Ids("survival", "mapa-survival"));
        Conexion anterior = identidad.conexion();
        entrar(PROXY, new Ids("creativo", "mapa-creativo"));
        assertEquals(survival, anterior.mapa());
        assertNotSame(anterior, identidad.conexion());
    }

    @Test
    void unIdHostilNoSaleDeLaCarpetaDeCache() {
        for (String id : new String[] {"../../..", "..", "/etc/passwd", "C:\\Windows", "a/../../b", "\0"}) {
            Path carpeta = entrar(PROXY, new Ids(id, id)).carpeta();
            assertEquals(cache, carpeta.normalize().getParent(), id);
        }
    }

    @Test
    void unosIdsVaciosODemasiadoLargosNoSonIdentidad() {
        Mapa porDireccion = entrar(PROXY, null);
        String largo = "a".repeat(IdentidadServidor.MAX_ID + 1);
        assertEquals(porDireccion, entrar(PROXY, new Ids("", "mapa")));
        assertEquals(porDireccion, entrar(PROXY, new Ids("servidor", " ")));
        assertEquals(porDireccion, entrar(PROXY, new Ids("servidor", largo)));
        assertEquals(porDireccion, entrar(PROXY, new Ids(largo, "mapa")));
    }

    // ---------- Herencia del Mapa antiguo ----------

    /** Lo que ya tenía guardado el jugador para esa dirección, con la subcarpeta del formato anterior del mapa de cliente. */
    private Path guardarMapaAntiguo() throws IOException {
        Path antiguo = cache.resolve("e0f9db95bd4e0082");
        guardar(antiguo.resolve("minecraft_overworld/0.0.0.bin"), "servidor");
        guardar(antiguo.resolve("minecraft_overworld_cliente/0.0.0.bin"), "cliente");
        return antiguo;
    }

    private static void guardar(Path tesela, String texto) throws IOException {
        Files.createDirectories(tesela.getParent());
        Files.writeString(tesela, texto);
    }

    /** Entra a un servidor y hace lo que toca antes de leer o escribir su Mapa. */
    private Path entrarYHeredar(String direccion, Ids ids) throws IOException { return entrarYHeredar(direccion, ids, SPAWN); }

    private Path entrarYHeredar(String direccion, Ids ids, Spawn spawn) throws IOException {
        Mapa mapa = entrar(direccion, ids, spawn);
        identidad.conexion().heredar();
        return mapa.carpeta();
    }

    @Test
    void elPrimerServidorHeredaElMapaAntiguoYElSegundoEmpiezaVacio() throws IOException {
        Path antiguo = guardarMapaAntiguo();
        Path survival = entrarYHeredar(PROXY, new Ids("survival", "mapa-survival"));
        Path creativo = entrarYHeredar(PROXY, new Ids("creativo", "mapa-creativo"));
        assertEquals("servidor", Files.readString(survival.resolve("minecraft_overworld/0.0.0.bin")));
        assertEquals("cliente", Files.readString(survival.resolve("minecraft_overworld_cliente/0.0.0.bin")), "formato anterior del mapa de cliente");
        assertFalse(Files.exists(antiguo), "se mueve, no se copia");
        assertFalse(Files.exists(creativo));
    }

    @Test
    void unMapaQueYaExisteNoHeredaNada() throws IOException {
        Ids ids = new Ids("survival", "mapa-survival");
        Path survival = entrar(PROXY, ids).carpeta();
        Files.createDirectories(survival);
        Path antiguo = guardarMapaAntiguo();
        assertEquals(survival, entrarYHeredar(PROXY, ids));
        try (var dentro = Files.list(survival)) { assertEquals(0, dentro.count()); }
        assertEquals("servidor", Files.readString(antiguo.resolve("minecraft_overworld/0.0.0.bin")));
    }

    @Test
    void alVolverSeConservaLoHeredadoYLoNuevo() throws IOException {
        guardarMapaAntiguo();
        Ids ids = new Ids("survival", "mapa-survival");
        guardar(entrarYHeredar(PROXY, ids).resolve("minecraft_overworld/0.1.0.bin"), "nuevo");
        guardarMapaAntiguo();
        Path survival = entrarYHeredar(PROXY, ids);
        assertEquals("nuevo", Files.readString(survival.resolve("minecraft_overworld/0.1.0.bin")));
        assertEquals("servidor", Files.readString(survival.resolve("minecraft_overworld/0.0.0.bin")));
    }

    @Test
    void elMapaAntiguoDeOtraDireccionNoSeHereda() throws IOException {
        Path antiguo = guardarMapaAntiguo();
        assertFalse(Files.exists(entrarYHeredar("otra.direccion", new Ids("survival", "mapa-survival"))));
        assertTrue(Files.exists(antiguo));
    }

    @Test
    void sinIdentidadElPrimerSpawnHeredaElMapaAntiguoYElSegundoEmpiezaVacio() throws IOException {
        Path antiguo = guardarMapaAntiguo();
        Path primero = entrarYHeredar(PROXY, null, SPAWN);
        assertEquals("servidor", Files.readString(primero.resolve("minecraft_overworld/0.0.0.bin")));
        assertEquals("cliente", Files.readString(primero.resolve("minecraft_overworld_cliente/0.0.0.bin")));
        assertFalse(Files.exists(antiguo), "se mueve, no se copia");
        assertFalse(Files.exists(entrarYHeredar(PROXY, null, OTRO_SPAWN)));
    }

    @Test
    void alEmpezarAMandarIdentidadSeConservaElMapaDeEsaDireccionYSpawnAntesQueElAntiguo() throws IOException {
        Path porSpawn = entrarYHeredar(PROXY, null, SPAWN);
        guardar(porSpawn.resolve("minecraft_overworld/0.0.0.bin"), "por spawn");
        Path antiguo = guardarMapaAntiguo();
        Path survival = entrarYHeredar(PROXY, SURVIVAL, SPAWN);
        assertEquals("por spawn", Files.readString(survival.resolve("minecraft_overworld/0.0.0.bin")));
        assertFalse(Files.exists(porSpawn), "se mueve, no se copia");
        assertTrue(Files.exists(antiguo), "solo hereda uno");
    }

    @Test
    void unServidorConIdentidadNoHeredaElMapaDeOtroSpawn() throws IOException {
        Path otro = entrarYHeredar(PROXY, null, OTRO_SPAWN);
        guardar(otro.resolve("minecraft_overworld/0.0.0.bin"), "otro");
        assertFalse(Files.exists(entrarYHeredar(PROXY, SURVIVAL, SPAWN)));
        assertTrue(Files.exists(otro));
    }

    @Test
    void siNoSePuedeMoverEmpiezaVacioYLoAntiguoSeQueda() throws IOException {
        Path antiguo = guardarMapaAntiguo();
        Mapa survival = entrar(PROXY, new Ids("survival", "mapa-survival"));
        cache.toFile().setWritable(false);
        try {
            assumeFalse(Files.isWritable(cache), "este sistema deja escribir igualmente (Windows o root)");
            assertThrows(IOException.class, () -> identidad.conexion().heredar());
        } finally { cache.toFile().setWritable(true); }
        assertFalse(Files.exists(survival.carpeta()));
        assertEquals("servidor", Files.readString(antiguo.resolve("minecraft_overworld/0.0.0.bin")));
        assertEquals("cliente", Files.readString(antiguo.resolve("minecraft_overworld_cliente/0.0.0.bin")));
    }

    @Test
    void unMundoQueYaExistiaHeredaSuMapaYUnoRecreadoEnSuCarpetaNo() throws IOException {
        Path antiguo = cache.resolve("4009e866301245a4"); // El de /mundos/Casa en los discos de los jugadores.
        guardar(antiguo.resolve("minecraft_overworld/0.0.0.bin"), "casa");
        Path casa = jugarSolo("/mundos/Casa", 1).carpeta();
        identidad.conexion().heredar();
        assertEquals("casa", Files.readString(casa.resolve("minecraft_overworld/0.0.0.bin")));
        assertFalse(Files.exists(antiguo), "se mueve, no se copia");

        Path recreada = jugarSolo("/mundos/Casa", 2).carpeta();
        identidad.conexion().heredar();
        assertFalse(Files.exists(recreada));
        assertEquals("casa", Files.readString(casa.resolve("minecraft_overworld/0.0.0.bin")));
    }

    @Test
    void sinResolverNoSeHeredaNada() throws IOException {
        Path antiguo = guardarMapaAntiguo();
        identidad.recibir(new Ids("survival", "mapa-survival"));
        identidad.conexion().heredar();
        assertTrue(Files.exists(antiguo));
    }

    // ---------- Favoritos ----------

    private static final Ids SURVIVAL = new Ids("survival", "mapa-survival"), CREATIVO = new Ids("creativo", "mapa-creativo");

    @TempDir Path config;

    /** Los favoritos como los encuentra el juego al arrancar: leídos de su archivo. */
    private Favoritos favoritos() { return identidad.favoritos(config.resolve("carpet428/favoritos.json")); }

    private void guardado(String json) throws IOException {
        Files.createDirectories(config.resolve("carpet428"));
        Files.writeString(config.resolve("carpet428/favoritos.json"), json);
    }

    private void jugarEn(String direccion, Ids ids) {
        identidad.olvidar();
        if (ids != null) identidad.recibir(ids);
        identidad.fijarFavoritosDeServidor(direccion);
    }

    @Test
    void losFavoritosEmpiezanComoCopiaDeLosDeLaDireccionYLuegoSonIndependientes() throws IOException {
        guardado("{\"play.428.es\":[\"a\",\"b\"]}");
        Favoritos favoritos = favoritos();
        jugarEn("Play.428.es", SURVIVAL);
        assertEquals(List.of("a", "b"), favoritos.lista());
        favoritos.cambiar(l -> l.remove("a"));
        jugarEn(PROXY, CREATIVO);
        assertEquals(List.of("a", "b"), favoritos.lista());
        favoritos.cambiar(l -> l.add("c"));
        jugarEn(PROXY, SURVIVAL);
        assertEquals(List.of("b"), favoritos.lista());
        jugarEn(PROXY, null);
        assertEquals(List.of("a", "b"), favoritos.lista(), "la original se conserva");
    }

    @Test
    void conSoloLeerLaCopiaYaQuedaHecha() throws IOException {
        guardado("{\"play.428.es\":[\"a\"]}");
        jugarEn(PROXY, SURVIVAL);
        favoritos().lista();
        jugarEn(PROXY, null);
        favoritos().cambiar(List::clear);
        jugarEn(PROXY, SURVIVAL);
        assertEquals(List.of("a"), favoritos().lista());
    }

    @Test
    void cadaMundoDeUnJugadorTieneSusFavoritosCopiadosDeLosLocales() throws IOException {
        guardado("{\"local\":[\"a\"]}");
        identidad.recibir(new Ids("mi-pc", "mi-mundo"));
        identidad.fijarFavoritosDeUnJugador("/mundos/Casa");
        favoritos().cambiar(l -> l.add("b"));
        identidad.olvidar();
        identidad.recibir(new Ids("mi-pc", "otro-mundo"));
        identidad.fijarFavoritosDeUnJugador("/mundos/Pruebas");
        assertEquals(List.of("a"), favoritos().lista());
        identidad.olvidar();
        identidad.fijarFavoritosDeUnJugador("/mundos/Casa");
        assertEquals(List.of("a", "b"), favoritos().lista());
    }

    @Test
    void unaTemporadaNuevaConservaLosFavoritos() {
        jugarEn(PROXY, new Ids("survival", "temporada-1"));
        favoritos().cambiar(l -> l.add("a"));
        jugarEn("10.0.0.5:25566", new Ids("survival", "temporada-2"));
        assertEquals(List.of("a"), favoritos().lista());
    }

    @Test
    void unaListaVaciadaSigueVaciaAlVolverAEntrar() throws IOException {
        guardado("{\"play.428.es\":[\"a\"],\"local\":[\"b\"]}");
        jugarEn(PROXY, SURVIVAL);
        favoritos().cambiar(List::clear);
        identidad.olvidar();
        identidad.fijarFavoritosDeUnJugador("/mundos/Casa");
        favoritos().cambiar(List::clear);
        assertEquals(List.of(), favoritos().lista());
        jugarEn(PROXY, SURVIVAL);
        assertEquals(List.of(), favoritos().lista());
    }

    @Test
    void sinIdentidadLosFavoritosSonLosDeSiempre() throws IOException {
        guardado("{\"play.428.es\":[\"a\"],\"local\":[\"b\"]}");
        jugarEn("PLAY.428.es", null);
        favoritos().cambiar(l -> l.add("c"));
        assertEquals("{\"play.428.es\":[\"a\",\"c\"],\"local\":[\"b\"]}", Files.readString(config.resolve("carpet428/favoritos.json")));
        jugarEn(null, null);
        assertEquals(List.of("b"), favoritos().lista(), "sin dirección conocida");
    }

    @Test
    void unMundoNoComparteFavoritosConUnaDireccionQueSeLlameIgual() {
        identidad.fijarFavoritosDeUnJugador("casa");
        favoritos().cambiar(l -> l.add("a"));
        for (String direccion : new String[] {"casa", "Mundo:casa"}) {
            jugarEn(direccion, null);
            assertEquals(List.of(), favoritos().lista(), direccion);
        }
    }

    @Test
    void entreDosServidoresNoHayFavoritosNiSeCreaNada() throws IOException {
        String antes = "{\"play.428.es\":[\"a\"],\"local\":[\"b\"]}";
        guardado(antes);
        Favoritos favoritos = favoritos();
        jugarEn(PROXY, null);
        assertEquals(List.of("a"), favoritos.lista());
        identidad.olvidar();
        identidad.recibir(CREATIVO);
        assertEquals(List.of(), favoritos.lista());
        favoritos.cambiar(l -> l.add("c"));
        assertEquals(antes, Files.readString(config.resolve("carpet428/favoritos.json")));
        identidad.fijarFavoritosDeServidor(PROXY);
        assertEquals(List.of("a"), favoritos.lista());
    }

    @Test
    void alternarAnadeElFavoritoYOtraVezLoQuita() {
        jugarEn(PROXY, SURVIVAL);
        favoritos().alternar("a");
        favoritos().alternar("b");
        assertTrue(favoritos().tiene("a"));
        favoritos().alternar("a");
        assertFalse(favoritos().tiene("a"));
        assertEquals(List.of("b"), favoritos().lista());
        identidad.olvidar();
        favoritos().alternar("c");
        assertFalse(favoritos().tiene("b"));
        assertFalse(favoritos().tiene("c"), "sin conexión");
    }

    @Test
    void leerUnArchivoEstropeadoNoEscribeEncima() throws IOException {
        guardado("{\"play.428.es\":[\"a\",");
        jugarEn(PROXY, SURVIVAL);
        assertEquals(List.of(), favoritos().lista());
        assertEquals("{\"play.428.es\":[\"a\",", Files.readString(config.resolve("carpet428/favoritos.json")));
    }

    // ---------- Ids que manda el servidor ----------

    @Test
    void elServidorMandaSiempreLosMismosIds() {
        // Calculados aparte con HMAC-SHA256: si cambian al actualizar el mod, todos los jugadores empiezan de cero.
        assertEquals(new Ids("b60c987c7c48ecbd0893f0b379e2af0635a282df1a5deb695ff1283b2f5b1ee2", "ec8e466ea116624336b450fa5a398a0ccc8c103565de1b9c92d206933fd1665a"), IdentidadServidor.ids("secreto", 42));
    }

    @Test
    void otraSemillaCambiaElMapaPeroNoElServidor() {
        String secreto = IdentidadServidor.nuevoSecreto();
        Ids primera = IdentidadServidor.ids(secreto, 1), segunda = IdentidadServidor.ids(secreto, 2);
        assertEquals(primera.servidor(), segunda.servidor());
        assertNotEquals(primera.mapa(), segunda.mapa());
    }

    @Test
    void dosServidoresConLaMismaSemillaMandanIdsDistintos() {
        Ids a = IdentidadServidor.ids(IdentidadServidor.nuevoSecreto(), 428), b = IdentidadServidor.ids(IdentidadServidor.nuevoSecreto(), 428);
        assertNotEquals(a.servidor(), b.servidor());
        assertNotEquals(a.mapa(), b.mapa());
    }

    @Test
    void elClienteAceptaLosIdsDelServidor() {
        assertNotEquals(entrar(PROXY, null), entrar(PROXY, IdentidadServidor.ids(IdentidadServidor.nuevoSecreto(), 428)));
    }

    @Test
    void sinSecretoNoHayIds() {
        assertNull(IdentidadServidor.ids("", 428));
    }
}
