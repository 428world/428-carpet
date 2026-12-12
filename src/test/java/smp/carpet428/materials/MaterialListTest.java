package smp.carpet428.materials;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class MaterialListTest {
    @Test
    void faltaLoQueNoEstaColocadoNiDisponible() {
        assertEquals(3, new MaterialEntry("Piedra", "minecraft:stone", 10, 4) {{ placed = 3; }}.missing());
        assertEquals(0, new MaterialEntry("Piedra", "minecraft:stone", 10, 50).missing(), "nunca negativo");
        MaterialEntry hecho = new MaterialEntry("Piedra", "minecraft:stone", 10, 0);
        hecho.placed = 10;
        assertEquals(0, hecho.missing());
    }

    @Test
    void colocacionSinSubregionesGuardaListaVacia() {
        assertEquals("[]", new MaterialList.PlacementInfo("minecraft:overworld", 0, 64, 0, "NONE", "NONE", null).subregionsJson);
        assertEquals("[]", new MaterialList.PlacementInfo("minecraft:overworld", 0, 64, 0, "NONE", "NONE", "  ").subregionsJson);
        assertTrue(new MaterialList.PlacementInfo("minecraft:overworld", 0, 64, 0, "NONE", "NONE").configured);
        assertFalse(new MaterialList.PlacementInfo().configured);
    }
}
