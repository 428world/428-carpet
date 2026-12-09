package smp.carpet428.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.util.Window;
import smp.carpet428.Carpet428;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Escala fija para la UI del mod, independiente del "Tamaño de interfaz" de Minecraft.
 * Se configura en config/carpet428-client.json: "guiScale": 2 (por defecto), 0 = usar la escala de Minecraft.
 */
public final class GuiScale428 {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path PATH = FabricLoader.getInstance().getConfigDir().resolve("carpet428-client.json");
    private static final int DEFAULT_SCALE = 2;

    private static int configuredScale = DEFAULT_SCALE;

    private GuiScale428() {
    }

    private static final class Data {
        int guiScale = DEFAULT_SCALE;
    }

    public static void load() {
        Data data = null;
        try {
            if (Files.exists(PATH)) {
                data = GSON.fromJson(Files.readString(PATH), Data.class);
            }
        } catch (IOException | RuntimeException e) {
            Carpet428.LOGGER.error("No se pudo leer {}", PATH, e);
        }
        if (data == null) {
            data = new Data();
            try {
                Files.writeString(PATH, GSON.toJson(data));
            } catch (IOException e) {
                Carpet428.LOGGER.error("No se pudo escribir {}", PATH, e);
            }
        }
        configuredScale = Math.max(0, data.guiScale);
    }

    /** True si la pantalla pertenece a este mod. */
    public static boolean isModScreen(Screen screen) {
        return screen != null && screen.getClass().getName().startsWith("smp.carpet428.");
    }

    /** Escala fija a usar (ajustada para que quepa en la ventana), o -1 si está desactivada. */
    public static int forcedScale(MinecraftClient client) {
        if (configuredScale <= 0) return -1;
        return client.getWindow().calculateScaleFactor(configuredScale, client.forcesUnicodeFont());
    }

    /** Escala de ventana que corresponde a la pantalla indicada. */
    public static int scaleFor(MinecraftClient client, Screen screen) {
        int forced = forcedScale(client);
        if (forced > 0 && isModScreen(screen)) return forced;
        return client.getWindow().calculateScaleFactor(client.options.getGuiScale().getValue(), client.forcesUnicodeFont());
    }

    /** Escala efectiva para los overlays del HUD del mod. */
    public static int hudScale(MinecraftClient client) {
        int forced = forcedScale(client);
        return forced > 0 ? forced : client.getWindow().getScaleFactor();
    }

    /** Factor a aplicar a la matriz del HUD (escala del mod / escala actual de la ventana). */
    public static float hudFactor(MinecraftClient client) {
        return (float) hudScale(client) / client.getWindow().getScaleFactor();
    }

    public static int hudWidth(MinecraftClient client) {
        Window w = client.getWindow();
        int s = hudScale(client);
        return (w.getFramebufferWidth() + s - 1) / s;
    }

    public static int hudHeight(MinecraftClient client) {
        Window w = client.getWindow();
        int s = hudScale(client);
        return (w.getFramebufferHeight() + s - 1) / s;
    }

    public static double hudMouseX(MinecraftClient client) {
        Window w = client.getWindow();
        return client.mouse.getX() * w.getFramebufferWidth() / Math.max(1, w.getWidth()) / hudScale(client);
    }

    public static double hudMouseY(MinecraftClient client) {
        Window w = client.getWindow();
        return client.mouse.getY() * w.getFramebufferHeight() / Math.max(1, w.getHeight()) / hudScale(client);
    }
}
