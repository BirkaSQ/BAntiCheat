package ru.BirkaSQ.checks.impl.combat.killaura;

import ru.BirkaSQ.checks.impl.combat.killaura.CombatCalibration.Capture;
import ru.BirkaSQ.checks.impl.combat.killaura.CombatCalibration.Example;
import ru.BirkaSQ.checks.impl.combat.killaura.CombatWindow.Profile;
import ru.BirkaSQ.checks.impl.combat.killaura.CombatWindow.Sample;
import ru.BirkaSQ.utils.anticheat.LogUtil;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/** Recording on player threads is bounded and memory-only. A single worker owns the files and model. */
public final class CombatTraining {
    private static final int MAX_EXAMPLES = CombatTrainingStore.MAX_EXAMPLES;
    private static final int MAX_ACTIVE = 16;
    private static final long CAPTURE_NANOS = Duration.ofMinutes(30).toNanos();

    private final Map<UUID, Recording> recordings = new ConcurrentHashMap<>();
    private volatile Profile profile = Profile.DEFAULT;
    private volatile boolean enabled;
    private volatile ScheduledExecutorService worker;
    private ExecutorService trainer;
    private final AtomicBoolean calibrating = new AtomicBoolean();
    private CombatTrainingStore store;

    public void start(Path directory) {
        var executor = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread thread = new Thread(r, "BAntiCheat-training");
            thread.setDaemon(true);
            return thread;
        });
        trainer = Executors.newSingleThreadExecutor(r -> {
            Thread thread = new Thread(r, "BAntiCheat-calibration");
            thread.setDaemon(true);
            return thread;
        });
        store = new CombatTrainingStore(directory);
        worker = executor;
        executor.execute(() -> {
            try {
                profile = store.activeProfile();
            } catch (IOException | RuntimeException e) {
                LogUtil.error("Could not load KillAura calibration. Using factory thresholds.", e);
            }
        });
        executor.scheduleWithFixedDelay(this::maintenance, 1, 1, TimeUnit.SECONDS);
    }

    public void stop() {
        var executor = worker;
        if (executor == null) return;
        synchronized (this) {
            enabled = false;
            for (var entry : recordings.entrySet()) finish(entry.getKey());
            worker = null;
            trainer.shutdownNow();
        }
        executor.shutdown();
        try {
            if (!executor.awaitTermination(5, TimeUnit.SECONDS)) {
                LogUtil.warn("Combat training files are still being flushed at shutdown.");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    public synchronized void setEnabled(boolean enabled) {
        this.enabled = enabled;
        if (!enabled) {
            for (UUID uuid : recordings.keySet()) finish(uuid);
        }
    }

    public Profile profile() {
        return profile;
    }

    public Recording recording(UUID uuid, long now) {
        Recording recording = enabled ? recordings.get(uuid) : null;
        return recording != null && !recording.expired(now) ? recording : null;
    }

    public synchronized String mark(UUID player, String name, UUID moderator, boolean cheat, String reason) {
        var executor = worker;
        if (!enabled || executor == null) return "Сбор выключен. Включите KillAura.training.enabled.";
        if (recordings.containsKey(player)) return "У игрока уже идёт запись. Сначала остановите её.";
        if (recordings.size() >= MAX_ACTIVE) return "Достигнут лимит одновременных записей.";
        Recording recording = new Recording(player, name, moderator, cheat, reason);
        recordings.put(player, recording);
        return "Запись " + recording.id() + " начата для " + name + " (" + recording.label() + ").";
    }

    public void finish(UUID uuid) {
        finish(uuid, null);
    }

    public synchronized void finish(UUID uuid, Consumer<String> result) {
        Recording recording = recordings.remove(uuid);
        if (recording == null) {
            if (result != null) result.accept("Активной записи у игрока нет.");
            return;
        }
        List<Example> examples = recording.close();
        var executor = worker;
        if (executor == null) return;
        executor.execute(() -> {
            try {
                if (!examples.isEmpty()) store.save(new Capture(recording.id, recording.player, recording.moderator,
                        recording.name, recording.cheat, recording.reason, recording.startedAt, examples));
                if (result != null) result.accept("Запись " + recording.id() + " завершена. Пар окон: " + examples.size() + ".");
            } catch (IOException | RuntimeException e) {
                LogUtil.error("Could not save combat training recording " + recording.id(), e);
                if (result != null) result.accept("Запись не сохранилась. Подробности в консоли.");
            }
        });
    }

    public void status(UUID uuid, Consumer<String> result) {
        submit(result, () -> {
            List<String> lines = new ArrayList<>();
            for (Recording r : recordings.values()) {
                if (uuid == null || uuid.equals(r.player)) {
                    lines.add(r.name + ": " + r.label() + ", " + r.id() + ", пар окон: " + r.size());
                }
            }
            return "Активные записи: " + (lines.isEmpty() ? "нет" : "\n" + String.join("\n", lines))
                    + "\n" + store.summary(uuid);
        });
    }

    public void models(Consumer<String> result) {
        submit(result, () -> store.describeModels());
    }

    public synchronized void calibrate(Consumer<String> result) {
        if (!calibrating.compareAndSet(false, true)) {
            result.accept("Калибровка уже выполняется.");
            return;
        }
        CombatTrainingStore target = store;
        ExecutorService calculation = trainer;
        Consumer<String> finish = message -> {
            calibrating.set(false);
            result.accept(message);
        };

        // Read a consistent dataset on the storage worker, then release it while fitting thresholds.
        submit(message -> { if (message != null) finish.accept(message); }, () -> {
            var job = target.prepareCalibration();
            calculation.execute(() -> {
                try {
                    var fitted = job.fit();
                    submit(finish, () -> store == target
                            ? target.finishCalibration(job, fitted) : "Калибровка завершилась после перезапуска.");
                } catch (RuntimeException e) {
                    LogUtil.error("Combat calibration failed", e);
                    finish.accept("Калибровка не завершилась. Подробности в консоли.");
                }
            });
            return null;
        });
    }

    public void apply(UUID version, Consumer<String> result) {
        submit(result, () -> {
            Profile applied = store.apply(version);
            if (applied == null) return "Кандидат " + version + " недоступен. Запустите новую калибровку.";
            profile = applied;
            return "Пороги " + version + " активированы.";
        });
    }

    public void restorePrevious(Consumer<String> result) {
        submit(result, () -> {
            Profile restored = store.restorePrevious();
            if (restored == null) return "Предыдущей проверенной версии нет.";
            profile = restored;
            return "Предыдущие проверенные пороги восстановлены.";
        });
    }

    public void rollback(Consumer<String> result) {
        submit(result, () -> {
            store.rollback();
            profile = Profile.DEFAULT;
            return "Восстановлены заводские пороги.";
        });
    }

    public void discard(UUID id, Consumer<String> result) {
        submit(result, () -> {
            try {
                return store.discard(id);
            } finally {
                profile = store.activeProfile();
            }
        });
    }

    private synchronized void submit(Consumer<String> result, Work work) {
        var executor = worker;
        if (executor == null) {
            result.accept("Сбор данных недоступен.");
            return;
        }
        executor.execute(() -> {
            try {
                result.accept(work.run());
            } catch (IOException | RuntimeException e) {
                LogUtil.error("Combat training operation failed", e);
                result.accept("Операция не завершена. Подробности в консоли.");
            }
        });
    }

    private void maintenance() {
        long now = System.nanoTime();
        for (Recording recording : recordings.values()) {
            if (recording.expired(now) || recording.size() >= MAX_EXAMPLES) {
                synchronized (this) {
                    if (recordings.get(recording.player) == recording) finish(recording.player);
                }
            }
        }
        try {
            store.pruneIfDue();
        } catch (IOException e) {
            LogUtil.error("Could not prune combat training recordings", e);
        }
    }

    private interface Work {
        String run() throws IOException;
    }

    public static final class Recording {
        private final UUID id = UUID.randomUUID();
        final UUID player;
        final String name;
        final UUID moderator;
        final boolean cheat;
        final String reason;
        final long startedAt = System.currentTimeMillis();
        private final long deadline = System.nanoTime() + CAPTURE_NANOS;
        private final List<Example> examples = new ArrayList<>();
        private boolean closed;

        private Recording(UUID player, String name, UUID moderator, boolean cheat, String reason) {
            this.player = player;
            this.name = name;
            this.moderator = moderator;
            this.cheat = cheat;
            this.reason = reason;
        }

        public UUID id() { return id; }
        public String label() { return cheat ? "cheat" : "clean"; }

        public synchronized void add(Sample first, Sample second) {
            if (!closed && !expired(System.nanoTime()) && examples.size() < MAX_EXAMPLES) {
                examples.add(new Example(first, second));
            }
        }

        private boolean expired(long now) { return now - deadline >= 0; }
        private synchronized int size() { return examples.size(); }

        private synchronized List<Example> close() {
            closed = true;
            return List.copyOf(examples);
        }
    }
}
