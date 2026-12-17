package ru.BirkaSQ.predictionengine.movementtick;

import ru.BirkaSQ.player.GrimPlayer;
import ru.BirkaSQ.predictionengine.predictions.PredictionEngineLava;
import ru.BirkaSQ.predictionengine.predictions.PredictionEngineNormal;
import ru.BirkaSQ.predictionengine.predictions.PredictionEngineWater;
import ru.BirkaSQ.predictionengine.predictions.PredictionEngineWaterLegacy;
import ru.BirkaSQ.utils.nmsutil.BlockProperties;
import com.github.retrooper.packetevents.protocol.player.ClientVersion;

public class MovementTickerPlayer extends MovementTicker {
    public MovementTickerPlayer(GrimPlayer player) {
        super(player);
    }

    @Override
    public void doWaterMove(float swimSpeed, boolean isFalling, float swimFriction) {
        if (player.getClientVersion().isNewerThanOrEquals(ClientVersion.V_1_13)) {
            new PredictionEngineWater().guessBestMovement(swimSpeed, player, isFalling, player.gravity, swimFriction);
        } else {
            new PredictionEngineWaterLegacy().guessBestMovement(swimSpeed, player, swimFriction);
        }
    }

    @Override
    public void doLavaMove() {
        new PredictionEngineLava().guessBestMovement(0.02F, player);
    }

    @Override
    public void doNormalMove(float blockFriction) {
        new PredictionEngineNormal().guessBestMovement(BlockProperties.getFrictionInfluencedSpeed(blockFriction, player), player);
    }
}
