package smp.carpet428.mixin;

import com.google.common.collect.Lists;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.minecraft.network.packet.Packet;
import net.minecraft.network.packet.s2c.play.ScoreboardDisplayS2CPacket;
import net.minecraft.network.packet.s2c.play.ScoreboardObjectiveUpdateS2CPacket;
import net.minecraft.network.packet.s2c.play.ScoreboardScoreUpdateS2CPacket;
import net.minecraft.scoreboard.ScoreHolder;
import net.minecraft.scoreboard.ScoreboardDisplaySlot;
import net.minecraft.scoreboard.ScoreboardEntry;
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
import smp.carpet428.stats.ScoreboardConfigStore;
import smp.carpet428.stats.ScoreboardConfigStore.ObjectiveConfig;

@Mixin(value = ServerScoreboard.class, priority = 900)
public abstract class ServerScoreboardMixin {
    @Shadow
    @Final
    private MinecraftServer server;

    @Shadow
    @Final
    private Set<ScoreboardObjective> syncableObjectives;

    @Unique
    private boolean carpet428$isSidebarObjective(ScoreboardObjective objective) {
        return objective != null
            && ((ServerScoreboard) (Object) this).getObjectiveForSlot(ScoreboardDisplaySlot.SIDEBAR) == objective;
    }

    @Inject(method = "createChangePackets", at = @At("HEAD"), cancellable = true)
    private void carpet428$filterSidebarChangePackets(
        ScoreboardObjective objective,
        CallbackInfoReturnable<List<Packet<?>>> cir
    ) {
        if (!carpet428$isSidebarObjective(objective)) {
            return;
        }
        ServerScoreboard self = (ServerScoreboard) (Object) this;
        String objName = objective.getName();
        ObjectiveConfig cfg = ScoreboardConfigStore.getOrDefault(objName);
        List<Packet<?>> packets = Lists.newArrayList();
        packets.add(new ScoreboardObjectiveUpdateS2CPacket(objective, ScoreboardObjectiveUpdateS2CPacket.ADD_MODE));
        if (cfg.totalEnabled) {
            packets.add(ScoreboardConfigStore.createSidebarTotalPacket(self, objective));
        }
        for (ScoreboardDisplaySlot slot : ScoreboardDisplaySlot.values()) {
            if (self.getObjectiveForSlot(slot) == objective) {
                packets.add(new ScoreboardDisplayS2CPacket(slot, objective));
            }
        }
        for (ScoreboardEntry entry : self.getScoreboardEntries(objective)) {
            if (ScoreboardConfigStore.isOwnerIncluded(cfg, entry.owner())) {
                packets.add(new ScoreboardScoreUpdateS2CPacket(
                    entry.owner(),
                    objName,
                    entry.value(),
                    Optional.ofNullable(entry.display()),
                    Optional.ofNullable(entry.numberFormatOverride())
                ));
            }
        }
        cir.setReturnValue(packets);
    }

    @Redirect(
        method = "updateScore",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/server/PlayerManager;sendToAll(Lnet/minecraft/network/packet/Packet;)V"
        )
    )
    private void carpet428$filterSidebarScoreUpdate(
        PlayerManager playerManager,
        Packet<?> packet,
        ScoreHolder scoreHolder,
        ScoreboardObjective objective,
        ScoreboardScore score
    ) {
        if (carpet428$isSidebarObjective(objective)
            && !ScoreboardConfigStore.isOwnerIncluded(objective.getName(), scoreHolder.getNameForScoreboard())) {
            return;
        }
        playerManager.sendToAll(packet);
    }

    @Inject(method = "updateScore", at = @At("TAIL"))
    private void carpet428$updateSidebarTotalOnScore(
        ScoreHolder scoreHolder,
        ScoreboardObjective objective,
        ScoreboardScore score,
        CallbackInfo ci
    ) {
        if (carpet428$isSidebarObjective(objective)
            && syncableObjectives.contains(objective)
            && ScoreboardConfigStore.getOrDefault(objective.getName()).totalEnabled) {
            ScoreboardConfigStore.markSidebarTotalDirty();
        }
    }

    @Inject(method = "onScoreRemoved", at = @At("TAIL"))
    private void carpet428$updateSidebarTotalOnRemove(
        ScoreHolder scoreHolder,
        ScoreboardObjective objective,
        CallbackInfo ci
    ) {
        if (carpet428$isSidebarObjective(objective)
            && syncableObjectives.contains(objective)
            && ScoreboardConfigStore.getOrDefault(objective.getName()).totalEnabled) {
            ScoreboardConfigStore.markSidebarTotalDirty();
        }
    }

    @Inject(method = "setObjectiveSlot", at = @At("TAIL"))
    private void carpet428$resyncMultiSlotSidebar(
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
