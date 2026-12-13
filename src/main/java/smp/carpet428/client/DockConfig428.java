package smp.carpet428.client;

import com.google.gson.Gson;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import net.fabricmc.loader.api.FabricLoader;

/**
 * Qué enseña el dock de Tab a este jugador (config/carpet428/dock.json, en el cliente y para todos los servidores).
 * Se guarda lo que está oculto, así lo nuevo sale visible por defecto.
 *
 * Claves: header, servers, tile:menu (apagada por defecto), tasks, notes, waypoints, dims, cs, cb y tile:&lt;id&gt; para cada apartado.
 */
public final class DockConfig428 {
    private static final Gson GSON = new Gson();
    private static final Path CFG = FabricLoader.getInstance().getConfigDir().resolve("carpet428/dock.json");
    /** Piezas que salen apagadas hasta que el jugador las enciende. */
    private static final Set<String> OPT_IN = Set.of("tile:menu");
    private static Set<String> hidden;
    private static Set<String> enabled;

    private DockConfig428() {}

    private static final class Data {
        List<String> hidden = List.of();
        List<String> enabled = List.of();
    }

    private static Set<String> hidden() {
        if (hidden == null) {
            hidden = new LinkedHashSet<>();
            enabled = new LinkedHashSet<>();
            try {
                if (Files.exists(CFG)) {
                    Data d = GSON.fromJson(Files.readString(CFG), Data.class);
                    if (d != null && d.hidden != null) hidden.addAll(d.hidden);
                    if (d != null && d.enabled != null) enabled.addAll(d.enabled);
                }
            } catch (Exception ignored) { }
        }
        return hidden;
    }

    private static void save() {
        try {
            Data d = new Data();
            d.hidden = List.copyOf(hidden());
            d.enabled = List.copyOf(enabled);
            Files.createDirectories(CFG.getParent());
            Files.writeString(CFG, GSON.toJson(d));
        } catch (Exception ignored) { }
    }

    public static boolean shows(String key) {
        if (OPT_IN.contains(key)) {
            hidden();
            return enabled.contains(key);
        }
        return !hidden().contains(key);
    }

    public static void set(String key, boolean show) {
        hidden();
        if (OPT_IN.contains(key)) {
            if (show) enabled.add(key);
            else enabled.remove(key);
        } else if (show) hidden.remove(key);
        else hidden.add(key);
        save();
    }

    public static void toggle(String key) {
        set(key, !shows(key));
    }

    public static void reset() {
        hidden().clear();
        save();
    }

    /** Todo visible, también lo que sale apagado por defecto. */
    public static void showAll() {
        hidden().clear();
        enabled.addAll(OPT_IN);
        save();
    }
}
