package smp.carpet428.compat.syncmatica;

import org.junit.jupiter.api.Test;
import smp.carpet428.compat.syncmatica.PairingTracker.Decision;
import smp.carpet428.compat.syncmatica.PairingTracker.Existing;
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
		assertFalse(updateRules(true, false));
		assertTrue(updateRules(true, true));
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
	void lasBajasAnterioresAlOffSePropagan() {
		sinNovedad();
		planos.remove(PLANO);
		syncmaticaApagado();
		cicloDecide(Fate.REMOVED_IN_SYNCMATICA);

		planos.add(PLANO);
		sinNovedad();
		proyectos.remove(PROYECTO);
		syncmaticaApagado();
		cicloDecide(Fate.REMOVED_IN_PROJECTS);
	}

	@Test
	void lasBajasDuranteElOffSeSueltan() {
		sinNovedad();
		syncmaticaApagado();
		planos.remove(PLANO);
		cicloDecide(Fate.RELEASE);

		planos.add(PLANO);
		sinNovedad();
		syncmaticaApagado();
		proyectos.remove(PROYECTO);
		cicloDecide(Fate.RELEASE);
	}

	@Test
	void unaBajaJustoDespuesDelOffSePropaga() {
		sinNovedad();
		syncmaticaApagado();
		proyectosApagado();
		planos.remove(PLANO);
		cicloDecide(Fate.REMOVED_IN_SYNCMATICA);
	}

	@Test
	void conLasDosReglasApagadasUnaBajaDuranteElOffSeSuelta() {
		sinNovedad();
		proyectosApagado();
		todoApagado();
		planos.remove(PLANO);
		proyectosApagado();
		cicloDecide(Fate.RELEASE);

		planos.add(PLANO);
		sinNovedad();
		syncmaticaApagado();
		todoApagado();
		proyectos.remove(PROYECTO);
		syncmaticaApagado();
		cicloDecide(Fate.RELEASE);
	}

	@Test
	void conLasDosReglasApagadasUnaBajaAnteriorAlOffSePropaga() {
		sinNovedad();
		proyectosApagado();
		planos.remove(PLANO);
		todoApagado();
		proyectosApagado();
		cicloDecide(Fate.REMOVED_IN_SYNCMATICA);

		planos.add(PLANO);
		sinNovedad();
		proyectosApagado();
		proyectos.remove(PROYECTO);
		todoApagado();
		syncmaticaApagado();
		cicloDecide(Fate.REMOVED_IN_PROJECTS);
	}

	@Test
	void unOffBreveSinBajasNoDecideNada() {
		sinNovedad();
		syncmaticaApagado();
		sinNovedad();
	}

	@Test
	void repetirElOffNoCambiaCuandoOcurrioLaBaja() {
		sinNovedad();
		planos.remove(PLANO);
		syncmaticaApagado();
		proyectosApagado();
		syncmaticaApagado();
		cicloDecide(Fate.REMOVED_IN_SYNCMATICA);

		planos.add(PLANO);
		sinNovedad();
		syncmaticaApagado();
		planos.remove(PLANO);
		proyectosApagado();
		syncmaticaApagado();
		cicloDecide(Fate.RELEASE);
	}

	@Test
	void unPlanoQuitadoDuranteElOffSeSueltaAunqueLaSubidaTermineDespues() {
		empiezaLaSubida();
		cicloDecide(Fate.WAIT);
		syncmaticaApagado();
		planos.remove(PLANO);
		cicloDecide(Fate.WAIT);
		syncmaticaApagado();
		cicloDecide(Fate.WAIT);
		terminaLaSubida();
		cicloDecide(Fate.RELEASE);
	}

	@Test
	void unPlanoQuitadoAntesDelOffConLaSubidaEnCursoEsUnaBaja() {
		empiezaLaSubida();
		cicloDecide(Fate.WAIT);
		planos.remove(PLANO);
		syncmaticaApagado();
		terminaLaSubida();
		cicloDecide(Fate.REMOVED_IN_SYNCMATICA);
	}

	@Test
	void unProyectoSubidoYBorradoDuranteElOffSeSuelta() {
		// Ya hubo otro Proyecto con ese nombre: su baja no cuenta para el nuevo.
		sinNovedad();
		empiezaLaSubida();
		cicloDecide(Fate.WAIT);
		syncmaticaApagado();
		terminaLaSubida();
		proyectos.remove(PROYECTO);
		cicloDecide(Fate.RELEASE);
	}

	@Test
	void unProyectoSubidoDuranteElOffYBorradoDespuesEsUnaBaja() {
		empiezaLaSubida();
		cicloDecide(Fate.WAIT);
		syncmaticaApagado();
		terminaLaSubida();
		sinNovedad();
		proyectos.remove(PROYECTO);
		cicloDecide(Fate.REMOVED_IN_PROJECTS);
	}

	@Test
	void resubirElProyectoAnulaLaBajaDelPlano() {
		sinNovedad();
		planos.remove(PLANO);
		resubeElProyecto();
		cicloDecide(Fate.RELEASE);
	}

	@Test
	void resubirElProyectoDuranteElOffAnulaLaBajaAnteriorDelPlano() {
		sinNovedad();
		planos.remove(PLANO);
		syncmaticaApagado();
		resubeElProyecto();
		cicloDecide(Fate.RELEASE);
	}

	@Test
	void resubirYBorrarElProyectoDuranteElOffAnulaSuBajaAnterior() {
		sinNovedad();
		proyectos.remove(PROYECTO);
		syncmaticaApagado();
		resubeElProyecto();
		syncmaticaApagado();
		proyectos.remove(PROYECTO);
		cicloDecide(Fate.RELEASE);
	}

	@Test
	void unaBajaAnteriorAlOffEsperaALaResubidaEnCursoYQuedaAnulada() {
		sinNovedad();
		planos.remove(PLANO);
		syncmaticaApagado();
		subiendo = true;
		cicloDecide(Fate.WAIT);
		subiendo = false;
		resubeElProyecto();
		cicloDecide(Fate.RELEASE);
	}

	@Test
	void quitarElPlanoDespuesDeResubirElProyectoSigueSiendoUnaBaja() {
		sinNovedad();
		resubeElProyecto();
		planos.remove(PLANO);
		cicloDecide(Fate.REMOVED_IN_SYNCMATICA);
	}

	@Test
	void unOffAntesDelPrimerCicloNoBorraNada() {
		syncmaticaApagado();
		planos.remove(PLANO);
		proyectosApagado();
		syncmaticaApagado();
		cicloDecide(Fate.RELEASE);
	}

	@Test
	void siSyncmaticaNoEstaListoAlCambiarLaReglaNoSeBorraNada() {
		sinNovedad();
		assertFalse(tracker.updateRules(false, true, () -> null));
		planos.remove(PLANO);
		assertTrue(tracker.updateRules(true, true, () -> null));
		cicloDecide(Fate.RELEASE);
	}

	private void todoApagado() {
		assertFalse(updateRules(false, false));
	}

	private void proyectosApagado() {
		assertFalse(updateRules(true, false));
	}

	private void syncmaticaApagado() {
		assertFalse(updateRules(false, true));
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

	private void resubeElProyecto() {
		proyectos.add(PROYECTO);
		tracker.projectReuploaded(PROYECTO, PLANO, existentes());
	}

	private void sinNovedad() {
		assertEquals(List.of(), ciclo());
	}

	private void cicloDecide(Fate esperado) {
		assertEquals(List.of(new Decision(emparejamiento(), esperado)), ciclo());
	}

	private List<Decision> ciclo() {
		assertTrue(updateRules(true, true), "con las dos reglas encendidas el puente no está en pausa");
		return tracker.decide(List.of(emparejamiento()), existentes());
	}

	private boolean updateRules(boolean syncmatica, boolean conProyectos) {
		return tracker.updateRules(syncmatica, conProyectos, this::existentes);
	}

	private Existing existentes() {
		return new Existing(Set.copyOf(planos), Set.copyOf(proyectos));
	}

	private Pairing emparejamiento() {
		return new Pairing(PROYECTO, PLANO, subiendo);
	}
}
