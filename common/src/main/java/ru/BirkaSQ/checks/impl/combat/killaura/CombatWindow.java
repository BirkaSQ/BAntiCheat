package ru.BirkaSQ.checks.impl.combat.killaura;

import java.util.concurrent.TimeUnit;

/** Non-overlapping windows of accepted PvP attack observations. */
public final class CombatWindow {
    public static final int AIM = 1;
    public static final int HITBOX = 2;
    public static final int SWITCH = 4;
    public static final int SIZE = 16;
    private static final long FIRST_BIT_PER_ATTACK = 0x249249249249L;
    public static final long MAX_DURATION = TimeUnit.SECONDS.toNanos(20);

    private int count;
    private long started;
    private long masks;
    private int pingTotal;
    private double turnTotal;
    private int protocol;
    private double speedTotal, accelerationTotal, jerkTotal, aimErrorTotal, normalizedTotal;
    private int motionCount, normalizedCount;

    public Sample add(long now, int mask, int ping, double turn, int protocol) {
        return add(now, mask, ping, turn, protocol, null, Double.NaN);
    }

    public Sample add(long now, int mask, int ping, double turn, int protocol,
                      RotationTelemetry.Update motion, double aimError) {
        if (count != 0 && (now - started > MAX_DURATION || this.protocol != protocol)) clear();
        if (count == 0) {
            started = now;
            this.protocol = protocol;
        }
        masks |= (long) mask << (count * 3);
        pingTotal += Math.max(0, Math.min(10_000, ping));
        turnTotal += turn;
        if (motion != null && Double.isFinite(aimError)) {
            motionCount++;
            speedTotal += motion.speed();
            accelerationTotal += motion.acceleration();
            jerkTotal += motion.jerk();
            aimErrorTotal += aimError;
            if (motion.normalizedStep() >= 0) {
                normalizedTotal += motion.normalizedStep();
                normalizedCount++;
            }
        }
        if (++count < SIZE) return null;
        RotationTelemetry.Summary summary = motionCount == SIZE
                ? new RotationTelemetry.Summary(speedTotal / SIZE, accelerationTotal / SIZE, jerkTotal / SIZE,
                aimErrorTotal / SIZE, normalizedCount == SIZE ? normalizedTotal / SIZE : -1)
                : null;
        Sample sample = new Sample(masks, TimeUnit.NANOSECONDS.toMillis(now - started), pingTotal / SIZE,
                turnTotal / SIZE, protocol, summary);
        clear();
        return sample;
    }

    public void clear() {
        count = 0;
        masks = 0;
        pingTotal = 0;
        turnTotal = 0;
        motionCount = 0;
        normalizedCount = 0;
        speedTotal = accelerationTotal = jerkTotal = aimErrorTotal = normalizedTotal = 0;
    }

    public record Sample(long masks, long durationMs, int averagePing, double averageTurn, int protocol,
                         RotationTelemetry.Summary motion) {
        public Sample(long masks, long durationMs, int averagePing, double averageTurn, int protocol) {
            this(masks, durationMs, averagePing, averageTurn, protocol, null);
        }

        public int attacksWith(int group) {
            // Each attack occupies three bits. Collapse each group of bits to one distinct attack.
            long selected = masks & (FIRST_BIT_PER_ATTACK * group);
            return Long.bitCount((selected | selected >>> 1 | selected >>> 2) & FIRST_BIT_PER_ATTACK);
        }
    }

    public enum Feature {
        SPEED, ACCELERATION, JERK, AIM_ERROR;

        double value(RotationTelemetry.Summary summary) {
            return switch (this) {
                case SPEED -> summary.speed();
                case ACCELERATION -> summary.acceleration();
                case JERK -> summary.jerk();
                case AIM_ERROR -> summary.aimError();
            };
        }
    }

    public record MotionGate(Feature feature, boolean above, double threshold) {
        public MotionGate {
            if (feature == null || !Double.isFinite(threshold) || threshold < 0) {
                throw new IllegalArgumentException("Invalid rotation threshold");
            }
        }

        boolean accepts(RotationTelemetry.Summary summary) {
            if (summary == null) return true; // Keep rule-based coverage when telemetry is unavailable.
            double value = feature.value(summary);
            return above ? value >= threshold : value <= threshold;
        }
    }

    public record Profile(int aim, int hitbox, int switching, MotionGate motionGate) {
        public static final Profile DEFAULT = new Profile(1, 1, 1);

        public Profile(int aim, int hitbox, int switching) {
            this(aim, hitbox, switching, null);
        }

        public Profile {
            if (aim < 1 || aim > 4 || hitbox < 1 || hitbox > 4 || switching < 1 || switching > 4) {
                throw new IllegalArgumentException("Invalid KillAura thresholds");
            }
        }

        public int groups(Sample sample) {
            if (motionGate != null && !motionGate.accepts(sample.motion())) return 0;
            int groups = 0;
            if (sample.attacksWith(AIM) >= aim) groups |= AIM;
            if (sample.attacksWith(HITBOX) >= hitbox) groups |= HITBOX;
            if (sample.attacksWith(SWITCH) >= switching) groups |= SWITCH;
            // Two different attacks have to support the findings, even when one has several reasons.
            return Integer.bitCount(groups) >= 2 && sample.attacksWith(groups) >= 2 ? groups : 0;
        }
    }
}
