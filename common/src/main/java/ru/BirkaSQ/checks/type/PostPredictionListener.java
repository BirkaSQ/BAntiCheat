package ru.BirkaSQ.checks.type;

import ru.BirkaSQ.utils.anticheat.update.PredictionComplete;

public interface PostPredictionListener {
    void onPredictionComplete(PredictionComplete predictionComplete);
}
