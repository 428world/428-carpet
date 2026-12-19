package smp.carpet428.client;

import com.mojang.blaze3d.platform.InputConstants;

/**
 * Botones del ratón con la numeración de siempre: 0 izquierdo, 1 derecho, 2 central.
 *
 * <p>En 26.x {@code MouseButtonEvent.button()} empieza en 1 (izquierdo 1, central 2, derecho 3).
 * Las pantallas del mod comparan con la numeración clásica, así que todo pasa por aquí.
 */
public final class MouseButtons428 {
    public static final int LEFT = 0;
    public static final int RIGHT = 1;
    public static final int MIDDLE = 2;

    private MouseButtons428() {}

    /** Traduce el número de botón de 26.x al clásico; los botones extra quedan a partir de 3. */
    public static int classic(int button) {
        if (button == InputConstants.MOUSE_BUTTON_LEFT) return LEFT;
        if (button == InputConstants.MOUSE_BUTTON_RIGHT) return RIGHT;
        if (button == InputConstants.MOUSE_BUTTON_MIDDLE) return MIDDLE;
        return button - 1;
    }

    public static int classic(net.minecraft.client.input.MouseButtonEvent event) {
        return classic(event.button());
    }

    /** El botón tal como lo guardan las teclas configurables de Controles. */
    public static InputConstants.Key key(net.minecraft.client.input.MouseButtonEvent event) {
        return InputConstants.Type.MOUSE.getOrCreate(event.button());
    }
}
