package ru.BirkaSQ.manager.tick.impl;

import ru.BirkaSQ.GrimAPI;
import ru.BirkaSQ.manager.tick.Tickable;
import ru.BirkaSQ.player.GrimPlayer;

public class ClearRecentlyUpdatedBlocks implements Tickable {

    private static final int maxTickAge = 2;

    @Override
    public void tick() {
        for (GrimPlayer player : GrimAPI.INSTANCE.getPlayerDataManager().getEntries()) {
            player.blockHistory.cleanup(GrimAPI.INSTANCE.getTickManager().currentTick - maxTickAge);
        }
    }
}
