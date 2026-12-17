package ru.BirkaSQ.utils.latency;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/** Chunk revisions and transaction fences for attacks that need a stable world view. */
public final class CombatWorldChanges {
    private static final long QUIET_PERIOD = TimeUnit.MILLISECONDS.toNanos(150);
    private static final int MAX_CHUNKS = 2048;
    private final Map<Long, Change> changes = new HashMap<>();
    private long revision;
    private long generation;
    private long clearedAt;
    private int inheritedBarrier;
    private int highestBarrier;
    private volatile boolean enabled;

    public boolean isEnabled() {
        return enabled;
    }

    public synchronized void configure(boolean enabled, int ackBarrier, long now) {
        if (this.enabled == enabled) return;
        this.enabled = enabled;
        changes.clear();
        generation++;
        clearedAt = now;
        inheritedBarrier = ackBarrier;
        highestBarrier = ackBarrier;
    }

    public synchronized void worldChanged(int ackBarrier, long now) {
        if (!enabled) return;
        changes.clear();
        generation++;
        clearedAt = now;
        inheritedBarrier = Math.max(highestBarrier, ackBarrier);
        highestBarrier = inheritedBarrier;
    }

    public synchronized void changed(int chunkX, int chunkZ, int ackBarrier, long now) {
        if (!enabled) return;
        long key = ((long) chunkX << 32) | (chunkZ & 0xFFFFFFFFL);
        if (changes.size() >= MAX_CHUNKS && !changes.containsKey(key)) {
            changes.clear();
            generation++;
            clearedAt = now;
            inheritedBarrier = highestBarrier;
        }
        Change previous = changes.get(key);
        int barrier = previous == null ? ackBarrier : Math.max(ackBarrier, previous.ackBarrier);
        highestBarrier = Math.max(highestBarrier, barrier);
        changes.put(key, new Change(++revision, now, barrier));
    }

    public synchronized Stamp stamp(int chunkX, int chunkZ, int acknowledged, long now) {
        if (!enabled || acknowledged < inheritedBarrier || now - clearedAt < QUIET_PERIOD) return null;
        Change change = changes.get(((long) chunkX << 32) | (chunkZ & 0xFFFFFFFFL));
        if (change == null) return new Stamp(generation, 0);
        if (acknowledged < change.ackBarrier || now - change.time < QUIET_PERIOD) return null;
        return new Stamp(generation, change.revision);
    }

    private record Change(long revision, long time, int ackBarrier) {}

    public record Stamp(long generation, long revision) {}
}
