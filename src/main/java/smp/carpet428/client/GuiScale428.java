package smp.carpet428.client;

import com.mojang.blaze3d.platform.Window;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

/**
 * Escala de la UI del mod: sigue el "Tamaño de interfaz" de Minecraft (incluido Auto), con un tope para que
 * las pantallas del mod quepan. Pantallas y overlays del HUD usan siempre la misma escala efectiva.
 */
public final class GuiScale428 {
    /*
     * Espacio mínimo, en unidades de interfaz, que el mod deja a sus pantallas. Las ventanas del menú están
     * pensadas para 780×470 y por debajo de 640×360 el inventario del bot (348×298) y los paneles quedan
     * demasiado apretados, así que si el GUI scale del jugador deja menos, el mod baja la escala.
     */
    static final int MIN_UI_WIDTH = 640;
    static final int MIN_UI_HEIGHT = 360;

    private GuiScale428() {
    }

    /** Escala efectiva del mod para una ventana de {@code width}×{@code height} píxeles. */
    public static int effectiveScale(int width, int height, int guiScale, boolean forceUnicode) {
        int scale = Math.min(largestScaleFitting(width, height, guiScale, 320, 240),
            largestScaleFitting(width, height, 0, MIN_UI_WIDTH, MIN_UI_HEIGHT));
        // La fuente Unicode solo se ve nítida a escalas pares.
        if (forceUnicode && scale > 1 && scale % 2 != 0) scale--;
        return scale;
    }

    /** Mayor escala (como mucho {@code limit}, 0 = sin límite) que deja al menos minW×minH unidades; nunca menos de 1. */
    private static int largestScaleFitting(int width, int height, int limit, int minW, int minH) {
        int scale = 1;
        while (scale != limit && width / (scale + 1) >= minW && height / (scale + 1) >= minH) scale++;
        return scale;
    }

    /** True si la pantalla pertenece a este mod. */
    public static boolean isModScreen(Screen screen) {
        return screen != null && screen.getClass().getName().startsWith("smp.carpet428.");
    }

    /** Escala efectiva del mod con la ventana y las opciones actuales del cliente. */
    public static int modScale(Minecraft client) {
        Window w = client.getWindow();
        return effectiveScale(w.getWidth(), w.getHeight(), client.options.guiScale().get(), client.isEnforceUnicode());
    }

    /** Escala de ventana que corresponde a la pantalla indicada. */
    public static int scaleFor(Minecraft client, Screen screen) {
        if (isModScreen(screen)) return modScale(client);
        return client.getWindow().calculateScale(client.options.guiScale().get(), client.isEnforceUnicode());
    }

    /** Escala efectiva para los overlays del HUD del mod. */
    public static int hudScale(Minecraft client) {
        return modScale(client);
    }

    /** Factor a aplicar a la matriz del HUD (escala del mod / escala actual de la ventana). */
    public static float hudFactor(Minecraft client) {
        return (float) hudScale(client) / client.getWindow().getGuiScale();
    }

    public static int hudWidth(Minecraft client) {
        Window w = client.getWindow();
        int s = hudScale(client);
        return (w.getWidth() + s - 1) / s;
    }

    public static int hudHeight(Minecraft client) {
        Window w = client.getWindow();
        int s = hudScale(client);
        return (w.getHeight() + s - 1) / s;
    }

    public static double hudMouseX(Minecraft client) {
        Window w = client.getWindow();
        return client.mouseHandler.getScaledXPos(w) * w.getWidth() / Math.max(1, w.getGuiScaledWidth()) / hudScale(client);
    }

    public static double hudMouseY(Minecraft client) {
        Window w = client.getWindow();
        return client.mouseHandler.getScaledYPos(w) * w.getHeight() / Math.max(1, w.getGuiScaledHeight()) / hudScale(client);
    }
}
