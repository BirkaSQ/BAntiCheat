package ru.BirkaSQ.checks.impl.combat;

import ru.BirkaSQ.checks.Check;
import ru.BirkaSQ.checks.CheckData;
import ru.BirkaSQ.player.GrimPlayer;

@CheckData(name = "Hitboxes", stableKey = "grim.combat.hitboxes", description = "Tried to hit an entity outside its valid hitbox")
public class Hitboxes extends Check {
    public Hitboxes(GrimPlayer player) {
        super(player);
    }
}
