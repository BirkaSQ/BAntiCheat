package ru.BirkaSQ.checks.impl.combat.killaura;

/** Extracts numeric features from confirmed look updates without retaining packets or positions. */
public final class RotationTelemetry {
    private static final int GRID_SAMPLES = 24;
    private static final long SCALE = 1_000_000;
    private final long[] deltas = new long[GRID_SAMPLES];
    private int size;
    private int next;
    private long previousAt;
    private double previousYaw;
    private double previousPitch;
    private double previousSpeed;
    private double previousAcceleration;
    private int steps;
    private boolean started;
    private double grid;

    public Update update(long now, double yaw, double pitch) {
        double seconds = (now - previousAt) / 1e9;
        if (!Double.isFinite(yaw) || !Double.isFinite(pitch) || Math.abs(pitch) > 90) {
            reset();
            return null;
        }
        if (!started || seconds < 0.005 || seconds > 0.25) {
            reset();
            started = true;
            previousAt = now;
            previousYaw = yaw;
            previousPitch = pitch;
            return null;
        }
        double yawDelta = Math.IEEEremainder(yaw - previousYaw, 360);
        double pitchDelta = pitch - previousPitch;
        double speed = Math.hypot(yawDelta, pitchDelta) / seconds;
        double acceleration = (speed - previousSpeed) / seconds;
        double jerk = (acceleration - previousAcceleration) / seconds;

        remember(yawDelta);
        remember(pitchDelta);
        if (steps % 4 == 0) grid = estimateGrid();
        previousAt = now;
        previousYaw = yaw;
        previousPitch = pitch;
        previousSpeed = speed;
        previousAcceleration = acceleration;
        if (++steps < 3) return null;
        return new Update(speed, Math.abs(acceleration), Math.abs(jerk),
                grid > 0 ? Math.hypot(yawDelta, pitchDelta) / grid : -1);
    }

    private void remember(double delta) {
        long scaled = Math.round(Math.abs(delta) * SCALE);
        if (scaled < 200 || scaled > 20 * SCALE) return;
        deltas[next] = scaled;
        next = (next + 1) % GRID_SAMPLES;
        size = Math.min(size + 1, GRID_SAMPLES);
    }

    private double estimateGrid() {
        if (size < 6) return 0;
        // Floating-point angles differ slightly even for the same mouse step.
        // Vote for approximate pairwise divisors and accept only a well-supported grid.
        long best = 0;
        for (int i = 1; i < size; i++) {
            long left = Math.max(deltas[i - 1], deltas[i]);
            long right = Math.min(deltas[i - 1], deltas[i]);
            while (right > 150) {
                long rem = left % right;
                left = right;
                right = Math.min(rem, right - rem);
            }
            if (left < 1_000 || left > SCALE || left <= best) continue;
            int votes = 0;
            for (int j = 0; j < size; j++) {
                long remainder = deltas[j] % left;
                if (Math.min(remainder, left - remainder) <= 150) votes++;
            }
            if (votes * 4 >= size * 3) best = left;
        }
        return best / (double) SCALE;
    }

    public void reset() {
        started = false;
        size = 0;
        next = 0;
        steps = 0;
        previousSpeed = 0;
        grid = 0;
        previousAcceleration = 0;
    }

    public record Update(double speed, double acceleration, double jerk, double normalizedStep) {}

    /** Window averages. Normalized step is absent when the mouse grid could not be estimated. */
    public record Summary(double speed, double acceleration, double jerk, double aimError, double normalizedStep) {}
}
