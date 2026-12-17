package ru.BirkaSQ.checks.impl.combat;

import ru.BirkaSQ.checks.CheckData;
import ru.BirkaSQ.player.GrimPlayer;

@CheckData(name = "AutoclickerCadence", stableKey = "banticheat.autoclicker.cadence",
        description = "Repeated attacks against players at nearly identical intervals", experimental = true)
public final class AutoclickerCadence extends AttackTimingCheck {
    public AutoclickerCadence(GrimPlayer player) {
        super(player, 32);
    }

    @Override
    protected boolean matches(AttackTimingWindow.Sample sample) {
        return sample.minNanos() >= 75_000_000L && sample.maxNanos() <= 200_000_000L
                && sample.maxNanos() - sample.minNanos() <= 8_000_000L;
    }
}
