package smp.carpet428.client;

import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.Identifier;
import smp.carpet428.Carpet428;
import smp.carpet428.mixin.client.HandledScreenAccessor;

/** Botón con el logo de 428 en el inventario y en el menú de pausa que abre el menú 428 a pantalla completa. */
public final class LogoButton428 extends AbstractButton {
    private static final Identifier LOGO = Carpet428.id("textures/gui/carpet428_logo_square.png");
    private static final int SIZE = 20;
    /** Solo queda a la vista el borde exterior del botón; el logo cuadrado tapa el bisel. */
    private static final int LOGO_MARGIN = 1;
    private static final int LOGO_SIZE = SIZE - 2 * LOGO_MARGIN;

    private LogoButton428(int x, int y) {
        super(x, y, SIZE, SIZE, Component.literal("428"));
        setTooltip(Tooltip.create(Component.literal("Menú 428")));
    }

    @Override
    public void onPress(net.minecraft.client.input.InputWithModifiers input) {
        Minecraft client = Minecraft.getInstance();
        client.gui.setScreen(new Menu428Screen(client.gui.screen()));
    }

    @Override
    protected void extractContents(GuiGraphicsExtractor context) {
        int mouseX = context.mouseX();
        int mouseY = context.mouseY();
        float delta = context.partialTicks();
        extractDefaultSprite(context);
        context.blit(GuiPipeline.TEXTURED, LOGO, getX() + LOGO_MARGIN, getY() + LOGO_MARGIN, 0f, 0f, LOGO_SIZE, LOGO_SIZE, LOGO_SIZE, LOGO_SIZE);
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput builder) {
        defaultButtonNarrationText(builder);
    }

    public static void register() {
        ScreenEvents.AFTER_INIT.register((client, screen, scaledWidth, scaledHeight) -> {
            if (!DockOverlay428.canOpen(client)) return;
            if (screen instanceof InventoryScreen || screen instanceof CreativeModeInventoryScreen) {
                LogoButton428 button = new LogoButton428(0, 0);
                placeNextToInventory(screen, button);
                Screens.getWidgets(screen).add(button);
                // La posición del panel cambia al abrir el libro de recetas: se recoloca en cada frame.
                ScreenEvents.beforeExtract(screen).register((s, ctx) -> placeNextToInventory(s, button));
            } else if (screen instanceof PauseScreen) {
                AbstractWidget back = findButton(screen, "menu.returnToGame");
                int x = back != null ? back.getX() + back.getWidth() + 4 : scaledWidth - SIZE - 4;
                int y = back != null ? back.getY() : 4;
                Screens.getWidgets(screen).add(new LogoButton428(x, y));
            }
        });
    }

    private static void placeNextToInventory(Screen screen, LogoButton428 button) {
        if (!(screen instanceof AbstractContainerScreen<?>)) return;
        HandledScreenAccessor acc = (HandledScreenAccessor) screen;
        button.setX(acc.carpet428$getX() + acc.carpet428$getBackgroundWidth() + 2);
        button.setY(acc.carpet428$getY());
    }

    private static AbstractWidget findButton(Screen screen, String translationKey) {
        for (AbstractWidget w : Screens.getWidgets(screen)) {
            if (w.getMessage().getContents() instanceof TranslatableContents t && translationKey.equals(t.getKey())) {
                return w;
            }
        }
        return null;
    }
}
