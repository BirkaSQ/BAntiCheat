package ru.BirkaSQ.checks.impl.combat;

import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;

final class AttackTimingWindow {
    private static final long MAX_GAP = TimeUnit.MILLISECONDS.toNanos(500);

    private final int windowSize;
    private boolean hasPrevious;
    private long previous;
    private int count;
    private long total;
    private long min = Long.MAX_VALUE;
    private long max;
    private boolean previousWindowMatched;

    AttackTimingWindow(int windowSize) {
        this.windowSize = windowSize;
    }

    Sample record(long now, Predicate<Sample> matches) {
        long interval = now - previous;
        if (!hasPrevious || interval <= 0 || interval > MAX_GAP) {
            reset();
            previous = now;
            hasPrevious = true;
            return null;
        }

        previous = now;
        total += interval;
        min = Math.min(min, interval);
        max = Math.max(max, interval);
        if (++count < windowSize) return null;

        Sample sample = new Sample(count, total, min, max);
        clearWindow();
        boolean matched = matches.test(sample);
        boolean report = matched && previousWindowMatched;
        previousWindowMatched = matched && !report;
        return report ? sample : null;
    }

    void reset() {
        if (!hasPrevious) return;
        hasPrevious = false;
        previousWindowMatched = false;
        clearWindow();
    }

    private void clearWindow() {
        count = 0;
        total = 0;
        min = Long.MAX_VALUE;
        max = 0;
    }

    record Sample(int intervals, long totalNanos, long minNanos, long maxNanos) {
        double attacksPerSecond() {
            return intervals * 1_000_000_000.0 / totalNanos;
        }
    }
}
