package ru.BirkaSQ.checks.impl.combat;

import ru.BirkaSQ.checks.CheckData;
import ru.BirkaSQ.player.GrimPlayer;

@CheckData(name = "AutoclickerRate", stableKey = "banticheat.autoclicker.rate",
        description = "Sustained high rate of attacks against players", experimental = true)
public final class AutoclickerRate extends AttackTimingCheck {
    public AutoclickerRate(GrimPlayer player) {
        super(player, 32);
    }

    @Override
    protected boolean matches(AttackTimingWindow.Sample sample) {
        return sample.attacksPerSecond() > 22;
    }
}
