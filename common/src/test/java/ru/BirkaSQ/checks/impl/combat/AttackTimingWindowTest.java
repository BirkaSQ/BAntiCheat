package ru.BirkaSQ.checks.impl.combat;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class AttackTimingWindowTest {
    private static final long MILLIS = 1_000_000L;

    @Test
    void reportsOnlyAfterTwoMatchingWindowsAndThenStartsOver() {
        AttackTimingWindow timing = new AttackTimingWindow(2);
        for (int time = 0; time <= 300; time += 100) {
            assertNull(timing.record(time * MILLIS, sample -> true));
        }

        AttackTimingWindow.Sample report = timing.record(400 * MILLIS, sample -> true);
        assertNotNull(report);
        assertEquals(10.0, report.attacksPerSecond());
        assertEquals(100 * MILLIS, report.minNanos());
        assertEquals(100 * MILLIS, report.maxNanos());
        assertNull(timing.record(500 * MILLIS, sample -> true));
        assertNull(timing.record(600 * MILLIS, sample -> true));
    }

    @Test
    void breaksTheStreakWhenAWindowDoesNotMatch() {
        AttackTimingWindow timing = new AttackTimingWindow(1);
        assertNull(timing.record(0, sample -> true));
        assertNull(timing.record(100 * MILLIS, sample -> true));
        assertNull(timing.record(250 * MILLIS, sample -> false));
        assertNull(timing.record(350 * MILLIS, sample -> true));
        assertNotNull(timing.record(450 * MILLIS, sample -> true));
    }

    @Test
    void dropsSamplesAfterAnIdleGapOrAnExplicitReset() {
        AttackTimingWindow timing = new AttackTimingWindow(1);
        assertNull(timing.record(0, sample -> true));
        assertNull(timing.record(100 * MILLIS, sample -> true));
        assertNull(timing.record(800 * MILLIS, sample -> true));
        assertNull(timing.record(900 * MILLIS, sample -> true));

        timing.reset();
        assertNull(timing.record(1_000 * MILLIS, sample -> true));
        assertNull(timing.record(1_100 * MILLIS, sample -> true));
        assertNotNull(timing.record(1_200 * MILLIS, sample -> true));
    }
}
