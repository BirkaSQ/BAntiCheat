package ru.BirkaSQ.manager;

import ru.BirkaSQ.checks.GrimProcessor;
import ru.BirkaSQ.checks.type.PostPredictionListener;
import ru.BirkaSQ.player.GrimPlayer;
import ru.BirkaSQ.utils.anticheat.update.PredictionComplete;
import ru.BirkaSQ.utils.data.LastInstance;

import java.util.ArrayList;
import java.util.List;

public class LastInstanceManager extends GrimProcessor implements PostPredictionListener {
    private final List<LastInstance> instances = new ArrayList<>();

    public LastInstanceManager(GrimPlayer player) {
        super(player);
    }

    public void addInstance(LastInstance instance) {
        instances.add(instance);
    }

    @Override
    public void onPredictionComplete(final PredictionComplete predictionComplete) {
        for (LastInstance instance : instances) {
            instance.tick();
        }
    }
}
