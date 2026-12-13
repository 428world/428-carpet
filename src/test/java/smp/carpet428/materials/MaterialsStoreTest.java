package smp.carpet428.materials;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class MaterialsStoreTest {
    private static MaterialList.PlacementInfo at(int x, String rotation, String subs) {
        return new MaterialList.PlacementInfo("minecraft:overworld", x, 64, 0, rotation, "NONE", subs);
    }

    @Test
    void sinColocacionNoHayClave() {
        assertEquals("", MaterialsStore.placementKey(null));
        assertEquals("", MaterialsStore.placementKey(new MaterialList.PlacementInfo()));
    }

    @Test
    void laClaveCambiaSiCambiaCualquierParteDeLaColocacion() {
        String base = MaterialsStore.placementKey(at(0, "NONE", "[]"));
        assertEquals(base, MaterialsStore.placementKey(at(0, "NONE", "[]")), "misma colocación, misma clave: se reaprovecha el progreso");
        assertNotEquals(base, MaterialsStore.placementKey(at(1, "NONE", "[]")));
        assertNotEquals(base, MaterialsStore.placementKey(at(0, "CLOCKWISE_90", "[]")));
        assertNotEquals(base, MaterialsStore.placementKey(at(0, "NONE", "[{\"name\":\"A\",\"enabled\":false}]")));
        assertTrue(base.startsWith("minecraft:overworld|0,64,0|NONE|NONE|"));
    }

    @Test
    void subregionesVaciasEquivalenALaListaVacia() {
        MaterialList.PlacementInfo p = at(0, "NONE", "[]");
        p.subregionsJson = "  ";
        assertEquals(MaterialsStore.placementKey(at(0, "NONE", "[]")), MaterialsStore.placementKey(p));
    }
}
