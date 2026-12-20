package smp.carpet428.compat.syncmatica;

import org.junit.jupiter.api.Test;
import smp.carpet428.compat.syncmatica.PairingTracker.Decision;
import smp.carpet428.compat.syncmatica.PairingTracker.Fate;
import smp.carpet428.compat.syncmatica.PairingTracker.Pairing;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** Cada test cuenta una secuencia de hechos sobre un Proyecto y su Plano compartido, ya emparejados. */
class PairingTrackerTest {
	private static final String PROYECTO = "granja";
	private static final UUID PLANO = new UUID(4, 28);

	private final PairingTracker tracker = new PairingTracker();
	private final Set<UUID> planos = new HashSet<>(Set.of(PLANO));
	private final Set<String> proyectos = new HashSet<>(Set.of(PROYECTO));
	private boolean subiendo;

	@Test
	void quitarElPlanoEsUnaBajaDeSyncmatica() {
		sinNovedad();
		planos.remove(PLANO);
		cicloDecide(Fate.REMOVED_IN_SYNCMATICA);
	}

	@Test
	void borrarElProyectoEsUnaBajaDeProyectos() {
		sinNovedad();
		proyectos.remove(PROYECTO);
		cicloDecide(Fate.REMOVED_IN_PROJECTS);
	}

	@Test
	void alArrancarSinElPlanoSeSuelta() {
		planos.remove(PLANO);
		cicloDecide(Fate.RELEASE);
	}

	@Test
	void alArrancarSinElProyectoSeSuelta() {
		proyectos.remove(PROYECTO);
		cicloDecide(Fate.RELEASE);
	}

	@Test
	void siFaltanLosDosLadosSeSuelta() {
		sinNovedad();
		planos.remove(PLANO);
		proyectos.remove(PROYECTO);
		cicloDecide(Fate.RELEASE);
	}

	@Test
	void unaSubidaEnCursoEsperaYAlTerminarSuPlanoQuitadoEsUnaBaja() {
		empiezaLaSubida();
		cicloDecide(Fate.WAIT);
		planos.remove(PLANO);
		cicloDecide(Fate.WAIT);
		terminaLaSubida();
		cicloDecide(Fate.REMOVED_IN_SYNCMATICA);
	}

	@Test
	void borrarElProyectoRecienSubidoAntesDelSiguienteCicloEsUnaBaja() {
		empiezaLaSubida();
		cicloDecide(Fate.WAIT);
		terminaLaSubida();
		proyectos.remove(PROYECTO);
		cicloDecide(Fate.REMOVED_IN_PROJECTS);
	}

	@Test
	void quitarElPlanoRecienCompartidoAntesDelSiguienteCicloEsUnaBaja() {
		planos.remove(PLANO);
		tracker.sharedPlanCreated(PLANO);
		cicloDecide(Fate.REMOVED_IN_SYNCMATICA);
	}

	@Test
	void conProyectosApagadoElPuenteEstaEnPausa() {
		assertFalse(tracker.tick(true, false));
		assertTrue(tracker.tick(true, true));
	}

	@Test
	void lasBajasAnterioresAApagarProyectosSePropagan() {
		sinNovedad();
		planos.remove(PLANO);
		proyectosApagado();
		cicloDecide(Fate.REMOVED_IN_SYNCMATICA);

		planos.add(PLANO);
		sinNovedad();
		proyectos.remove(PROYECTO);
		proyectosApagado();
		cicloDecide(Fate.REMOVED_IN_PROJECTS);
	}

	@Test
	void lasBajasConProyectosApagadoSePropagan() {
		sinNovedad();
		proyectosApagado();
		planos.remove(PLANO);
		proyectosApagado();
		cicloDecide(Fate.REMOVED_IN_SYNCMATICA);

		planos.add(PLANO);
		sinNovedad();
		proyectosApagado();
		proyectos.remove(PROYECTO);
		proyectosApagado();
		cicloDecide(Fate.REMOVED_IN_PROJECTS);
	}

	@Test
	void apagarYEncenderProyectosSinBajasNoDecideNada() {
		sinNovedad();
		proyectosApagado();
		sinNovedad();
	}

	@Test
	void unaSubidaQueTerminaConProyectosApagadoNoPierdeLaBajaDelPlano() {
		empiezaLaSubida();
		cicloDecide(Fate.WAIT);
		proyectosApagado();
		planos.remove(PLANO);
		terminaLaSubida();
		proyectosApagado();
		cicloDecide(Fate.REMOVED_IN_SYNCMATICA);
	}

	@Test
	void unaSubidaEnCursoSigueEsperandoAlEncenderProyectos() {
		empiezaLaSubida();
		cicloDecide(Fate.WAIT);
		proyectosApagado();
		cicloDecide(Fate.WAIT);
		terminaLaSubida();
		sinNovedad();
	}

	@Test
	void trasSyncmaticaEnOffUnEmparejamientoRotoSeSuelta() {
		sinNovedad();
		planos.remove(PLANO);
		syncmaticaApagado();
		cicloDecide(Fate.RELEASE);

		planos.add(PLANO);
		sinNovedad();
		syncmaticaApagado();
		proyectos.remove(PROYECTO);
		cicloDecide(Fate.RELEASE);
	}

	@Test
	void conLasDosReglasApagadasCuentaElOff() {
		sinNovedad();
		proyectosApagado();
		planos.remove(PLANO);
		assertFalse(tracker.tick(false, false));
		proyectosApagado();
		cicloDecide(Fate.RELEASE);
	}

	private void proyectosApagado() {
		assertFalse(tracker.tick(true, false));
	}

	private void syncmaticaApagado() {
		assertFalse(tracker.tick(false, true));
	}

	private void empiezaLaSubida() {
		subiendo = true;
		proyectos.remove(PROYECTO);
	}

	private void terminaLaSubida() {
		subiendo = false;
		proyectos.add(PROYECTO);
		tracker.projectCreated(PROYECTO);
	}

	private void sinNovedad() {
		assertEquals(List.of(), ciclo());
	}

	private void cicloDecide(Fate esperado) {
		assertEquals(List.of(new Decision(emparejamiento(), esperado)), ciclo());
	}

	private List<Decision> ciclo() {
		assertTrue(tracker.tick(true, true), "con las dos reglas encendidas el puente no está en pausa");
		return tracker.decide(List.of(emparejamiento()), planos, proyectos);
	}

	private Pairing emparejamiento() {
		return new Pairing(PROYECTO, PLANO, subiendo);
	}
}
