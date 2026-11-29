package smp.aeternum.carpet.mixin;

import java.util.List;
import java.util.Set;
import net.minecraft.network.packet.Packet;
import net.minecraft.network.packet.s2c.play.ScoreboardScoreUpdateS2CPacket;
import net.minecraft.scoreboard.ScoreHolder;
import net.minecraft.scoreboard.ScoreboardDisplaySlot;
import net.minecraft.scoreboard.ScoreboardObjective;
import net.minecraft.scoreboard.ScoreboardScore;
import net.minecraft.scoreboard.ServerScoreboard;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.PlayerManager;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import smp.aeternum.carpet.stats.ScoreboardConfigStore;

@Mixin(ServerScoreboard.class)
public abstract class ServerScoreboardMixin {
    @Shadow
    @Final
    private MinecraftServer server;

    @Shadow
    @Final
    private Set<ScoreboardObjective> syncableObjectives;

    @Unique
    private boolean aeternum$isSidebarObjective(ScoreboardObjective objective) {
        return objective != null
            && ((ServerScoreboard) (Object) this).getObjectiveForSlot(ScoreboardDisplaySlot.SIDEBAR) == objective;
    }

    @Inject(method = "createChangePackets", at = @At("RETURN"))
    private void aeternum$filterSidebarChangePackets(
        ScoreboardObjective objective,
        CallbackInfoReturnable<List<Packet<?>>> cir
    ) {
        if (!aeternum$isSidebarObjective(objective)) {
            return;
        }
        List<Packet<?>> packets = cir.getReturnValue();
        if (packets == null) {
            return;
        }
        String objName = objective.getName();
        packets.removeIf(p -> p instanceof ScoreboardScoreUpdateS2CPacket upd
            && !ScoreboardConfigStore.isOwnerIncluded(objName, upd.scoreHolderName()));
        if (ScoreboardConfigStore.getOrDefault(objName).totalEnabled) {
            packets.add(ScoreboardConfigStore.createSidebarTotalPacket((ServerScoreboard) (Object) this, objective));
        }
    }

    @Redirect(
        method = "updateScore",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/server/PlayerManager;sendToAll(Lnet/minecraft/network/packet/Packet;)V"
        )
    )
    private void aeternum$filterSidebarScoreUpdate(
        PlayerManager playerManager,
        Packet<?> packet,
        ScoreHolder scoreHolder,
        ScoreboardObjective objective,
        ScoreboardScore score
    ) {
        if (aeternum$isSidebarObjective(objective)
            && !ScoreboardConfigStore.isOwnerIncluded(objective.getName(), scoreHolder.getNameForScoreboard())) {
            return;
        }
        playerManager.sendToAll(packet);
    }

    @Inject(method = "updateScore", at = @At("TAIL"))
    private void aeternum$updateSidebarTotalOnScore(
        ScoreHolder scoreHolder,
        ScoreboardObjective objective,
        ScoreboardScore score,
        CallbackInfo ci
    ) {
        if (aeternum$isSidebarObjective(objective)
            && syncableObjectives.contains(objective)
            && ScoreboardConfigStore.getOrDefault(objective.getName()).totalEnabled) {
            server.getPlayerManager().sendToAll(
                ScoreboardConfigStore.createSidebarTotalPacket((ServerScoreboard) (Object) this, objective)
            );
        }
    }

    @Inject(method = "onScoreRemoved", at = @At("TAIL"))
    private void aeternum$updateSidebarTotalOnRemove(
        ScoreHolder scoreHolder,
        ScoreboardObjective objective,
        CallbackInfo ci
    ) {
        if (aeternum$isSidebarObjective(objective)
            && syncableObjectives.contains(objective)
            && ScoreboardConfigStore.getOrDefault(objective.getName()).totalEnabled) {
            server.getPlayerManager().sendToAll(
                ScoreboardConfigStore.createSidebarTotalPacket((ServerScoreboard) (Object) this, objective)
            );
        }
    }

    @Inject(method = "setObjectiveSlot", at = @At("TAIL"))
    private void aeternum$resyncMultiSlotSidebar(
        ScoreboardDisplaySlot slot,
        ScoreboardObjective objective,
        CallbackInfo ci
    ) {
        if (slot == ScoreboardDisplaySlot.SIDEBAR
            && objective != null
            && syncableObjectives.contains(objective)
            && ((ServerScoreboard) (Object) this).countDisplaySlots(objective) > 1) {
            ScoreboardConfigStore.resyncSidebarObjective(server, objective);
        }
    }
}
