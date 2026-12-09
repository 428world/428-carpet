package smp.carpet428.client;

import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.GameMenuScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.ingame.CreativeInventoryScreen;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.client.gui.screen.ingame.InventoryScreen;
import net.minecraft.client.gui.screen.narration.NarrationMessageBuilder;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.client.gui.widget.PressableWidget;
import net.minecraft.text.Text;
import net.minecraft.text.TranslatableTextContent;
import net.minecraft.util.Identifier;
import smp.carpet428.Carpet428;
import smp.carpet428.mixin.client.HandledScreenAccessor;

/** Botón con el logo de 428 en el inventario y en el menú de pausa que abre el menú 428 a pantalla completa. */
public final class LogoButton428 extends PressableWidget {
    private static final Identifier LOGO = Carpet428.id("textures/gui/carpet428_logo.png");
    private static final int SIZE = 20;

    private LogoButton428(int x, int y) {
        super(x, y, SIZE, SIZE, Text.literal("428"));
        setTooltip(Tooltip.of(Text.literal("Menú 428")));
    }

    @Override
    public void onPress() {
        MinecraftClient client = MinecraftClient.getInstance();
        client.setScreen(new Menu428Screen(client.currentScreen));
    }

    @Override
    public void drawMessage(DrawContext context, net.minecraft.client.font.TextRenderer textRenderer, int color) {
        context.drawTexture(RenderPipelines.GUI_TEXTURED, LOGO, getX() + 2, getY() + 2, 0f, 0f, SIZE - 4, SIZE - 4, SIZE - 4, SIZE - 4);
    }

    @Override
    protected void appendClickableNarrations(NarrationMessageBuilder builder) {
        appendDefaultNarrations(builder);
    }

    public static void register() {
        ScreenEvents.AFTER_INIT.register((client, screen, scaledWidth, scaledHeight) -> {
            if (!DockOverlay428.canOpen(client)) return;
            if (screen instanceof InventoryScreen || screen instanceof CreativeInventoryScreen) {
                LogoButton428 button = new LogoButton428(0, 0);
                placeNextToInventory(screen, button);
                Screens.getButtons(screen).add(button);
                // La posición del panel cambia al abrir el libro de recetas: se recoloca en cada frame.
                ScreenEvents.beforeRender(screen).register((s, ctx, mx, my, d) -> placeNextToInventory(s, button));
            } else if (screen instanceof GameMenuScreen) {
                ClickableWidget back = findButton(screen, "menu.returnToGame");
                int x = back != null ? back.getX() + back.getWidth() + 4 : scaledWidth - SIZE - 4;
                int y = back != null ? back.getY() : 4;
                Screens.getButtons(screen).add(new LogoButton428(x, y));
            }
        });
    }

    private static void placeNextToInventory(Screen screen, LogoButton428 button) {
        if (!(screen instanceof HandledScreen<?>)) return;
        HandledScreenAccessor acc = (HandledScreenAccessor) screen;
        button.setX(acc.carpet428$getX() + acc.carpet428$getBackgroundWidth() + 2);
        button.setY(acc.carpet428$getY());
    }

    private static ClickableWidget findButton(Screen screen, String translationKey) {
        for (ClickableWidget w : Screens.getButtons(screen)) {
            if (w.getMessage().getContent() instanceof TranslatableTextContent t && translationKey.equals(t.getKey())) {
                return w;
            }
        }
        return null;
    }
}
