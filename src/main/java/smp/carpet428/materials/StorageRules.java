package smp.carpet428.materials;

import net.minecraft.core.BlockPos;

/**
 * Quién puede asignar el almacén de un proyecto y hasta qué tamaño. Lo comparten el comando y el mapa,
 * para que ninguno de los dos permita más que el otro.
 */
public final class StorageRules {
	/** Lado máximo de un almacén: de sobra para cualquier sala de cofres y sin recorrer medio mundo. */
	public static final int MAX_SIDE = 1024;

	private StorageRules() {}

	/** Cualquiera puede poner el primer almacén; cambiar el que ya hay es cosa de un OP. */
	public static boolean canAssign(boolean hasStorage, boolean op) {
		return op || !hasStorage;
	}

	/** Por qué no vale ese tamaño, o null si vale. */
	public static String sizeError(BlockPos a, BlockPos b) {
		long dx = Math.abs((long) a.getX() - b.getX()) + 1;
		long dz = Math.abs((long) a.getZ() - b.getZ()) + 1;
		return dx > MAX_SIDE || dz > MAX_SIDE ? "El almacén no puede medir más de " + MAX_SIDE + " bloques de lado." : null;
	}
}
