package ru.BirkaSQ.checks.impl.combat;

import ru.BirkaSQ.checks.Check;
import ru.BirkaSQ.checks.CheckData;
import ru.BirkaSQ.player.GrimPlayer;

@CheckData(name = "InvalidInteractTarget", stableKey = "grim.badpackets.invalid_entity_target", description = "Interacted with non-existent entity", experimental = true)
public class InvalidInteractTarget extends Check {
    public InvalidInteractTarget(GrimPlayer player) {
        super(player);
    }
}
