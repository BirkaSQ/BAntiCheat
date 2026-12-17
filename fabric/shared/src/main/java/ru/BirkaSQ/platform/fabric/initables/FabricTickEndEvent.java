package ru.BirkaSQ.platform.fabric.initables;

import ru.BirkaSQ.GrimAPI;
import ru.BirkaSQ.manager.init.start.AbstractTickEndEvent;
import ru.BirkaSQ.platform.fabric.FabricServerEvents;
import ru.BirkaSQ.player.GrimPlayer;

public class FabricTickEndEvent extends AbstractTickEndEvent {

    @Override
    public void start() {
        if (!super.shouldInjectEndTick()) {
            return;
        }

        FabricServerEvents.onEndTick(server -> tickAllPlayers());
    }

    private void tickAllPlayers() {
        for (GrimPlayer player : GrimAPI.INSTANCE.getPlayerDataManager().getEntries()) {
            if (player.disableGrim) continue;
            super.onEndOfTick(player, true);
        }
    }
}
