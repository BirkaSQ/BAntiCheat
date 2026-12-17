package ru.BirkaSQ.manager;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;

/** Recent accepted check flags, grouped by the player's UUID. */
public final class SuspectTracker {
    private static final int MAX_PLAYERS = 500;
    private final LinkedHashMap<UUID, Suspect> suspects = new LinkedHashMap<>();

    public synchronized void record(UUID uuid, String name, String check) {
        Suspect previous = suspects.remove(uuid);
        long count = previous == null ? 1 : previous.flags() + 1;
        suspects.put(uuid, new Suspect(uuid, name, count, check, Instant.now()));
        if (suspects.size() > MAX_PLAYERS) {
            var oldest = suspects.keySet().iterator();
            oldest.next();
            oldest.remove();
        }
    }

    public synchronized List<Suspect> snapshot() {
        List<Suspect> recent = new ArrayList<>(suspects.values());
        Collections.reverse(recent);
        return recent;
    }

    public record Suspect(UUID uuid, String name, long flags, String lastCheck, Instant lastFlag) {}
}
