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

    public Sample add(long now, int mask, int ping, double turn, int protocol) {
        if (count != 0 && (now - started > MAX_DURATION || this.protocol != protocol)) clear();
        if (count == 0) {
            started = now;
            this.protocol = protocol;
        }
        masks |= (long) mask << (count * 3);
        pingTotal += Math.max(0, Math.min(10_000, ping));
        turnTotal += turn;
        if (++count < SIZE) return null;
        Sample sample = new Sample(masks, TimeUnit.NANOSECONDS.toMillis(now - started), pingTotal / SIZE,
                turnTotal / SIZE, protocol);
        clear();
        return sample;
    }

    public void clear() {
        count = 0;
        masks = 0;
        pingTotal = 0;
        turnTotal = 0;
    }

    public record Sample(long masks, long durationMs, int averagePing, double averageTurn, int protocol) {
        public int attacksWith(int group) {
            // Each attack occupies three bits. Collapse each group of bits to one distinct attack.
            long selected = masks & (FIRST_BIT_PER_ATTACK * group);
            return Long.bitCount((selected | selected >>> 1 | selected >>> 2) & FIRST_BIT_PER_ATTACK);
        }
    }

    public record Profile(int aim, int hitbox, int switching) {
        public static final Profile DEFAULT = new Profile(1, 1, 1);

        public Profile {
            if (aim < 1 || aim > 4 || hitbox < 1 || hitbox > 4 || switching < 1 || switching > 4) {
                throw new IllegalArgumentException("Invalid KillAura thresholds");
            }
        }

        public int groups(Sample sample) {
            int groups = 0;
            if (sample.attacksWith(AIM) >= aim) groups |= AIM;
            if (sample.attacksWith(HITBOX) >= hitbox) groups |= HITBOX;
            if (sample.attacksWith(SWITCH) >= switching) groups |= SWITCH;
            // Two different attacks have to support the findings, even when one has several reasons.
            return Integer.bitCount(groups) >= 2 && sample.attacksWith(groups) >= 2 ? groups : 0;
        }
    }
}
