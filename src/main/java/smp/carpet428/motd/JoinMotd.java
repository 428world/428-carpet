package smp.carpet428.motd;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/** Provides 428's active uptime string for the MOTD overlay card. */
public final class JoinMotd {
    /** Apertura del servidor 428: domingo 20 de diciembre de 2026. */
    private static final LocalDate FOUNDATION_DATE = LocalDate.of(2026, 12, 20);

    private JoinMotd() { }

    public static String activeTime() {
        LocalDate today = LocalDate.now();
        if (today.isBefore(FOUNDATION_DATE)) {
            long left = ChronoUnit.DAYS.between(today, FOUNDATION_DATE);
            return left == 1 ? "Abre mañana (20/12/2026)" : "Abre en " + left + " días (20/12/2026)";
        }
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
