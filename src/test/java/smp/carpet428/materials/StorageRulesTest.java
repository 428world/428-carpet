package smp.carpet428.materials;

import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class StorageRulesTest {
	@Test
	void cualquieraPoneElPrimeroYSoloUnOpLoCambia() {
		assertTrue(StorageRules.canAssign(false, false));
		assertTrue(StorageRules.canAssign(false, true));
		assertFalse(StorageRules.canAssign(true, false));
		assertTrue(StorageRules.canAssign(true, true));
	}

	@Test
	void limitaElLadoEnCualquierOrdenDeEsquinas() {
		BlockPos origen = new BlockPos(0, 0, 0);
		assertNull(StorageRules.sizeError(origen, new BlockPos(1023, 300, -1023)));
		assertNotNull(StorageRules.sizeError(origen, new BlockPos(1024, 0, 0)));
		assertNotNull(StorageRules.sizeError(new BlockPos(0, 0, 1024), origen));
		assertNotNull(StorageRules.sizeError(new BlockPos(-30_000_000, 0, 0), new BlockPos(30_000_000, 0, 0)));
	}
}
