package smp.carpet428;

import carpet.api.settings.Rule;
import carpet.api.settings.RuleCategory;

/** Reglas propias de 428 (las de {@link Carpet428Settings} vienen de Aeternum). */
public class Settings428 {
    @Rule(categories = {"428", RuleCategory.FEATURE}, options = {"off", "op", "all"})
    public static String syncmaticaSync = "off";
}
