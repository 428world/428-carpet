package smp.carpet428.mixin;

import com.google.common.collect.Lists;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundSetDisplayObjectivePacket;
import net.minecraft.network.protocol.game.ClientboundSetObjectivePacket;
import net.minecraft.network.protocol.game.ClientboundSetScorePacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.ServerScoreboard;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerScoreEntry;
import net.minecraft.world.scores.Score;
import net.minecraft.world.scores.ScoreHolder;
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
    private Set<Objective> trackedObjectives;

    @Unique
    private boolean carpet428$isSidebarObjective(Objective objective) {
        return objective != null
            && ((ServerScoreboard) (Object) this).getDisplayObjective(DisplaySlot.SIDEBAR) == objective;
    }

    @Inject(method = "getStartTrackingPackets", at = @At("HEAD"), cancellable = true)
    private void carpet428$filterSidebarChangePackets(
        Objective objective,
        CallbackInfoReturnable<List<Packet<?>>> cir
    ) {
        if (!carpet428$isSidebarObjective(objective)) {
            return;
        }
        ServerScoreboard self = (ServerScoreboard) (Object) this;
        String objName = objective.getName();
        ObjectiveConfig cfg = ScoreboardConfigStore.getOrDefault(objName);
        List<Packet<?>> packets = Lists.newArrayList();
        packets.add(new ClientboundSetObjectivePacket(objective, ClientboundSetObjectivePacket.METHOD_ADD));
        if (cfg.totalEnabled) {
            packets.add(ScoreboardConfigStore.createSidebarTotalPacket(self, objective));
        }
        for (DisplaySlot slot : DisplaySlot.values()) {
            if (self.getDisplayObjective(slot) == objective) {
                packets.add(new ClientboundSetDisplayObjectivePacket(slot, objective));
            }
        }
        for (PlayerScoreEntry entry : self.listPlayerScores(objective)) {
            if (ScoreboardConfigStore.isOwnerIncluded(cfg, entry.owner())) {
                packets.add(new ClientboundSetScorePacket(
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
        method = "onScoreChanged",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/server/players/PlayerList;broadcastAll(Lnet/minecraft/network/protocol/Packet;)V"
        )
    )
    private void carpet428$filterSidebarScoreUpdate(
        PlayerList playerManager,
        Packet<?> packet,
        ScoreHolder scoreHolder,
        Objective objective,
        Score score
    ) {
        if (carpet428$isSidebarObjective(objective)
            && !ScoreboardConfigStore.isOwnerIncluded(objective.getName(), scoreHolder.getScoreboardName())) {
            return;
        }
        playerManager.broadcastAll(packet);
    }

    @Inject(method = "onScoreChanged", at = @At("TAIL"))
    private void carpet428$updateSidebarTotalOnScore(
        ScoreHolder scoreHolder,
        Objective objective,
        Score score,
        CallbackInfo ci
    ) {
        if (carpet428$isSidebarObjective(objective)
            && trackedObjectives.contains(objective)
            && ScoreboardConfigStore.getOrDefault(objective.getName()).totalEnabled) {
            ScoreboardConfigStore.markSidebarTotalDirty();
        }
    }

    @Inject(method = "onPlayerScoreRemoved", at = @At("TAIL"))
    private void carpet428$updateSidebarTotalOnRemove(
        ScoreHolder scoreHolder,
        Objective objective,
        CallbackInfo ci
    ) {
        if (carpet428$isSidebarObjective(objective)
            && trackedObjectives.contains(objective)
            && ScoreboardConfigStore.getOrDefault(objective.getName()).totalEnabled) {
            ScoreboardConfigStore.markSidebarTotalDirty();
        }
    }

    @Inject(method = "setDisplayObjective", at = @At("TAIL"))
    private void carpet428$resyncMultiSlotSidebar(
        DisplaySlot slot,
        Objective objective,
        CallbackInfo ci
    ) {
        if (slot == DisplaySlot.SIDEBAR
            && objective != null
            && trackedObjectives.contains(objective)
            && ((ServerScoreboard) (Object) this).getObjectiveDisplaySlotCount(objective) > 1) {
            ScoreboardConfigStore.resyncSidebarObjective(server, objective);
        }
    }
}
