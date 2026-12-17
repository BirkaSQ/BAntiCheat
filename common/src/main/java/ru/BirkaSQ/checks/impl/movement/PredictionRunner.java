package ru.BirkaSQ.checks.impl.movement;

import ru.BirkaSQ.checks.GrimProcessor;
import ru.BirkaSQ.checks.type.PositionListener;
import ru.BirkaSQ.player.GrimPlayer;
import ru.BirkaSQ.utils.anticheat.update.PositionUpdate;

public class PredictionRunner extends GrimProcessor implements PositionListener {

    public PredictionRunner(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPositionUpdate(final PositionUpdate positionUpdate) {
        if (!player.inVehicle()) {
            player.movementCheckRunner.processAndCheckMovementPacket(positionUpdate);
        }
    }
}
