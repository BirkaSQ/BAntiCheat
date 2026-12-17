package ru.BirkaSQ.checks.impl.combat.killaura;

import ru.BirkaSQ.checks.impl.combat.killaura.CombatWindow.Feature;
import ru.BirkaSQ.checks.impl.combat.killaura.CombatWindow.MotionGate;
import ru.BirkaSQ.checks.impl.combat.killaura.CombatWindow.Profile;
import ru.BirkaSQ.checks.impl.combat.killaura.CombatWindow.Sample;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

final class CombatCalibration {
    record Example(Sample first, Sample second) {
        boolean matches(Profile profile) {
            return profile.groups(first) != 0 && profile.groups(second) != 0;
        }
    }

    record Capture(UUID id, UUID player, UUID moderator, String name, boolean cheat, String reason,
                   long startedAt, List<Example> examples) {}

    record Metrics(int clean, int cheat, int falsePositives, int detected) {
        boolean improves(Metrics baseline) {
            return falsePositives <= baseline.falsePositives && detected >= baseline.detected
                    && (falsePositives < baseline.falsePositives || detected > baseline.detected);
        }

        String summary() {
            return String.format(Locale.ROOT,
                    "ложные сигналы %d/%d (FPR %s), выявлено %d/%d (recall %s), precision %s, F1 %s",
                    falsePositives, clean, percent(falsePositives, clean), detected, cheat,
                    percent(detected, cheat), percent(detected, detected + falsePositives),
                    percent(2L * detected, (long) detected + falsePositives + cheat));
        }

        private static String percent(long numerator, long denominator) {
            return denominator == 0 ? "—" : String.format(Locale.ROOT, "%.1f%%", 100.0 * numerator / denominator);
        }
    }

    record Result(Profile profile, Metrics baseline, Metrics candidate, Set<UUID> captures, String message) {}

    static Result fit(List<Capture> captures, Profile active) {
        List<Capture> training = new ArrayList<>();
        List<Capture> holdout = new ArrayList<>();
        Set<UUID> clean = new HashSet<>();
        Set<UUID> cheat = new HashSet<>();
        Set<UUID> testClean = new HashSet<>();
        Set<UUID> testCheat = new HashSet<>();
        Set<UUID> used = new HashSet<>();

        for (Capture capture : captures) {
            if (capture.examples().isEmpty()) continue;
            boolean heldOut = Math.floorMod(capture.player().hashCode(), 5) == 0;
            (heldOut ? holdout : training).add(capture);
            (capture.cheat() ? cheat : clean).add(capture.player());
            if (heldOut) (capture.cheat() ? testCheat : testClean).add(capture.player());
            used.add(capture.id());
        }

        Metrics trainBaseline = measure(training, active);
        Metrics testBaseline = measure(holdout, active);
        if (clean.size() < 20 || cheat.size() < 20 || testClean.size() < 4 || testCheat.size() < 4
                || trainBaseline.clean + testBaseline.clean < 100 || trainBaseline.cheat + testBaseline.cheat < 100
                || trainBaseline.clean == 0 || trainBaseline.cheat == 0) {
            return new Result(null, testBaseline, null, Set.of(),
                    "Недостаточно данных. Игроки clean/cheat: " + clean.size() + "/" + cheat.size()
                            + " (нужно 20/20), пары окон: " + (trainBaseline.clean + testBaseline.clean) + "/"
                            + (trainBaseline.cheat + testBaseline.cheat) + " (нужно 100/100), игроки в контрольной выборке: "
                            + testClean.size() + "/" + testCheat.size() + " (нужно 4/4).");
        }

        Profile bestProfile = null;
        Metrics best = trainBaseline;
        for (int aim = 1; aim <= 4; aim++) {
            for (int hitbox = 1; hitbox <= 4; hitbox++) {
                for (int switching = 1; switching <= 4; switching++) {
                    Profile proposal = new Profile(aim, hitbox, switching);
                    Metrics metrics = measure(training, proposal);
                    if (metrics.improves(trainBaseline) && (metrics.falsePositives < best.falsePositives
                            || metrics.falsePositives == best.falsePositives && metrics.detected > best.detected)) {
                        best = metrics;
                        bestProfile = proposal;
                    }
                }
            }
        }
        // The outer holdout is read once after choosing a candidate on training data.
        if (motionCoverage(training)) {
            Profile base = bestProfile == null ? active : bestProfile;
            for (Feature feature : Feature.values()) {
                double[] cuts = trainingCuts(training, feature);
                for (double cut : cuts) {
                    for (boolean above : new boolean[]{true, false}) {
                        Profile proposal = new Profile(base.aim(), base.hitbox(), base.switching(),
                                new MotionGate(feature, above, cut));
                        Metrics metrics = measure(training, proposal);
                        if (metrics.improves(trainBaseline) && (metrics.falsePositives < best.falsePositives
                                || metrics.falsePositives == best.falsePositives && metrics.detected > best.detected)) {
                            best = metrics;
                            bestProfile = proposal;
                        }
                    }
                }
            }
        }
        if (bestProfile == null) {
            return new Result(null, testBaseline, null, Set.of(), "На обучающей выборке улучшений нет.");
        }

        Metrics test = measure(holdout, bestProfile);
        String comparison = "Контрольная выборка: текущие пороги — " + testBaseline.summary()
                + "; кандидат — " + test.summary() + ".";
        if (bestProfile.motionGate() != null && !motionCoverage(holdout)) {
            return new Result(null, testBaseline, test, Set.of(), comparison
                    + " Кандидат отклонён: мало записей с данными поворота в контрольной выборке.");
        }
        if (!test.improves(testBaseline)) {
            return new Result(null, testBaseline, test, Set.of(), comparison + " Кандидат отклонён.");
        }
        return new Result(bestProfile, testBaseline, test, Set.copyOf(used), comparison);
    }

    private static boolean motionCoverage(List<Capture> captures) {
        int clean = 0, cheat = 0;
        Set<UUID> cleanPlayers = new HashSet<>();
        Set<UUID> cheatPlayers = new HashSet<>();
        for (Capture capture : captures) {
            for (Example example : capture.examples()) {
                if (example.first().motion() == null || example.second().motion() == null) continue;
                if (capture.cheat()) {
                    cheat++;
                    cheatPlayers.add(capture.player());
                } else {
                    clean++;
                    cleanPlayers.add(capture.player());
                }
            }
        }
        return clean >= 20 && cheat >= 20 && cleanPlayers.size() >= 4 && cheatPlayers.size() >= 4;
    }

    private static double[] trainingCuts(List<Capture> captures, Feature feature) {
        double[] values = captures.stream().flatMap(capture -> capture.examples().stream())
                .flatMap(example -> java.util.stream.Stream.of(example.first().motion(), example.second().motion()))
                .filter(java.util.Objects::nonNull).mapToDouble(feature::value).sorted().toArray();
        return java.util.stream.IntStream.of(20, 40, 60, 80).mapToDouble(q -> values[q * (values.length - 1) / 100])
                .distinct().toArray();
    }

    private static Metrics measure(List<Capture> captures, Profile profile) {
        int clean = 0, cheat = 0, falsePositives = 0, detected = 0;
        for (Capture capture : captures) {
            for (Example example : capture.examples()) {
                boolean flag = example.matches(profile);
                if (capture.cheat()) {
                    cheat++;
                    if (flag) detected++;
                } else {
                    clean++;
                    if (flag) falsePositives++;
                }
            }
        }
        return new Metrics(clean, cheat, falsePositives, detected);
    }
}
