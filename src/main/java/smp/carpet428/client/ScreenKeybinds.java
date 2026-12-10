package smp.carpet428.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import smp.carpet428.client.ui.UiScreen;

/**
 * El dock de 428 se abre manteniendo la tecla de la lista de jugadores vanilla (Tab por defecto).
 * El menú 428 tiene su propia tecla, configurable en Controles (K por defecto).
 */
public final class ScreenKeybinds {
    public static KeyMapping menuKey;

    private ScreenKeybinds() {}

    public static void register() {
        menuKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
            "key.carpet428.menu", InputConstants.Type.KEYBOARD, InputConstants.KEY_K, KeyMapping.Category.register(smp.carpet428.Carpet428.id("main"))));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            DockOverlay428.tick(client, client.options.keyPlayerList.isDown());
            while (menuKey.consumeClick()) {
                if (client.gui.screen() == null && client.player != null) {
                    client.gui.setScreen(new Menu428Screen(null));
                }
            }
        });

        // Botón "← Menú" de la cabecera en las pantallas abiertas desde el menú.
        ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> {
            if (!(screen instanceof UiScreen ui)) return;
            ScreenMouseEvents.allowMouseClick(screen).register((s, ev) ->
                !(MouseButtons428.classic(ev) == MouseButtons428.LEFT && ui.isMenuBackHit(ev.x(), ev.y()) && Menu428Screen.goBack()));
        });
    }

    public static String quickDockKeyName() {
        return Minecraft.getInstance().options.keyPlayerList.getTranslatedKeyMessage().getString();
    }
}
