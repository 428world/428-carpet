package smp.carpet428.compat.syncmatica;

import com.mojang.authlib.GameProfile;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Quién pidió quitar cada placement de Syncmatica (Syncmatica no lo guarda).
 * Lo rellena {@code SyncmaticaServerCommMixin}; no referencia clases de Syncmatica.
 */
public final class SyncmaticaActors {
	private static final Map<UUID, GameProfile> REMOVERS = new ConcurrentHashMap<>();

	private SyncmaticaActors() {}

	public static void recordRemoval(UUID placement, GameProfile actor) {
		if (placement != null && actor != null) REMOVERS.put(placement, actor);
	}

	/** Devuelve y olvida quién quitó el placement, o null si no se sabe. */
	public static GameProfile takeRemover(UUID placement) {
		return REMOVERS.remove(placement);
	}

	/** Olvida quién quitó los Planos compartidos que no estén en {@code sharedPlans}. */
	public static void retainOnly(Set<UUID> sharedPlans) {
		REMOVERS.keySet().retainAll(sharedPlans);
	}

	public static void clear() {
		REMOVERS.clear();
	}
}
