package ru.BirkaSQ.checks.type;

import ru.BirkaSQ.utils.anticheat.update.VehiclePositionUpdate;

public interface VehicleListener {
    void process(final VehiclePositionUpdate vehicleUpdate);
}
