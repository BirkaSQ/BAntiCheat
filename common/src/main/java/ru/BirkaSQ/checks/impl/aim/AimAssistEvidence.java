package ru.BirkaSQ.checks.impl.aim;

import java.util.ArrayDeque;
import java.util.concurrent.TimeUnit;

/** Counts completed episodes across consecutive, reliable client ticks. */
final class AimAssistEvidence {
    private static final int WINDOW = 20;
    private static final double LOCK_ANGLE = 2;
    private static final long EVIDENCE_LIFETIME = TimeUnit.SECONDS.toNanos(30);
    private final ArrayDeque<Long> trackingEpisodes = new ArrayDeque<>(3);
    private final ArrayDeque<Long> snapEpisodes = new ArrayDeque<>(3);

    private Sample previous;
    private int ticks;
    private int lockedTicks;
    private int outsideLock;
    private int snapTicks;
    private double angularTravel;
    private double worldTravel;
    private double squaredResidual;
    private boolean trackingLatched;
    private boolean reported;
    private long lastReport;

    Report observe(long now, Sample current) {
        if (previous != null && previous.target() != current.target()) interrupt();
        double error = current.look().distanceTo(current.bearing());
        boolean locked = error <= LOCK_ANGLE;
        if (locked) {
            outsideLock = 0;
        } else if (++outsideLock == 3 && trackingLatched) {
            trackingLatched = false;
            clearWindow();
        }

        boolean snap = false;
        if (!locked) {
            snapTicks = 0;
        } else if (snapTicks > 0) {
            snap = --snapTicks == 0;
        } else if (previous != null && previous.look().distanceTo(previous.bearing()) >= 15
                && previous.bearing().distanceTo(current.bearing()) <= 3
                && previous.look().distanceTo(current.look()) >= 13) {
            snapTicks = 3;
        }

        boolean tracking = false;
        if (locked) lockedTicks++;
        if (ticks > 0 && previous != null) {
            angularTravel += previous.bearing().distanceTo(current.bearing());
            worldTravel += Math.hypot(Math.hypot(current.x() - previous.x(), current.z() - previous.z()),
                    current.y() - previous.y());
            squaredResidual += current.residualSquared(previous);
        }
        if (++ticks == WINDOW) {
            tracking = !trackingLatched && locked && lockedTicks >= 18 && angularTravel >= 10 && worldTravel >= 0.35
                    && Math.sqrt(squaredResidual / (WINDOW - 1)) <= 0.35;
            if (tracking) trackingLatched = true;
            clearWindow();
        }
        previous = current;

        if (tracking) remember(trackingEpisodes, now);
        if (snap) remember(snapEpisodes, now);
        if ((!tracking && !snap) || (reported && now - lastReport < EVIDENCE_LIFETIME)) return null;

        if (tracking && trackingEpisodes.size() == 3) {
            return report("Tracking", trackingEpisodes, now);
        }
        if (snap && snapEpisodes.size() == 3) {
            return report("Snap", snapEpisodes, now);
        }
        return null;
    }

    private Report report(String type, ArrayDeque<Long> episodes, long now) {
        long millis = TimeUnit.NANOSECONDS.toMillis(now - episodes.getFirst());
        lastReport = now;
        reported = true;
        trackingEpisodes.clear();
        snapEpisodes.clear();
        return new Report(type, 3, millis);
    }

    private static void remember(ArrayDeque<Long> episodes, long now) {
        while (!episodes.isEmpty() && now - episodes.getFirst() > EVIDENCE_LIFETIME) episodes.removeFirst();
        if (episodes.size() == 3) episodes.removeFirst();
        episodes.addLast(now);
    }

    void interrupt() {
        previous = null;
        trackingLatched = false;
        outsideLock = 0;
        snapTicks = 0;
        clearWindow();
    }

    void reset() {
        interrupt();
        trackingEpisodes.clear();
        snapEpisodes.clear();
    }

    private void clearWindow() {
        ticks = 0;
        lockedTicks = 0;
        angularTravel = 0;
        worldTravel = 0;
        squaredResidual = 0;
    }

    record Report(String type, int episodes, long durationMs) {}

    record Sample(Object target, Direction look, Direction bearing, double x, double y, double z) {
        double residualSquared(Sample previous) {
            double yaw = wrapped(wrapped(look.yaw - previous.look.yaw) - wrapped(bearing.yaw - previous.bearing.yaw))
                    * Math.cos(Math.toRadians((bearing.pitch + previous.bearing.pitch) * 0.5));
            double pitch = (look.pitch - previous.look.pitch) - (bearing.pitch - previous.bearing.pitch);
            return yaw * yaw + pitch * pitch;
        }
    }

    record Direction(double yaw, double pitch) {
        static Direction toward(double x, double y, double z) {
            return new Direction(Math.toDegrees(Math.atan2(-x, z)),
                    Math.toDegrees(-Math.atan2(y, Math.hypot(x, z))));
        }

        double distanceTo(Direction other) {
            double first = Math.toRadians(pitch);
            double second = Math.toRadians(other.pitch);
            double cosine = Math.cos(first) * Math.cos(second) * Math.cos(Math.toRadians(wrapped(other.yaw - yaw)))
                    + Math.sin(first) * Math.sin(second);
            return Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, cosine))));
        }
    }

    private static double wrapped(double degrees) {
        return Math.IEEEremainder(degrees, 360);
    }
}
