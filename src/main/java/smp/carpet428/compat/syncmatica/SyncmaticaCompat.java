package smp.carpet428.compat.syncmatica;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.MinecraftServer;
import smp.carpet428.Carpet428;

/**
 * Punto de entrada del puente Syncmatica <-> Proyectos.
 * No referencia clases de Syncmatica: si el mod no está instalado, todo esto es un no-op.
 */
public final class SyncmaticaCompat {
	private static final boolean LOADED = FabricLoader.getInstance().isModLoaded("syncmatica");
	private static boolean failed;

	private SyncmaticaCompat() {}

	public static void onServerStarted(MinecraftServer server) {
		if (!LOADED || failed) return;
		try {
			SyncmaticaBridge.start(server);
		} catch (Throwable t) {
			failed = true;
			Carpet428.LOGGER.error("[428] No se pudo iniciar el puente con Syncmatica", t);
		}
	}

	public static void onServerStopping() {
		if (!LOADED || failed) return;
		try {
			SyncmaticaBridge.stop();
		} catch (Throwable t) {
			Carpet428.LOGGER.error("[428] Error al cerrar el puente con Syncmatica", t);
		}
	}

	/** Un jugador ha subido un Proyecto: anula la baja que tuviera pendiente. */
	public static void onProjectUploaded(String project) {
		if (!LOADED || failed) return;
		try {
			SyncmaticaBridge.projectUploaded(project);
		} catch (Throwable t) {
			failed = true;
			Carpet428.LOGGER.error("[428] Puente con Syncmatica desactivado tras un error", t);
		}
	}

	public static void tick(MinecraftServer server) {
		if (!LOADED || failed) return;
		try {
			SyncmaticaBridge.tick(server);
		} catch (Throwable t) {
			failed = true;
			Carpet428.LOGGER.error("[428] Puente con Syncmatica desactivado tras un error", t);
		}
	}
}
