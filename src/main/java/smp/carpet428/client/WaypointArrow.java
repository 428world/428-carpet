package smp.carpet428.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import smp.carpet428.Carpet428;
import smp.carpet428.network.ScreenOpenNetworking.WaypointInfo;

/**
 * Flecha hacia un waypoint, relativa a donde mira el jugador. Son sprites de 7×7 (no glifos de la fuente,
 * que dibuja las diagonales más pequeñas) en blanco, teñidos con el color del texto.
 */
final class WaypointArrow {
    static final int SIZE = 7;
    private static final Identifier TEX = Carpet428.id("textures/gui/waypoint_arrows.png");

    private WaypointArrow() {}

    /** 0 = delante, en sentido horario de 45 en 45 grados (1 delante-derecha … 7 delante-izquierda). */
    static int index(double dx, double dz, float yaw) {
        double target = Math.toDegrees(Math.atan2(-dx, dz));
        double rel = Mth.wrapDegrees(target - yaw);
        return Math.floorMod((int) Math.round(rel / 45.0), 8);
    }

    static int index(Player player, WaypointInfo wp) {
        return index(wp.x + 0.5 - player.getX(), wp.z + 0.5 - player.getZ(), player.getYRot());
    }

    /** Dibuja la flecha con la esquina superior izquierda en (x, y): a la altura de una línea de texto. */
    static void draw(GuiGraphicsExtractor c, int index, int x, int y, int color) {
        c.blit(RenderPipelines.GUI_TEXTURED, TEX, x, y, index * SIZE, 0f, SIZE, SIZE, SIZE * 8, SIZE, color);
    }
}
