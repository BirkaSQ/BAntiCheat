package ru.BirkaSQ.checks.type;

import ru.BirkaSQ.utils.anticheat.update.PositionUpdate;

public interface PositionListener {
    void onPositionUpdate(PositionUpdate positionUpdate);
}
