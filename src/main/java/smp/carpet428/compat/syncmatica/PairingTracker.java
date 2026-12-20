package smp.carpet428.compat.syncmatica;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Decide qué pasa con cada Emparejamiento al que le falta un lado. No referencia clases de Syncmatica:
 * la red, los archivos, los permisos y los avisos son de {@code SyncmaticaBridge}, que ejecuta lo decidido.
 * <p>
 * Solo es una baja si ese lado se vio en esta sesión y no desapareció con Syncmatica en off. Si no se vio
 * (el servidor acaba de arrancar), no se sabe qué pasó y el Emparejamiento se suelta sin borrar nada.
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

	/** Los Planos compartidos y los Proyectos que existen en un momento dado. */
	record Existing(Set<UUID> sharedPlans, Set<String> projects) {}

	private final Set<UUID> seenPlans = new HashSet<>();
	private final Set<String> seenProjects = new HashSet<>();
	/** Lo ya visto que faltaba al entrar en off: son bajas anteriores, pendientes de aplicar. */
	private final Set<UUID> plansGoneBeforeOff = new HashSet<>();
	private final Set<String> projectsGoneBeforeOff = new HashSet<>();
	private boolean off;

	/**
	 * Anota el estado de las reglas. Se llama en cada tick: un off breve entre dos ciclos también cuenta.
	 * <p>
	 * Las dos reglas pausan de forma distinta a propósito. Apagar Proyectos solo congela el puente: las bajas
	 * de antes y de durante la pausa se aplican al encenderlo. Syncmatica en off desconecta los dos lados, para
	 * poder limpiar uno sin tocar el otro: solo cuentan las bajas anteriores al off, y lo que desaparece
	 * durante él se olvida, así que su Emparejamiento se suelta. Si coinciden, manda el off: en la duda no se
	 * borra nada.
	 *
	 * @param existing lo que existe ahora, o null si aún no se sabe; solo se pide al entrar en off y al salir
	 * @return si el puente está activo; en pausa no hay que llamar a {@link #decide}
	 */
	boolean updateRules(boolean syncmaticaOn, boolean projectsOn, Supplier<Existing> existing) {
		boolean nowOff = !syncmaticaOn;
		if (nowOff != off) {
			if (nowOff) enterOff(existing.get());
			else leaveOff(existing.get());
			off = nowOff;
		}
		return syncmaticaOn && projectsOn;
	}

	private void enterOff(Existing existing) {
		if (existing == null) return; // sin saber qué falta ya, ninguna baja cuenta como anterior
		plansGoneBeforeOff.addAll(seenPlans);
		plansGoneBeforeOff.removeAll(existing.sharedPlans());
		projectsGoneBeforeOff.addAll(seenProjects);
		projectsGoneBeforeOff.removeAll(existing.projects());
	}

	/** Olvida lo que desapareció durante el off: para {@link #decide} es como si nunca se hubiera visto. */
	private void leaveOff(Existing existing) {
		// Sin saber qué queda, se olvida todo menos las bajas anteriores.
		Existing left = existing != null ? existing : new Existing(Set.of(), Set.of());
		seenPlans.removeIf(plan -> !left.sharedPlans().contains(plan) && !plansGoneBeforeOff.contains(plan));
		seenProjects.removeIf(project -> !left.projects().contains(project) && !projectsGoneBeforeOff.contains(project));
		plansGoneBeforeOff.clear();
		projectsGoneBeforeOff.clear();
	}

	/** Olvida todo, como al arrancar el servidor. */
	void reset() {
		seenPlans.clear();
		seenProjects.clear();
		plansGoneBeforeOff.clear();
		projectsGoneBeforeOff.clear();
		off = false;
	}

	/** El Proyecto acaba de crearse: si se borra antes del siguiente ciclo también es una baja. */
	void projectCreated(String project) {
		seenProjects.add(project);
		// Puede reutilizar el nombre de uno borrado antes del off: aquella baja no es de este.
		projectsGoneBeforeOff.remove(project);
	}

	/**
	 * Alguien ha subido a mano un Proyecto ya emparejado. Si su Plano compartido falta, esa baja queda anulada
	 * y el Emparejamiento se suelta: borrar el Proyecto perdería lo recién subido.
	 *
	 * @param existing lo que existe ahora, o null si aún no se sabe
	 */
	void projectReuploaded(String project, UUID sharedPlan, Existing existing) {
		projectCreated(project);
		if (existing != null && existing.sharedPlans().contains(sharedPlan)) return;
		seenPlans.remove(sharedPlan);
		plansGoneBeforeOff.remove(sharedPlan);
	}

	/** El Plano compartido acaba de crearse: si se quita antes del siguiente ciclo también es una baja. */
	void sharedPlanCreated(UUID sharedPlan) {
		seenPlans.add(sharedPlan);
	}

	/**
	 * Qué hacer con cada Emparejamiento, según los Planos compartidos y Proyectos que existen ahora.
	 * Los que tienen los dos lados no salen en el resultado.
	 */
	List<Decision> decide(Collection<Pairing> pairings, Existing existing) {
		Set<UUID> sharedPlans = existing.sharedPlans();
		Set<String> projects = existing.projects();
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
