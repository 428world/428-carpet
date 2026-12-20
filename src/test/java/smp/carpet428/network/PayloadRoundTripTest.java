package smp.carpet428.network;

import static org.junit.jupiter.api.Assertions.*;

import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import org.junit.jupiter.api.Test;
import smp.carpet428.bot.BotOpenData;

/**
 * Cada mensaje entre cliente y servidor debe leerse exactamente igual que se escribió y sin dejar bytes sueltos.
 * Si el orden de los campos cambia en un lado y no en el otro, el jugador se desconecta: estos tests lo detectan.
 */
class PayloadRoundTripTest {
    static <T> T roundTrip(StreamCodec<RegistryFriendlyByteBuf, T> codec, T value) {
        RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        codec.encode(buf, value);
        T back = codec.decode(buf);
        assertEquals(0, buf.readableBytes(), "quedan bytes sin leer");
        return back;
    }

    static <T> void same(StreamCodec<RegistryFriendlyByteBuf, T> codec, T value) {
        assertEquals(value, roundTrip(codec, value));
    }

    @Test
    void mensajesSencillosLleganIguales() {
        same(ClientHelloPayload.CODEC, new ClientHelloPayload(3));
        same(CarpetRuleSetPayload.CODEC, new CarpetRuleSetPayload("carpet", "commandPlayer", "ops", true, false));
        same(CarpetRulesDataPayload.CODEC, new CarpetRulesDataPayload("{\"rules\":[]}", true, "Guardado", false));
        same(CommandActionRunPayload.CODEC, new CommandActionRunPayload("pack-1"));
        same(CommandPacksDataPayload.CODEC, new CommandPacksDataPayload("[]", true, false));
        same(FinderQueryPayload.CODEC, new FinderQueryPayload("base", "minecraft:diamond", true));
        same(GuideEditPayload.CODEC, new GuideEditPayload("save", "Granjas", "Hierro", "# Hola", "es_es"));
        same(GuideDataPayload.CODEC, new GuideDataPayload("{}", true, false, "en_us"));
        same(MaterialsActionPayload.CODEC, new MaterialsActionPayload("Castillo", "minecraft:stone", "Steve", true));
        same(MaterialsRefreshPayload.CODEC, new MaterialsRefreshPayload());
        same(PerimeterActionPayload.CODEC, new PerimeterActionPayload("rename", "p1", "Nuevo", ""));
        same(PerimeterDataPayload.CODEC, new PerimeterDataPayload("[]", false, true));
        same(ProjectDownloadRequestPayload.CODEC, new ProjectDownloadRequestPayload("Castillo", true));
        same(ProjectSubregionActionPayload.CODEC, new ProjectSubregionActionPayload("Castillo", "Torre", "toggle"));
        same(ScoreboardDetailPayload.CODEC, new ScoreboardDetailPayload("deaths", "{}"));
        same(ScreenOpenRequestPayload.CODEC, new ScreenOpenRequestPayload("stats"));
        same(StatsRegistryActionPayload.CODEC, new StatsRegistryActionPayload("setType", UUID.randomUUID().toString(), "bot"));
        same(TodoActionPayload.CODEC, new TodoActionPayload("remove", 4, ""));
        same(ProjectPlacementPayload.CODEC, new ProjectPlacementPayload("Castillo", "minecraft:the_nether", -1200, -64, 3400, "CLOCKWISE_90", "LEFT_RIGHT"));
        same(AreaContourPreviewPayload.CODEC, new AreaContourPreviewPayload(true, "ok", "minecraft:overworld", 120, 16, "##..", "minecraft:glass"));
        same(BotOpenPayload.CODEC, new BotOpenPayload(7, new BotOpenData(42, 3, 1, true, "Bot_1")));
    }

    @Test
    void lasRespuestasNuncaMandanNulos() {
        // El servidor puede rellenar textos con null; el cliente los recibe vacíos en vez de reventar.
        var preview = roundTrip(AreaContourPreviewPayload.CODEC, new AreaContourPreviewPayload(false, null, null, 0, 0, null, null));
        assertEquals("", preview.message());
        assertEquals("", preview.previewGrid());
        assertEquals("[]", roundTrip(ProjectUploadV2Payload.CODEC,
            new ProjectUploadV2Payload("a", new byte[0], false, "", 0, 0, 0, "NONE", "NONE", null)).subregionsJson());
        assertEquals("{}", roundTrip(PlayerDetailPayload.CODEC, new PlayerDetailPayload(null, null)).json());
        assertEquals("", roundTrip(StatsDataPayload.CODEC, new StatsDataPayload(null, false, null, true)).json());
    }

    @Test
    void lasEstadisticasGrandesViajanComprimidas() {
        // Un JSON de estadísticas de varios MB cabe en el mensaje porque va comprimido.
        String json = "{\"players\":[" + String.join(",", Collections.nCopies(200_000, "{\"name\":\"Steve\",\"deaths\":12}")) + "]}";
        assertTrue(json.length() > 5_000_000);
        StatsDataPayload back = roundTrip(StatsDataPayload.CODEC, new StatsDataPayload(json, true, "ñandú ✓", false));
        assertEquals(json, back.json());
        assertEquals("ñandú ✓", back.statusMessage());
        assertEquals(json, roundTrip(PlayerDetailPayload.CODEC, new PlayerDetailPayload("u", json)).json());
    }

    @Test
    void losProyectosLlevanElArchivoYSuColocacion() {
        byte[] file = new byte[300_000];
        for (int i = 0; i < file.length; i++) file[i] = (byte) (i * 31);
        var up = roundTrip(ProjectUploadV2Payload.CODEC,
            new ProjectUploadV2Payload("Castillo", file, true, "minecraft:overworld", 1, 2, 3, "CLOCKWISE_180", "FRONT_BACK", "[{\"name\":\"A\"}]"));
        assertArrayEquals(file, up.bytes());
        assertEquals("CLOCKWISE_180", up.rotation());
        assertEquals("[{\"name\":\"A\"}]", up.subregionsJson());

        var old = roundTrip(ProjectUploadPayload.CODEC,
            new ProjectUploadPayload("Castillo", file, false, "", 0, 0, 0, "NONE", "NONE"));
        assertArrayEquals(file, old.bytes());

        var down = roundTrip(ProjectDownloadDataPayload.CODEC,
            new ProjectDownloadDataPayload("Castillo", file, true, "minecraft:overworld", -5, 70, 9, "NONE", "LEFT_RIGHT", true, null));
        assertArrayEquals(file, down.bytes());
        assertTrue(down.loadInLitematica());
        assertEquals("[]", down.subregionsJson());
        assertEquals(-5, down.x());
    }

    // ---------- Mapa de exploración ----------

    @Test
    void laIdentidadDelServidorLlegaIgualYConTope() {
        // Va en la fase de configuración, donde aún no hay registros del mundo.
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        var ids = new ServerIdentityPayload("a".repeat(64), "b".repeat(64));
        ServerIdentityPayload.CODEC.encode(buf, ids);
        assertEquals(ids, ServerIdentityPayload.CODEC.decode(buf));
        assertEquals(0, buf.readableBytes(), "quedan bytes sin leer");

        FriendlyByteBuf largo = new FriendlyByteBuf(Unpooled.buffer());
        largo.writeUtf("a".repeat(65)); largo.writeUtf("b");
        assertThrows(DecoderException.class, () -> ServerIdentityPayload.CODEC.decode(largo));
    }

    @Test
    void elMapaAbreConSusZonasYLimitaLasPeticiones() {
        var area = new ExplorationMapOpenPayload.Area("Base", "minecraft:overworld", -4, -4, 10, 12);
        same(ExplorationMapOpenPayload.CODEC, new ExplorationMapOpenPayload("minecraft:overworld", 5, -7, 8, List.of(area), 12.5f));
        // Un valor fuera de rango se ajusta a 1..64 al leerlo
        assertEquals(64, roundTrip(ExplorationMapOpenPayload.CODEC, new ExplorationMapOpenPayload("d", 0, 0, 500, List.of(), 0)).maxRequests());
        assertEquals(1, roundTrip(ExplorationMapOpenPayload.CODEC, new ExplorationMapOpenPayload("d", 0, 0, 0, List.of(), 0)).maxRequests());
    }

    @Test
    void lasPeticionesDeTeselasLleganIguales() {
        same(ExplorationMapTileRequestPayload.CODEC, new ExplorationMapTileRequestPayload("minecraft:overworld", 2, -3, 4, 99L));
        same(ExplorationMapTileUnchangedPayload.CODEC, new ExplorationMapTileUnchangedPayload("minecraft:overworld", 0, 1, 1, 5L));
        same(ExplorationMapStatusRequestPayload.CODEC, new ExplorationMapStatusRequestPayload("minecraft:the_end", 100, -100));
        same(ExplorationMapRegionsRequestPayload.CODEC, new ExplorationMapRegionsRequestPayload("minecraft:overworld"));
        same(ExplorationMapMaxRequestsPayload.CODEC, new ExplorationMapMaxRequestsPayload(16));
        same(ExplorationMapCreateRegionPayload.CODEC, new ExplorationMapCreateRegionPayload("Base", "minecraft:overworld", -1, -2, 3, 4));
        same(ExplorationMapUpdateRegionPayload.CODEC, new ExplorationMapUpdateRegionPayload("Base", "Base 2", "minecraft:overworld", 0, 0, 1, 1, true));
        same(ExplorationMapClearCachePayload.CODEC, new ExplorationMapClearCachePayload("minecraft:overworld", true,
            List.of(new ExplorationMapClearCachePayload.TileCoord(1, -1), new ExplorationMapClearCachePayload.TileCoord(0, 0))));

        byte[] data = {1, 2, 3, -1};
        var tile = roundTrip(ExplorationMapTilePayload.CODEC, new ExplorationMapTilePayload("minecraft:overworld", 3, -2, 7, 123456789L, data));
        assertArrayEquals(data, tile.data());
        assertEquals(3, tile.level());
        assertEquals(123456789L, tile.version());
    }

    @Test
    void lasRegionesLleganConSuMarcaYHayUnTope() {
        long[] regions = {0L, -1L, Long.MAX_VALUE};
        long[] stamps = {10L, 0L, 7L};
        var back = roundTrip(ExplorationMapRegionsPayload.CODEC, new ExplorationMapRegionsPayload("minecraft:overworld", true, regions, stamps));
        assertArrayEquals(regions, back.regions());
        assertArrayEquals(stamps, back.stamps());
        assertTrue(back.full());

        long[] tooMany = new long[ExplorationMapRegionsPayload.MAX + 1];
        RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        ExplorationMapRegionsPayload.CODEC.encode(buf, new ExplorationMapRegionsPayload("d", true, tooMany, tooMany));
        assertThrows(IllegalArgumentException.class, () -> ExplorationMapRegionsPayload.CODEC.decode(buf),
            "un mensaje con demasiadas regiones se rechaza en vez de reservar memoria sin límite");
    }

    @Test
    void elEstadoDelMapaComprimeLosBiomasYLimitaLosJugadores() {
        int cells = ExplorationMapStatusPayload.CELLS * ExplorationMapStatusPayload.CELLS;
        List<String> biomes = new ArrayList<>();
        for (int i = 0; i < cells; i++) biomes.add(i % 3 == 0 ? "minecraft:plains" : i % 3 == 1 ? "" : "minecraft:river");
        var player = new ExplorationMapStatusPayload.Player("Alex", UUID.randomUUID(), 10.5, -3.25, 90f, true);
        var back = roundTrip(ExplorationMapStatusPayload.CODEC,
            new ExplorationMapStatusPayload(20f, 64, -128, biomes, true, List.of(player)));
        assertEquals(biomes, back.biomes(), "las celdas sin datos siguen vacías");
        assertEquals(List.of(player), back.players());
        assertEquals(20f, back.mspt());

        // Una lista de biomas del tamaño equivocado no se manda
        assertEquals(List.of(), roundTrip(ExplorationMapStatusPayload.CODEC,
            new ExplorationMapStatusPayload(0, 0, 0, List.of("minecraft:plains"), false, List.of())).biomes());

        List<ExplorationMapStatusPayload.Player> crowd = new ArrayList<>();
        for (int i = 0; i < 600; i++) crowd.add(new ExplorationMapStatusPayload.Player("p" + i, new UUID(0, i), 0, 0, 0, false));
        assertEquals(500, roundTrip(ExplorationMapStatusPayload.CODEC,
            new ExplorationMapStatusPayload(0, 0, 0, List.of(), true, crowd)).players().size());
    }
}
