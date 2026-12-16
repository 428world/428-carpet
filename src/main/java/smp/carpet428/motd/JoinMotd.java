package smp.carpet428.motd;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;

/** Provides 428's active uptime string for the MOTD overlay card. */
public final class JoinMotd {
    /** Apertura del servidor 428: sábado 19 de diciembre de 2026 a las 16:00 UTC. */
    private static final Instant APERTURA = Instant.parse("2026-12-19T16:00:00Z");
    /** Día de la apertura en UTC; los años y días de tiempo activo se cuentan desde aquí. */
    private static final LocalDate FOUNDATION_DATE = LocalDate.ofInstant(APERTURA, ZoneOffset.UTC);
    private static final String CUANDO = "19/12/2026 16:00 UTC";

    private JoinMotd() { }

    public static String activeTime() {
        return activeTime(Instant.now());
    }

    static String activeTime(Instant now) {
        if (now.isBefore(APERTURA)) {
            Duration left = Duration.between(now, APERTURA);
            long days = left.toDays();
            if (days >= 1) return (days == 1 ? "Abre en 1 día" : "Abre en " + days + " días") + " (" + CUANDO + ")";
            long hours = left.toHours();
            if (hours >= 1) return (hours == 1 ? "Abre en 1 hora" : "Abre en " + hours + " horas") + " (16:00 UTC)";
            long minutes = Math.max(1, left.toMinutes());
            return (minutes == 1 ? "Abre en 1 minuto" : "Abre en " + minutes + " minutos") + " (16:00 UTC)";
        }
        LocalDate today = LocalDate.ofInstant(now, ZoneOffset.UTC);
        if (today.isEqual(FOUNDATION_DATE)) return "¡Abierto hoy!";
        int years = today.getYear() - FOUNDATION_DATE.getYear();
        LocalDate anniversary = FOUNDATION_DATE.plusYears(years);
        if (anniversary.isAfter(today)) anniversary = FOUNDATION_DATE.plusYears(--years);
        long days = ChronoUnit.DAYS.between(anniversary, today);
        String y = years + (years == 1 ? " año" : " años");
        String d = days + (days == 1 ? " día" : " días");
        if (years == 0) return "Tiempo activo: " + d;
        if (days == 0) return "Tiempo activo: " + y;
        return "Tiempo activo: " + y + " " + d;
    }
}
