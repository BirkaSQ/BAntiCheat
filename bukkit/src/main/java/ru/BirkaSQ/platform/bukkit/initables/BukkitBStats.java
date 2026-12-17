package ru.BirkaSQ.platform.bukkit.initables;

import ru.BirkaSQ.manager.init.start.StartableInitable;
import ru.BirkaSQ.platform.bukkit.GrimACBukkitLoaderPlugin;
import ru.BirkaSQ.utils.anticheat.Constants;
import io.github.retrooper.packetevents.bstats.bukkit.Metrics;

public class BukkitBStats implements StartableInitable {
    @Override
    public void start() {
        try {
            new Metrics(GrimACBukkitLoaderPlugin.LOADER, Constants.BSTATS_PLUGIN_ID);
        } catch (Exception ignored) {}
    }
}
