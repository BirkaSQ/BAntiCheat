package ru.BirkaSQ.platform.fabric.initables;

import ru.BirkaSQ.GrimAPI;
import ru.BirkaSQ.manager.init.start.StartableInitable;
import ru.BirkaSQ.manager.init.stop.StoppableInitable;
import ru.BirkaSQ.platform.fabric.utils.metrics.MetricsFabric;
import ru.BirkaSQ.utils.anticheat.Constants;

public class FabricBStats implements StartableInitable, StoppableInitable {

    private MetricsFabric metricsFabric;

    @Override
    public void start() {
        try {
            metricsFabric = new MetricsFabric(GrimAPI.INSTANCE.getGrimPlugin(), Constants.BSTATS_PLUGIN_ID);
        } catch (Exception ignored) {}
    }

    @Override
    public void stop() {
        if (metricsFabric != null)
            metricsFabric.shutdown();
    }
}
