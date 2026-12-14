package smp.carpet428.network;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import smp.carpet428.Settings428;
import smp.carpet428.actions.CommandPackStore;
import smp.carpet428.actions.CommandRunner;

public final class CommandPacksNetworking {
    private CommandPacksNetworking() { }
    public static void registerPayloads() {
        PayloadTypeRegistry.clientboundPlay().register(CommandPacksDataPayload.ID, CommandPacksDataPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(CommandPacksUpdatePayload.ID, CommandPacksUpdatePayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(CommandActionRunPayload.ID, CommandActionRunPayload.CODEC);
        // Con la regla commandActions apagada no se arranca ni se reescribe nada por red, igual que con /actions y !!.
        ServerPlayNetworking.registerGlobalReceiver(CommandPacksUpdatePayload.ID, (payload, context) -> {
            if (!Settings428.commandActions) { disabled(context.player()); return; }
            if (!context.player().permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER)) return;
            if (!CommandPackStore.replace(payload.json())) context.player().sendSystemMessage(Component.literal("[Actions] Datos rechazados: revisa nombres, comandos y esperas."));
            broadcast(context.server());
        });
        ServerPlayNetworking.registerGlobalReceiver(CommandActionRunPayload.ID, (payload, context) -> {
            if (!Settings428.commandActions) { disabled(context.player()); return; }
            if (!CommandRunner.start(context.server(), context.player(), payload.packId()))
                context.player().sendSystemMessage(Component.literal("[Actions] Ese paquete no existe o ya se está ejecutando."));
        });
    }
    private static void disabled(ServerPlayer player) { player.sendSystemMessage(Component.literal("[Actions] Las acciones están desactivadas en este servidor.")); }
    public static void sendSnapshot(ServerPlayer player, boolean open) {
        if (ServerPlayNetworking.canSend(player, CommandPacksDataPayload.ID))
            ServerPlayNetworking.send(player, new CommandPacksDataPayload(CommandPackStore.snapshot(), open, player.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER)));
    }
    public static void broadcast(MinecraftServer server) { for (ServerPlayer player : server.getPlayerList().getPlayers()) sendSnapshot(player, false); }
}
