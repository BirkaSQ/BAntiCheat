package ru.BirkaSQ.checks.impl.combat.killaura;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ru.BirkaSQ.checks.impl.combat.killaura.CombatCalibration.Capture;
import ru.BirkaSQ.checks.impl.combat.killaura.CombatCalibration.Example;
import ru.BirkaSQ.checks.impl.combat.killaura.CombatWindow.Profile;
import ru.BirkaSQ.checks.impl.combat.killaura.CombatWindow.Sample;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

class CombatTrainingTest {
    @TempDir Path directory;

    @Test
    void distinguishesAimHitboxAndSwitchingEvidence() {
        boolean snap = CombatEvidence.snapCandidate(true, 30, 2);
        assertTrue(snap);
        assertEquals(CombatWindow.AIM, CombatEvidence.groups(false, true, 0, snap, 3));
        assertEquals(0, CombatEvidence.groups(false, true, 0, snap, 9));
        assertFalse(CombatEvidence.snapCandidate(false, 30, 2));
        assertEquals(CombatWindow.HITBOX, CombatEvidence.groups(true, false, 80, false, 0));
        assertEquals(CombatWindow.SWITCH, CombatEvidence.groups(false, true, 80, false, 0));
        assertEquals(0, CombatEvidence.groups(false, true, 12, false, 0));
    }

    @Test
    void requiresTwoAttacksEvenWhenOneSuppliesTwoReasons() {
        var sameAttack = sample(CombatWindow.AIM | CombatWindow.HITBOX);
        assertEquals(1, sameAttack.attacksWith(CombatWindow.AIM | CombatWindow.HITBOX));
        assertEquals(0, Profile.DEFAULT.groups(sameAttack));
        assertEquals(CombatWindow.AIM | CombatWindow.HITBOX,
                Profile.DEFAULT.groups(sample(CombatWindow.AIM, CombatWindow.HITBOX)));
    }

    @Test
    void aFullWindowIncludesTheLastAttackAndDoesNotReuseAttacksAfterReset() {
        CombatWindow window = new CombatWindow();
        for (int i = 0; i < CombatWindow.SIZE - 1; i++) {
            assertNull(window.add(TimeUnit.MILLISECONDS.toNanos(100L * i), 0, 40, 0, 769));
        }
        Sample result = window.add(TimeUnit.MILLISECONDS.toNanos(1500), CombatWindow.HITBOX, 40, 7, 769);
        assertNotNull(result);
        assertEquals(1, result.attacksWith(CombatWindow.HITBOX));
        assertEquals(1500, result.durationMs());
        assertEquals(40, result.averagePing());
        assertNull(window.add(TimeUnit.SECONDS.toNanos(25), CombatWindow.AIM, 40, 7, 769));
        window.clear();
        for (int i = 0; i < CombatWindow.SIZE - 1; i++) {
            assertNull(window.add(TimeUnit.SECONDS.toNanos(26) + i, 0, 40, 0, 769));
        }
        assertEquals(0, window.add(TimeUnit.SECONDS.toNanos(27), 0, 40, 0, 769).attacksWith(CombatWindow.AIM));
    }

    @Test
    void calibrationUsesOneFoldPerPlayerAndNeedsBothLabels() {
        List<Capture> dataset = dataset();
        var result = CombatCalibration.fit(dataset, Profile.DEFAULT);
        assertNotNull(result.profile());
        assertEquals(20, result.baseline().clean());
        assertEquals(20, result.baseline().cheat());
        assertEquals(20, result.baseline().falsePositives());
        assertEquals(0, result.candidate().falsePositives());
        assertEquals(20, result.candidate().detected());
        assertNull(CombatCalibration.fit(dataset.stream().filter(Capture::cheat).toList(), Profile.DEFAULT).profile());
    }

    @Test
    void candidatesRejectedOnHeldOutPlayersDoNotBecomeApplicable() {
        var data = new ArrayList<Capture>();
        for (Capture c : dataset()) {
            if (c.cheat() && Math.floorMod(c.player().hashCode(), 5) == 0) {
                Sample sample = sample(CombatWindow.AIM, CombatWindow.SWITCH);
                data.add(new Capture(c.id(), c.player(), c.moderator(), c.name(), true, c.reason(),
                        c.startedAt(), List.of(new Example(sample, sample), new Example(sample, sample),
                        new Example(sample, sample), new Example(sample, sample))));
            } else {
                data.add(c);
            }
        }
        assertNull(CombatCalibration.fit(data, Profile.DEFAULT).profile());
    }

    @Test
    void persistsCandidateAndActiveProfileAndRollsBackOnDiscard() throws Exception {
        List<Capture> captures = dataset();
        CombatTrainingStore store = new CombatTrainingStore(directory);
        for (Capture capture : captures) store.save(capture);

        var match = Pattern.compile("Кандидат ([a-f0-9-]+)").matcher(store.calibrate());
        assertTrue(match.find());
        UUID version = UUID.fromString(match.group(1));
        assertEquals(Profile.DEFAULT, store.activeProfile());

        CombatTrainingStore restarted = new CombatTrainingStore(directory);
        Profile applied = restarted.apply(version);
        assertNotNull(applied);
        assertNotEquals(Profile.DEFAULT, applied);
        assertEquals(applied, new CombatTrainingStore(directory).activeProfile());

        assertTrue(restarted.discard(captures.get(0).id()).contains("Восстановлены заводские пороги"));
        assertEquals(Profile.DEFAULT, new CombatTrainingStore(directory).activeProfile());
        assertNull(restarted.apply(version));
        assertTrue(restarted.summary(captures.get(0).player()).contains("0/0"));
    }

    private static List<Capture> dataset() {
        List<Capture> captures = new ArrayList<>();
        for (int i = 0; i < 50; i++) {
            boolean cheat = i >= 25;
            Sample sample = cheat ? sample(CombatWindow.AIM, CombatWindow.HITBOX, CombatWindow.HITBOX)
                    : sample(CombatWindow.AIM, CombatWindow.SWITCH);
            Example pair = new Example(sample, sample);
            captures.add(new Capture(UUID.randomUUID(), new UUID(0, i), new UUID(0, 500), "Player" + i,
                    cheat, "", System.currentTimeMillis(), List.of(pair, pair, pair, pair)));
        }
        return captures;
    }

    private static Sample sample(int... masks) {
        CombatWindow window = new CombatWindow();
        Sample result = null;
        for (int i = 0; i < CombatWindow.SIZE; i++) {
            result = window.add(TimeUnit.MILLISECONDS.toNanos(100L * i),
                    i < masks.length ? masks[i] : 0, 40, 10, 769);
        }
        return result;
    }
}
