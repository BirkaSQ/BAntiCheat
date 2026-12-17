package ru.BirkaSQ.checks.impl.combat;

import org.junit.jupiter.api.Test;
import ru.BirkaSQ.utils.latency.CombatWorldChanges;

import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class CombatGeometryTest {
    @Test
    void separatesOutOfRangeFromMissingTheBox() {
        assertEquals(CombatGeometry.Outcome.REACH, CombatGeometry.classify(4, Double.POSITIVE_INFINITY, 3, 3));
        assertEquals(CombatGeometry.Outcome.REACH, CombatGeometry.classify(2.8, 3.2, 3, 3));
        assertEquals(CombatGeometry.Outcome.HITBOX, CombatGeometry.classify(2.8, Double.POSITIVE_INFINITY, 3, 3));
        assertEquals(CombatGeometry.Outcome.OPEN, CombatGeometry.classify(2.8, 3, 3, 3));
        assertEquals(CombatGeometry.Outcome.UNKNOWN, CombatGeometry.classify(2.8, Double.POSITIVE_INFINITY, 3, 0));
        assertEquals(CombatGeometry.Outcome.UNKNOWN, CombatGeometry.classify(Double.NaN, 2, 3, 2));
    }

    @Test
    void wallPathsAndHitClassificationShareTheReachBoundary() {
        double reach = 3;
        double marginalHit = reach + CombatGeometry.EPSILON * 0.5;
        double outOfRange = reach + CombatGeometry.EPSILON * 2;
        assertTrue(CombatGeometry.isInReach(marginalHit, reach));
        assertEquals(CombatGeometry.Outcome.OPEN, CombatGeometry.classify(2.8, marginalHit, reach, 1));
        assertFalse(CombatGeometry.isInReach(outOfRange, reach));
        assertEquals(CombatGeometry.Outcome.REACH, CombatGeometry.classify(2.8, outOfRange, reach, 1));
        assertFalse(CombatGeometry.isInReach(Double.POSITIVE_INFINITY, reach));
    }

    @Test
    void aFullFaceMustContainEveryProjectedCornerBeforeTheTarget() {
        double[] eye = {0, 0.5, 0.5};
        double[] targetMin = {2, 0.25, 0.25};
        double[] targetMax = {2.5, 0.75, 0.75};
        assertTrue(CombatGeometry.covers(eye, targetMin, targetMax, 0, 1,
                new double[]{1, 0, 0}, new double[]{1, 1, 1}));
        assertFalse(CombatGeometry.covers(eye, targetMin, targetMax, 0, 1,
                new double[]{1, 0, 0}, new double[]{1, 0.5, 1}), "partial block leaves a gap");
        assertFalse(CombatGeometry.covers(eye, targetMin, targetMax, 0, 3,
                new double[]{3, 0, 0}, new double[]{3, 1, 1}), "obstacle is behind the target");
        assertFalse(CombatGeometry.covers(new double[]{0, 0.5, -0.5}, targetMin, targetMax, 0, 1,
                new double[]{1, 0, 0}, new double[]{1, 1, 1}), "one possible eye position sees around the wall");
    }

    @Test
    void snapshotsRequireAcknowledgementAndStabilityAndDetectFurtherChanges() {
        CombatWorldChanges changes = new CombatWorldChanges();
        changes.configure(true, 2, 0);
        long now = TimeUnit.MILLISECONDS.toNanos(200);
        assertNull(changes.stamp(0, 0, 1, now));
        var original = changes.stamp(0, 0, 2, now);
        assertNotNull(original);
        changes.changed(0, 0, 3, now);
        assertNull(changes.stamp(0, 0, 2, now + now));
        assertNull(changes.stamp(0, 0, 3, now));
        assertNotEquals(original, changes.stamp(0, 0, 3, now + now));
        assertEquals(original, changes.stamp(0, 1, 3, now + now));
        changes.configure(false, 3, now + now);
        assertNull(changes.stamp(0, 0, 3, now + now));
    }
}
