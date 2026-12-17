package ru.BirkaSQ.predictionengine.blockeffects;

import ru.BirkaSQ.player.GrimPlayer;
import ru.BirkaSQ.utils.math.Vector3dm;

import java.util.List;

public interface BlockEffectsResolver {

    void applyEffectsFromBlocks(GrimPlayer player, Vector3dm clientVelocity, boolean onlyApplyVelocity, List<GrimPlayer.Movement> movements);

}
