package ru.BirkaSQ.manager.tick.impl;

import ru.BirkaSQ.GrimAPI;
import ru.BirkaSQ.manager.config.BaseConfigManager;
import ru.BirkaSQ.manager.tick.Tickable;
import ru.BirkaSQ.player.GrimPlayer;

public class TickPermissions implements Tickable {

    @Override
    public void tick() {
        BaseConfigManager config = GrimAPI.INSTANCE.getConfigManager();
        int interval = config.getUpdatePermissionTicks();
        if (interval <= 0 || GrimAPI.INSTANCE.getTickManager().currentTick % interval != 0) return;

        for (GrimPlayer player : GrimAPI.INSTANCE.getPlayerDataManager().getEntries()) {
            player.updatePermissions();
        }
    }
}
