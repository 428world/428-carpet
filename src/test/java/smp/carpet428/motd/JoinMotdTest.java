package smp.carpet428.motd;

import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;

class JoinMotdTest {
    private static String at(String iso) { return JoinMotd.activeTime(Instant.parse(iso)); }

    @Test
    void cuentaAtrasHastaLaApertura() {
        assertEquals("Abre en 3 días (19/12/2026 16:00 UTC)", at("2026-12-16T12:00:00Z"));
        assertEquals("Abre en 1 día (19/12/2026 16:00 UTC)", at("2026-12-18T15:00:00Z"));
        assertEquals("Abre en 5 horas (16:00 UTC)", at("2026-12-19T10:30:00Z"));
        assertEquals("Abre en 1 hora (16:00 UTC)", at("2026-12-19T14:59:00Z"));
        assertEquals("Abre en 20 minutos (16:00 UTC)", at("2026-12-19T15:40:00Z"));
        assertEquals("Abre en 1 minuto (16:00 UTC)", at("2026-12-19T15:59:30Z"));
    }

    @Test
    void tiempoActivoDesdeLaApertura() {
        assertEquals("¡Abierto hoy!", at("2026-12-19T16:00:00Z"));
        assertEquals("¡Abierto hoy!", at("2026-12-19T23:59:00Z"));
        assertEquals("Tiempo activo: 1 día", at("2026-12-20T00:00:00Z"));
        assertEquals("Tiempo activo: 1 año", at("2027-12-19T08:00:00Z"));
        assertEquals("Tiempo activo: 1 año 3 días", at("2027-12-22T08:00:00Z"));
    }
}
