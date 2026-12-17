package ru.BirkaSQ.manager;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class SuspectTrackerTest {
    @Test
    void groupsFlagsByUuidAndMovesTheMostRecentlyFlaggedPlayerToTheTop() {
        SuspectTracker tracker = new SuspectTracker();
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        tracker.record(first, "OriginalName", "Reach");
        tracker.record(second, "OtherPlayer", "Timer");
        List<SuspectTracker.Suspect> original = tracker.snapshot();

        tracker.record(first, "NewName", "AutoclickerRate");

        List<SuspectTracker.Suspect> recent = tracker.snapshot();
        assertEquals(List.of(first, second), recent.stream().map(SuspectTracker.Suspect::uuid).toList());
        assertEquals(2, recent.get(0).flags());
        assertEquals("AutoclickerRate", recent.get(0).lastCheck());
        assertEquals("NewName", recent.get(0).name());
        assertEquals("OriginalName", original.get(1).name());
    }

    @Test
    void evictsTheLeastRecentlyFlaggedPlayerWhenCapacityIsReached() {
        SuspectTracker tracker = new SuspectTracker();
        UUID oldest = new UUID(0, 0);
        UUID refreshed = new UUID(0, 1);
        for (int i = 0; i < 500; i++) {
            tracker.record(new UUID(0, i), "Player" + i, "Timer");
        }

        tracker.record(refreshed, "Player1", "Reach");
        UUID newest = new UUID(0, 500);
        tracker.record(newest, "Player500", "Timer");

        List<SuspectTracker.Suspect> recent = tracker.snapshot();
        assertEquals(500, recent.size());
        assertEquals(newest, recent.get(0).uuid());
        assertEquals(refreshed, recent.get(1).uuid());
        assertFalse(recent.stream().anyMatch(suspect -> suspect.uuid().equals(oldest)));
    }
}
