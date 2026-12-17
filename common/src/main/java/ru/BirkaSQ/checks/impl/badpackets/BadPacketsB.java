package ru.BirkaSQ.checks.impl.badpackets;

import ru.BirkaSQ.checks.Check;
import ru.BirkaSQ.checks.CheckData;
import ru.BirkaSQ.player.GrimPlayer;

@CheckData(name = "BadPacketsB", stableKey = "grim.badpackets.ignored_rotation", description = "Ignored set rotation packet")
public class BadPacketsB extends Check {
    public BadPacketsB(final GrimPlayer player) {
        super(player);
    }
}
