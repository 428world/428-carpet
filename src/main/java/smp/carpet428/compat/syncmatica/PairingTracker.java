package smp.carpet428.compat.syncmatica;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Decide qué pasa con cada Emparejamiento al que le falta un lado. No referencia clases de Syncmatica:
 * la red, los archivos, los permisos y los avisos son de {@code SyncmaticaBridge}, que ejecuta lo decidido.
 * <p>
 * Solo es una baja si ese lado se vio en esta sesión. Si no se vio (el servidor acaba de arrancar), no se
 * sabe qué pasó y el Emparejamiento se suelta sin borrar nada.
 */
final class PairingTracker {
	enum Fate {
		/** Se quitó el Plano compartido: hay que borrar el Proyecto. */
		REMOVED_IN_SYNCMATICA,
		/** Se borró el Proyecto: hay que quitar el Plano compartido. */
		REMOVED_IN_PROJECTS,
		/** Se suelta sin borrar nada; el ciclo normal vuelve a compartir o emparejar lo que quede. */
		RELEASE,
		/** La subida del Proyecto sigue en curso: se decide cuando termine. */
		WAIT
	}

	record Pairing(String project, UUID sharedPlan, boolean uploading) {}

	record Decision(Pairing pairing, Fate fate) {}

	private final Set<UUID> seenPlans = new HashSet<>();
	private final Set<String> seenProjects = new HashSet<>();

	/**
	 * Anota el estado de las reglas. Se llama en cada tick: un off breve entre dos ciclos también cuenta.
	 * Con Proyectos apagado el puente se congela y no olvida nada; con Syncmatica en off se olvida lo visto
	 * y al volver se trata como un arranque.
	 *
	 * @return si el puente está activo; en pausa no hay que llamar a {@link #decide}
	 */
	boolean tick(boolean syncmaticaOn, boolean projectsOn) {
		if (!syncmaticaOn) reset();
		return syncmaticaOn && projectsOn;
	}

	/** Olvida lo visto, como al arrancar el servidor. */
	void reset() {
		seenPlans.clear();
		seenProjects.clear();
	}

	/** El Proyecto acaba de crearse: si se borra antes del siguiente ciclo también es una baja. */
	void projectCreated(String project) {
		seenProjects.add(project);
	}

	/** El Plano compartido acaba de crearse: si se quita antes del siguiente ciclo también es una baja. */
	void sharedPlanCreated(UUID sharedPlan) {
		seenPlans.add(sharedPlan);
	}

	/**
	 * Qué hacer con cada Emparejamiento, según los Planos compartidos y Proyectos que existen ahora.
	 * Los que tienen los dos lados no salen en el resultado.
	 */
	List<Decision> decide(Collection<Pairing> pairings, Set<UUID> sharedPlans, Set<String> projects) {
		seenPlans.addAll(sharedPlans);
		seenProjects.addAll(projects);

		List<Decision> decisions = new ArrayList<>();
		for (Pairing pairing : pairings) {
			if (pairing.uploading()) {
				decisions.add(new Decision(pairing, Fate.WAIT));
				continue;
			}
			boolean planMissing = !sharedPlans.contains(pairing.sharedPlan());
			boolean projectMissing = !projects.contains(pairing.project());
			if (!planMissing && !projectMissing) continue;
			decisions.add(new Decision(pairing, fateOf(pairing, planMissing, projectMissing)));
		}
		return decisions;
	}

	private Fate fateOf(Pairing pairing, boolean planMissing, boolean projectMissing) {
		if (planMissing && projectMissing) return Fate.RELEASE;
		if (planMissing) return seenPlans.contains(pairing.sharedPlan()) ? Fate.REMOVED_IN_SYNCMATICA : Fate.RELEASE;
		return seenProjects.contains(pairing.project()) ? Fate.REMOVED_IN_PROJECTS : Fate.RELEASE;
	}
}
