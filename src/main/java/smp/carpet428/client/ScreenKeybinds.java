package smp.carpet428.client;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import org.lwjgl.glfw.GLFW;
import smp.carpet428.client.ui.UiScreen;

/**
 * El dock de 428 se abre manteniendo la tecla de la lista de jugadores vanilla (Tab por defecto).
 * El menú 428 tiene su propia tecla, configurable en Controles (K por defecto).
 */
public final class ScreenKeybinds {
    public static KeyBinding menuKey;

    private ScreenKeybinds() {}

    public static void register() {
        menuKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
            "key.carpet428.menu", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_K, "category.carpet428"));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            DockOverlay428.tick(client, client.options.playerListKey.isPressed());
            while (menuKey.wasPressed()) {
                if (client.currentScreen == null && client.player != null) {
                    client.setScreen(new Menu428Screen(null));
                }
            }
        });

        // Botón "← Menú" de la cabecera en las pantallas abiertas desde el menú.
        ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> {
            if (!(screen instanceof UiScreen ui)) return;
            ScreenMouseEvents.allowMouseClick(screen).register((s, mx, my, button) ->
                !(button == 0 && ui.isMenuBackHit(mx, my) && Menu428Screen.goBack()));
        });
    }

    public static String quickDockKeyName() {
        return MinecraftClient.getInstance().options.playerListKey.getBoundKeyLocalizedText().getString();
    }
}
