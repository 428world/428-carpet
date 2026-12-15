package smp.carpet428.actions;

import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionSet;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;

/** Runs at most one step per tick; waits never sleep or stall the server thread. */
public final class CommandRunner {
    private static final ArrayDeque<Job> JOBS = new ArrayDeque<>();
    private static final Set<String> RUNNING = new HashSet<>();
    private CommandRunner() { }

    public static boolean start(MinecraftServer server, ServerPlayer requester, String packId) {
        CommandPack pack = CommandPackStore.get(packId);
        if (pack == null || !RUNNING.add(packId)) return false;
        // Commands run with the requester's own permissions, never console level: a pack an
        // operator wrote must not let a regular player run /op, /gamemode, etc. through it.
        PermissionSet permissions = requester != null ? requester.permissions() : null;
        JOBS.add(new Job(server, requester, packId, pack, permissions));
        CommandPackStore.markRun(pack, requester != null ? requester.getGameProfile().name() : "");
        smp.carpet428.network.CommandPacksNetworking.broadcast(server);
        announce(server, Component.literal("[Actions] ").withStyle(ChatFormatting.DARK_GRAY)
            .append(Component.literal("Ejecutando: " + pack.name).withStyle(ChatFormatting.AQUA)));
        return true;
    }
    public static void tick(MinecraftServer server) {
        if (JOBS.isEmpty()) return;
        Job job = JOBS.removeFirst();
        if (job.waitTicks-- > 0) { JOBS.addLast(job); return; }
        if (job.index >= job.pack.commands.size()) { finish(job, true); return; }
        CommandStep step = job.pack.commands.get(job.index++);
        if (step.type == CommandStep.Type.WAIT) job.waitTicks = Integer.parseInt(step.value) * 20;
        else {
            String command = step.value.startsWith("/") ? step.value.substring(1) : step.value;
            // Commands such as Carpet's /player can schedule and await server work.  Running
            // them directly from END_SERVER_TICK can deadlock the server watchdog; defer them
            // to the normal server task queue instead.
            server.execute(() -> runCommand(job, command));
            return;
        }
        JOBS.addLast(job);
    }
    private static void runCommand(Job job, String command) {
        boolean success;
        try {
            CommandSourceStack source = job.server.createCommandSourceStack();
            if (job.permissions != null) source = source.withPermission(job.permissions);
            source = source.withSuppressedOutput();
            boolean[] ok = {false};
            source = source.withCallback((s, result) -> ok[0] = s && result > 0);
            job.server.getCommands().performPrefixedCommand(source, command);
            success = ok[0];
        } catch (Exception ignored) {
            success = false;
        }
        Component marker = Component.literal(success ? "✓ " : "✕ ").withStyle(success ? ChatFormatting.GREEN : ChatFormatting.RED);
        announce(job.server, Component.literal("[Actions] ").withStyle(ChatFormatting.DARK_GRAY)
            .append(marker).append(Component.literal("/" + command).withStyle(ChatFormatting.DARK_GRAY)));
        JOBS.addLast(job);
    }
    private static void finish(Job job, boolean success) {
        RUNNING.remove(job.key);
        announce(job.server, Component.literal("[Actions] ").withStyle(ChatFormatting.DARK_GRAY)
            .append(Component.literal(success ? "Acción terminada." : "Acción cancelada.").withStyle(success ? ChatFormatting.GREEN : ChatFormatting.RED)));
    }
    private static void announce(MinecraftServer server, Component message) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) player.sendSystemMessage(message);
    }
    private static final class Job {
        final MinecraftServer server; final ServerPlayer requester; final String key; final CommandPack pack; final PermissionSet permissions; int index, waitTicks;
        Job(MinecraftServer server, ServerPlayer requester, String key, CommandPack pack, PermissionSet permissions) { this.server=server; this.requester=requester; this.key=key; this.pack=pack; this.permissions=permissions; }
    }
}
