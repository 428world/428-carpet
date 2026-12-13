package smp.carpet428.exploration;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** El mapa lee las regiones del disco: comprueba las dos distribuciones de carpetas de mundo. */
class RegionDirTest {
    @Test
    void usaLaDistribucionDe26(@TempDir Path root) throws Exception {
        Path nether = root.resolve("dimensions/minecraft/the_nether/region");
        Files.createDirectories(nether);
        assertEquals(nether, ExplorationMapService.regionDir(root, "minecraft:the_nether"));
    }

    @Test
    void caeALaDistribucionAntigua(@TempDir Path root) {
        assertEquals(root.resolve("region"), ExplorationMapService.regionDir(root, "minecraft:overworld"));
        assertEquals(root.resolve("DIM-1/region"), ExplorationMapService.regionDir(root, "minecraft:the_nether"));
        assertEquals(root.resolve("DIM1/region"), ExplorationMapService.regionDir(root, "minecraft:the_end"));
    }
}
