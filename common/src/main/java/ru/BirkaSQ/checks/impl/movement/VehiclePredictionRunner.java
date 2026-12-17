package ru.BirkaSQ.checks.impl.movement;

import ru.BirkaSQ.checks.GrimProcessor;
import ru.BirkaSQ.checks.type.VehicleListener;
import ru.BirkaSQ.player.GrimPlayer;
import ru.BirkaSQ.utils.anticheat.update.PositionUpdate;
import ru.BirkaSQ.utils.anticheat.update.VehiclePositionUpdate;

public class VehiclePredictionRunner extends GrimProcessor implements VehicleListener {
    public VehiclePredictionRunner(GrimPlayer player) {
        super(player);
    }

    @Override
    public void process(final VehiclePositionUpdate vehicleUpdate) {
        // Vehicle onGround = false always
        // We don't do vehicle setbacks because vehicle netcode sucks.
        player.movementCheckRunner.processAndCheckMovementPacket(new PositionUpdate(vehicleUpdate.from(), vehicleUpdate.to(), false, null, null, vehicleUpdate.isTeleport()));
    }
}
