package smp.carpet428.util;

import carpet.patches.EntityPlayerMPFake;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import smp.carpet428.Carpet428Settings;

/** Regla unlockAllRecipes: da todas las recetas a los jugadores. Los bots quedan fuera. */
public final class RecipeUnlocker {
    private RecipeUnlocker() {}

    /** Vanilla salta las recetas que el jugador ya tiene y no avisa si no hay ninguna nueva. */
    public static void unlock(MinecraftServer server, ServerPlayer player) {
        if (!Carpet428Settings.unlockAllRecipes || player instanceof EntityPlayerMPFake) return;
        player.awardRecipes(server.getRecipeManager().getRecipes());
    }

    public static void unlockAll(MinecraftServer server) {
        // El observador de la regla también salta cuando Carpet lee carpet.conf al arrancar.
        if (server == null || server.getPlayerList() == null) return;
        for (ServerPlayer player : server.getPlayerList().getPlayers()) unlock(server, player);
    }
}
