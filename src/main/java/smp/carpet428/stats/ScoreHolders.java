package smp.carpet428.stats;

import net.minecraft.network.chat.Component;
import net.minecraft.world.scores.ScoreHolder;

public final class ScoreHolders {
    private ScoreHolders() {}

    /** Returns a ScoreHolder whose getDisplayName() is non-null for mods like chronos-carpet-addons. */
    public static ScoreHolder safeScoreHolder(String name) {
        return new ScoreHolder() {
            @Override
            public String getScoreboardName() {
                return name;
            }

            @Override
            public Component getDisplayName() {
                return Component.literal(name);
            }
        };
    }
}
