package ru.BirkaSQ.checks.impl.aim;

import org.junit.jupiter.api.Test;
import ru.BirkaSQ.checks.impl.aim.AimAssistEvidence.Direction;
import ru.BirkaSQ.checks.impl.aim.AimAssistEvidence.Report;
import ru.BirkaSQ.checks.impl.aim.AimAssistEvidence.Sample;

import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class AimAssistEvidenceTest {
    private static final long TICK = TimeUnit.MILLISECONDS.toNanos(50);
    private final AimAssistEvidence evidence = new AimAssistEvidence();
    private final Object target = new Object();
    private long time;

    @Test
    void reportsThreeSeparateTrackingEpisodesWithoutAttackInput() {
        assertNull(track());
        assertNull(track());
        Report report = track();
        assertNotNull(report);
        assertEquals("Tracking", report.type());
        assertEquals(3, report.episodes());
    }

    @Test
    void continuousLockCountsOnceEvenAcrossManyWindows() {
        for (int tick = 0; tick < 140; tick++) {
            double yaw = tick * 0.75;
            assertNull(next(target, yaw, yaw, tick * 0.04));
        }
    }

    @Test
    void stationaryTargetAndUnmatchedHeadMovementDoNotReport() {
        for (int episode = 0; episode < 3; episode++) {
            for (int tick = 0; tick < 20; tick++) {
                double yaw = tick * 0.75;
                assertNull(next(target, yaw, yaw, 0));
            }
            evidence.interrupt();
        }
        for (int episode = 0; episode < 3; episode++) {
            for (int tick = 0; tick < 20; tick++) {
                double yaw = tick * 0.75;
                assertNull(next(target, yaw + (tick % 2 == 0 ? 1 : -1), yaw, tick * 0.04));
            }
            evidence.interrupt();
        }
    }

    @Test
    void snapsNeedTheNextThreeLockedTicksAndThreeCompletedEpisodes() {
        assertNull(snap(target));
        assertNull(snap(target));
        assertNull(next(target, 20, 0, 0));
        assertNull(next(target, 0, 0, 0));
        assertNull(next(target, 0, 0, 0));
        assertNull(next(target, 0, 0, 0));
        assertEquals("Snap", next(target, 0, 0, 0).type());
        // Accumulating another three within the cooldown must not report.
        assertNull(snap(target));
        assertNull(snap(target));
        assertNull(snap(target));
    }

    @Test
    void interruptionsAndTargetChangesDiscardIncompleteSnaps() {
        Object other = new Object();
        for (int i = 0; i < 6; i++) {
            assertNull(next(target, 20, 0, 0));
            assertNull(next(target, 0, 0, 0));
            assertNull(next(target, 0, 0, 0));
            if (i % 2 == 0) evidence.interrupt(); // no reliable visible target
            assertNull(next(other, 0, 0, 0));
            assertNull(next(other, 0, 0, 0));
            assertNull(next(other, 0, 0, 0));
        }
        assertNull(snap(target));
    }

    @Test
    void staleEpisodesAndConnectionResetsDoNotContribute() {
        assertNull(snap(target));
        assertNull(snap(target));
        time += TimeUnit.SECONDS.toNanos(31);
        assertNull(snap(target));
        assertNull(snap(target));
        evidence.reset();
        assertNull(snap(target));
    }

    @Test
    void yawWrapDoesNotIntroduceAnArtificialTurn() {
        Direction first = new Direction(179, 0);
        Direction second = new Direction(-179, 0);
        assertEquals(2, first.distanceTo(second), 1e-8);
        Sample before = new Sample(target, first, first, 0, 0, 0);
        Sample after = new Sample(target, second, second, 0, 0, 0);
        assertEquals(0, after.residualSquared(before), 1e-10);
    }

    private Report track() {
        evidence.interrupt();
        for (int tick = 0; tick < 19; tick++) {
            double yaw = tick * 0.75;
            assertNull(next(target, yaw, yaw, tick * 0.04));
        }
        return next(target, 19 * 0.75, 19 * 0.75, 19 * 0.04);
    }

    private Report snap(Object player) {
        assertNull(next(player, 20, 0, 0));
        for (int i = 0; i < 3; i++) assertNull(next(player, 0, 0, 0));
        return next(player, 0, 0, 0);
    }

    private Report next(Object player, double yaw, double bearing, double x) {
        time += TICK;
        return evidence.observe(time, new Sample(player, new Direction(yaw, 0), new Direction(bearing, 0), x, 0, 0));
    }
}
