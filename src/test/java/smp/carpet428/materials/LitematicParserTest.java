package smp.carpet428.materials;

import static org.junit.jupiter.api.Assertions.*;
import static smp.carpet428.materials.Litematic.B;
import static smp.carpet428.materials.Litematic.palette;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import smp.carpet428.TestMinecraft;

class LitematicParserTest {
    @BeforeAll
    static void arrancarMinecraft() {
        TestMinecraft.boot();
    }

    private static LitematicParser.RawSchematic parse(Litematic l) throws IOException {
        return LitematicParser.parseRaw(l.bytes());
    }

    private static LitematicParser.CompiledProject compile(Litematic l, MaterialList.PlacementInfo placement) throws IOException {
        return LitematicParser.compile("test", parse(l), placement, null);
    }

    // ---------- Lectura del archivo ----------

    @Test
    void elAireNoCuentaYLasPosicionesSonRelativasALaSubregion() throws IOException {
        // 3x1x1: piedra, aire, tierra
        var raw = parse(new Litematic().region("Base", 10, 20, 30, 3, 1, 1,
            palette(new B("minecraft:stone"), new B("minecraft:dirt")), 1, 0, 2));
        assertEquals(1, raw.subregions().size());
        var sub = raw.subregions().get(0);
        assertEquals("Base", sub.name);
        assertEquals(10, sub.posX);
        assertArrayEquals(new int[] {0, 2}, sub.lx, "el aire del medio se descarta");
        assertEquals(2, sub.paletteIdx.length);
    }

    @Test
    void elOrdenDeLosBloquesEsXLuegoZLuegoY() throws IOException {
        // 2x2x2, solo el último bloque (x=1, z=1, y=1) es piedra
        var raw = parse(new Litematic().region("R", 0, 0, 0, 2, 2, 2,
            palette(new B("minecraft:stone")), 0, 0, 0, 0, 0, 0, 0, 1));
        var sub = raw.subregions().get(0);
        assertArrayEquals(new int[] {1}, sub.lx);
        assertArrayEquals(new int[] {1}, sub.ly);
        assertArrayEquals(new int[] {1}, sub.lz);
    }

    @Test
    void unTamanoNegativoSeExtiendeHaciaAtras() throws IOException {
        // Litematica guarda tamaños negativos cuando la selección se hizo al revés
        var raw = parse(new Litematic().region("R", 0, 0, 0, -2, 1, 1,
            palette(new B("minecraft:stone")), 1, 1));
        assertArrayEquals(new int[] {-1, 0}, raw.subregions().get(0).lx);
    }

    @Test
    void funcionaConPaletasQueCruzanLongs() throws IOException {
        // 17 entradas → 5 bits por bloque, así algunos bloques quedan partidos entre dos longs
        B[] many = new B[16];
        String[] woods = {"oak", "spruce", "birch", "jungle", "acacia", "dark_oak", "mangrove", "cherry"};
        for (int i = 0; i < 8; i++) {
            many[i] = new B("minecraft:" + woods[i] + "_planks");
            many[i + 8] = new B("minecraft:" + woods[i] + "_log");
        }
        int[] blocks = new int[20];
        for (int i = 0; i < blocks.length; i++) blocks[i] = 1 + (i % 16);
        var raw = parse(new Litematic().region("R", 0, 0, 0, 20, 1, 1, palette(many), blocks));
        var sub = raw.subregions().get(0);
        assertEquals(20, sub.paletteIdx.length);
        for (int i = 0; i < 20; i++) assertEquals(blocks[i], sub.paletteIdx[i], "bloque " + i);
    }

    @Test
    void unaPaletaDeUnSoloBloqueRellenaTodoElVolumen() throws IOException {
        var raw = parse(new Litematic().region("R", 0, 0, 0, 2, 3, 2, List.of(new B("minecraft:stone"))));
        assertEquals(12, raw.subregions().get(0).paletteIdx.length);
        var empty = parse(new Litematic()
            .region("Vacia", 0, 0, 0, 2, 2, 2, List.of(new B("minecraft:air")))
            .region("Llena", 0, 0, 0, 1, 1, 1, palette(new B("minecraft:stone")), 1));
        assertEquals(List.of("Llena"), empty.subregions().stream().map(s -> s.name).toList(), "las subregiones vacías se omiten");
    }

    @Test
    void lasSubregionesSeOrdenanPorNombre() throws IOException {
        List<B> p = palette(new B("minecraft:stone"));
        var raw = parse(new Litematic()
            .region("torre", 0, 0, 0, 1, 1, 1, p, 1)
            .region("Base", 0, 0, 0, 1, 1, 1, p, 1)
            .region("muro", 0, 0, 0, 1, 1, 1, p, 1));
        assertEquals(List.of("Base", "muro", "torre"), raw.subregions().stream().map(s -> s.name).toList());
    }

    @Test
    void unArchivoSinSubregionesNoEsValido() {
        assertThrows(IOException.class, () -> LitematicParser.parseRaw(new Litematic().bytes()));
    }

    @Test
    void elHashIdentificaElArchivo() throws IOException {
        Litematic a = new Litematic().region("R", 0, 0, 0, 1, 1, 1, palette(new B("minecraft:stone")), 1);
        Litematic b = new Litematic().region("R", 0, 0, 0, 1, 1, 1, palette(new B("minecraft:dirt")), 1);
        assertEquals(parse(a).schematicHash(), parse(a).schematicHash());
        assertNotEquals(parse(a).schematicHash(), parse(b).schematicHash());
        assertEquals(16, parse(a).schematicHash().length());
    }

    // ---------- Lista de materiales ----------

    @Test
    void cadaBloqueCuentaLosItemsQueRealmenteHacenFalta() throws IOException {
        var l = new Litematic().region("R", 0, 0, 0, 9, 1, 1, palette(
                new B("minecraft:stone_slab", "type", "double"),
                new B("minecraft:stone_slab", "type", "bottom"),
                new B("minecraft:oak_door", "half", "lower"),
                new B("minecraft:oak_door", "half", "upper"),
                new B("minecraft:red_bed", "part", "foot"),
                new B("minecraft:red_bed", "part", "head"),
                new B("minecraft:candle", "candles", "3"),
                new B("minecraft:snow", "layers", "5")),
            1, 2, 3, 4, 5, 6, 7, 8, 0);
        Map<String, Integer> totals = Litematic.totals(compile(l, null).list());
        assertEquals(3, totals.get("minecraft:stone_slab"), "losa doble = 2, simple = 1");
        assertEquals(1, totals.get("minecraft:oak_door"), "la mitad de arriba de la puerta no cuenta");
        assertEquals(1, totals.get("minecraft:red_bed"), "la cabecera de la cama no cuenta");
        assertEquals(3, totals.get("minecraft:candle"));
        assertEquals(5, totals.get("minecraft:snow"));
    }

    @Test
    void losLiquidosNoSonMaterialYElAguaQueFluyeSeIgnora() throws IOException {
        var l = new Litematic().region("R", 0, 0, 0, 3, 1, 1, palette(
                new B("minecraft:water", "level", "0"),
                new B("minecraft:water", "level", "3"),
                new B("minecraft:stone")),
            1, 2, 3);
        var raw = parse(l);
        assertEquals(2, raw.subregions().get(0).paletteIdx.length, "el agua que fluye no forma parte del diseño");
        var list = compile(l, null).list();
        assertEquals(Map.of("minecraft:stone", 1), Litematic.totals(list));
        assertEquals(2, list.totalBlocks, "la fuente sí cuenta como bloque a comprobar");
    }

    @Test
    void losMaterialesSeOrdenanDeMasAMenos() throws IOException {
        var l = new Litematic().region("R", 0, 0, 0, 4, 1, 1,
            palette(new B("minecraft:dirt"), new B("minecraft:stone")), 1, 2, 2, 2);
        var entries = compile(l, null).list().entries;
        assertEquals("minecraft:stone", entries.get(0).itemId);
        assertEquals(3, entries.get(0).total);
        assertEquals("minecraft:dirt", entries.get(1).itemId);
    }

    @Test
    void sinColocacionNoSeGuardanBloquesEnMemoria() throws IOException {
        var l = new Litematic().region("R", 0, 0, 0, 1, 1, 1, palette(new B("minecraft:stone")), 1);
        var compiled = compile(l, null);
        assertNull(compiled.runtime());
        assertTrue(compiled.list().hasSchematic);
        assertFalse(compiled.list().placement.configured);
    }

    @Test
    void unaSubregionDesactivadaNoCuenta() throws IOException {
        var l = new Litematic()
            .region("Base", 0, 0, 0, 1, 1, 1, palette(new B("minecraft:stone")), 1)
            .region("Techo", 0, 5, 0, 1, 1, 1, palette(new B("minecraft:glass")), 1);
        var placement = new MaterialList.PlacementInfo("minecraft:overworld", 0, 64, 0, "NONE", "NONE",
            "[{\"name\":\"Techo\",\"enabled\":false}]");
        var list = compile(l, placement).list();
        assertEquals(List.of("Base"), list.subregions.stream().map(s -> s.name).toList());
        assertNull(Litematic.totals(list).get("minecraft:glass"));
    }

    @Test
    void conColocacionLosBloquesQuedanEnSuChunkDelMundo() throws IOException {
        var l = new Litematic().region("R", 0, 0, 0, 2, 1, 1, palette(new B("minecraft:stone")), 1, 1);
        // Colocado en x=15: un bloque cae en el chunk 0 y el otro en el chunk 1
        var placement = new MaterialList.PlacementInfo("minecraft:overworld", 15, 64, 0, "NONE", "NONE");
        ProjectRuntime rt = compile(l, placement).runtime();
        assertNotNull(rt);
        assertEquals(2, rt.totalTemplateBlocks);
        assertEquals(2, rt.chunks.size());
        var c0 = rt.chunks.get(ChunkPos.pack(0, 0));
        var c1 = rt.chunks.get(ChunkPos.pack(1, 0));
        assertEquals(15, ProjectRuntime.unpackLocalX(c0.localKeys[0]));
        assertEquals(0, ProjectRuntime.unpackLocalX(c1.localKeys[0]));
        assertEquals(64, ProjectRuntime.unpackY(c0.localKeys[0]));
        assertEquals(MaterialsStore.placementKey(placement), rt.placementKey);
    }

    @Test
    void laColocacionGiraLaSubregionAlrededorDelOrigen() throws IOException {
        var l = new Litematic().region("R", 0, 0, 0, 2, 1, 1, palette(new B("minecraft:stone")), 0, 1);
        // El bloque en x=1 girado 90º horario acaba en z=1
        var placement = new MaterialList.PlacementInfo("minecraft:overworld", 0, 0, 0, "CLOCKWISE_90", "NONE");
        ProjectRuntime rt = compile(l, placement).runtime();
        int key = rt.chunks.get(ChunkPos.pack(0, 0)).localKeys[0];
        assertEquals(0, ProjectRuntime.unpackLocalX(key));
        assertEquals(1, ProjectRuntime.unpackLocalZ(key));
    }

    // ---------- Transformaciones ----------

    @Test
    void transformarAplicaEspejoYDespuesGiro() {
        var none = new MaterialList.PlacementInfo("minecraft:overworld", 100, 64, 200, "NONE", "NONE");
        assertEquals(new BlockPos(103, 65, 202), LitematicParser.transform(3, 1, 2, none));
        assertEquals(new BlockPos(98, 64, 203),
            LitematicParser.transform(3, 0, 2, new MaterialList.PlacementInfo("minecraft:overworld", 100, 64, 200, "CLOCKWISE_90", "NONE")));
        assertEquals(new BlockPos(97, 64, 198),
            LitematicParser.transform(3, 0, 2, new MaterialList.PlacementInfo("minecraft:overworld", 100, 64, 200, "CLOCKWISE_180", "NONE")));
        assertEquals(new BlockPos(102, 64, 197),
            LitematicParser.transform(3, 0, 2, new MaterialList.PlacementInfo("minecraft:overworld", 100, 64, 200, "COUNTERCLOCKWISE_90", "NONE")));
        assertEquals(new BlockPos(103, 64, 198),
            LitematicParser.transform(3, 0, 2, new MaterialList.PlacementInfo("minecraft:overworld", 100, 64, 200, "NONE", "LEFT_RIGHT")));
        assertEquals(new BlockPos(97, 64, 202),
            LitematicParser.transform(3, 0, 2, new MaterialList.PlacementInfo("minecraft:overworld", 100, 64, 200, "NONE", "FRONT_BACK")));
    }

    @Test
    void cuatroGirosDeNoventaVuelvenAlPrincipio() {
        int x = 5, z = -3;
        for (int i = 0; i < 4; i++) {
            BlockPos p = LitematicParser.transform(x, 0, z, new MaterialList.PlacementInfo("minecraft:overworld", 0, 0, 0, "CLOCKWISE_90", "NONE"));
            x = p.getX();
            z = p.getZ();
        }
        assertEquals(5, x);
        assertEquals(-3, z);
    }

    @Test
    void valoresDeGiroOEspejoDesconocidosNoTransforman() {
        assertEquals(Rotation.NONE, LitematicParser.parseRotation(null));
        assertEquals(Rotation.NONE, LitematicParser.parseRotation("clockwise_90"), "el nombre distingue mayúsculas");
        assertEquals(Rotation.CLOCKWISE_180, LitematicParser.parseRotation("CLOCKWISE_180"));
        assertEquals(Mirror.NONE, LitematicParser.parseMirror("cualquiera"));
        assertEquals(Mirror.LEFT_RIGHT, LitematicParser.parseMirror("LEFT_RIGHT"));
    }
}
