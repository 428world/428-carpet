package smp.carpet428.client;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class GuiScale428Test {
    private static final int AUTO = 0;

    @Test
    void a1080pLasEscalasQueCabenSeRespetan() {
        assertEquals(1, GuiScale428.effectiveScale(1920, 1080, 1, false));
        assertEquals(2, GuiScale428.effectiveScale(1920, 1080, 2, false));
        assertEquals(3, GuiScale428.effectiveScale(1920, 1080, 3, false));
    }

    @Test
    void a1080pConEscala4OAutoSeBajaA3ParaQueQuepa() {
        assertEquals(3, GuiScale428.effectiveScale(1920, 1080, 4, false));
        assertEquals(3, GuiScale428.effectiveScale(1920, 1080, AUTO, false));
    }

    @Test
    void a1440pSeRespetaHasta4() {
        assertEquals(4, GuiScale428.effectiveScale(2560, 1440, 4, false));
        assertEquals(4, GuiScale428.effectiveScale(2560, 1440, 5, false));
        assertEquals(4, GuiScale428.effectiveScale(2560, 1440, AUTO, false));
    }

    @Test
    void a4kAutoDa6() {
        assertEquals(6, GuiScale428.effectiveScale(3840, 2160, AUTO, false));
    }

    @Test
    void a720pAutoDa2() {
        assertEquals(2, GuiScale428.effectiveScale(1280, 720, AUTO, false));
    }

    @Test
    void enUnaVentanaMenorQue640x360SeUsaComoMinimo1() {
        assertEquals(1, GuiScale428.effectiveScale(800, 500, AUTO, false));
        assertEquals(1, GuiScale428.effectiveScale(800, 500, 2, false));
    }

    @Test
    void unaEscalaMayorQueLaQuePermiteMinecraftSeQuedaEnElMaximoQueCabe() {
        assertEquals(3, GuiScale428.effectiveScale(1920, 1080, 10, false));
    }

    @Test
    void conUnicodeForzadaUnaEscalaImparSeRedondeaALaParDeAbajo() {
        assertEquals(2, GuiScale428.effectiveScale(1920, 1080, 3, true));
    }

    @Test
    void conUnicodeForzadaUnaEscalaParNoCambia() {
        assertEquals(2, GuiScale428.effectiveScale(1920, 1080, 2, true));
        assertEquals(4, GuiScale428.effectiveScale(2560, 1440, 4, true));
    }

    @Test
    void conUnicodeForzadaLaEscala1SeQuedaEn1() {
        assertEquals(1, GuiScale428.effectiveScale(1920, 1080, 1, true));
        assertEquals(1, GuiScale428.effectiveScale(800, 500, AUTO, true));
    }
}
