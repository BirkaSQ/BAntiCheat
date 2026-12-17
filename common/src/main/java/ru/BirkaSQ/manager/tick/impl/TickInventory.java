package ru.BirkaSQ.manager.tick.impl;

import ru.BirkaSQ.GrimAPI;
import ru.BirkaSQ.manager.tick.Tickable;
import ru.BirkaSQ.player.GrimPlayer;

public class TickInventory implements Tickable {
    @Override
    public void tick() {
        for (GrimPlayer player : GrimAPI.INSTANCE.getPlayerDataManager().getEntries()) {
            player.inventory.inventory.getInventoryStorage().tickWithBukkit();
        }
    }
}
