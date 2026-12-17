package ru.BirkaSQ.checks.impl.combat.killaura;

import ru.BirkaSQ.checks.impl.combat.killaura.CombatCalibration.Capture;
import ru.BirkaSQ.checks.impl.combat.killaura.CombatCalibration.Example;
import ru.BirkaSQ.checks.impl.combat.killaura.CombatWindow.Profile;
import ru.BirkaSQ.checks.impl.combat.killaura.CombatWindow.Sample;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Versioned binary files. All calls are serialized by the training worker. */
final class CombatTrainingStore {
    private static final int CAPTURE_MAGIC = 0x42414331;
    private static final int STATE_MAGIC = 0x42414D31;
    private static final int MAX_CAPTURES = 2048;
    private static final int MAX_CALIBRATION_EXAMPLES = 100_000;
    static final int MAX_EXAMPLES = 1024;
    private static final long MAX_BYTES = 128L * 1024 * 1024;
    private static final long RETENTION_MS = Duration.ofDays(30).toMillis();
    private static final String EXTENSION = ".capture";
    private final Path directory;
    private final Path modelFile;
    private long nextPruneAt;

    CombatTrainingStore(Path directory) {
        this.directory = directory;
        this.modelFile = directory.resolve("model.bin");
    }

    void save(Capture recording) throws IOException {
        List<Example> examples = recording.examples();
        prune();
        List<Path> paths = paths();
        long bytes = Files.exists(modelFile) ? Files.size(modelFile) : 0;
        for (Path path : paths) bytes += Files.size(path);
        if (paths.size() >= MAX_CAPTURES || bytes + 128 * 1024L + examples.size() * 64L > MAX_BYTES) {
            throw new IOException("Combat training storage is full");
        }

        writeAtomically(path(recording.id()), out -> {
            out.writeInt(CAPTURE_MAGIC);
            uuid(out, recording.id());
            uuid(out, recording.player());
            uuid(out, recording.moderator());
            out.writeLong(recording.startedAt());
            out.writeBoolean(recording.cheat());
            out.writeUTF(recording.name());
            out.writeUTF(recording.reason());
            out.writeInt(examples.size());
            for (Example example : examples) {
                sample(out, example.first());
                sample(out, example.second());
            }
        });
    }

    String summary(UUID player) throws IOException {
        State state = readState();
        String active = state.active == null ? "заводские" : state.active.id.toString();
        String candidate = state.candidate == null ? "нет" : state.candidate.id.toString();
        int clean = 0, cheat = 0;
        List<String> recent = new ArrayList<>();
        List<Path> paths = new ArrayList<>(paths());
        paths.sort(Comparator.comparingLong(CombatTrainingStore::lastModified).reversed());
        for (Path path : paths) {
            try (DataInputStream in = input(path)) {
                Header header = header(path, in);
                if (player != null && !player.equals(header.player)) continue;
                if (header.cheat) cheat += header.examples; else clean += header.examples;
                if (recent.size() < 5) {
                    recent.add(header.name + " " + (header.cheat ? "cheat" : "clean") + ": " + header.id
                            + " (" + header.examples + ")");
                }
            }
        }
        return "Сохранённые пары окон clean/cheat: " + clean + "/" + cheat + ". Пороги: " + active
                + ". Кандидат: " + candidate + "." + (recent.isEmpty() ? "" : "\n" + String.join("\n", recent));
    }

    String calibrate() throws IOException {
        prune();
        State state = readState();
        List<Capture> captures = new ArrayList<>();
        List<Path> recent = new ArrayList<>(paths());
        recent.sort(Comparator.comparingLong(CombatTrainingStore::lastModified).reversed());
        int examples = 0;
        for (Path path : recent) {
            Capture capture = load(path);
            if (examples + capture.examples().size() > MAX_CALIBRATION_EXAMPLES) break;
            captures.add(capture);
            examples += capture.examples().size();
        }

        CombatCalibration.Result result = CombatCalibration.fit(captures, rules(state.active));
        if (result.profile() == null) {
            if (state.candidate != null) saveState(new State(state.active, null));
            return result.message();
        }
        Model candidate = new Model(UUID.randomUUID(), result.profile(), result.captures());
        saveState(new State(state.active, candidate));
        return result.message() + "\nКандидат " + candidate.id + ". Для применения: /bac train apply " + candidate.id;
    }

    Profile activeProfile() throws IOException {
        return rules(readState().active);
    }

    Profile apply(UUID id) throws IOException {
        State state = readState();
        if (state.candidate == null || !state.candidate.id.equals(id)) {
            return null;
        }
        saveState(new State(state.candidate, null));
        return state.candidate.profile;
    }

    void rollback() throws IOException {
        saveState(new State(null, null));
    }

    String discard(UUID id) throws IOException {
        State state = readState();
        boolean discardActive = includes(state.active, id);
        boolean discardCandidate = includes(state.candidate, id);
        Path file = path(id);
        if (!Files.exists(file) && !discardActive && !discardCandidate) return "Запись " + id + " не найдена.";
        Path tombstone = tombstone(id);
        if (Files.exists(file)) Files.move(file, tombstone, StandardCopyOption.ATOMIC_MOVE);
        else writeAtomically(tombstone, out -> {});
        if (discardActive || discardCandidate) {
            saveState(new State(discardActive ? null : state.active,
                    discardActive || discardCandidate ? null : state.candidate));
        }
        Files.deleteIfExists(tombstone);
        return "Запись " + id + " исключена." + (discardActive ? " Восстановлены заводские пороги."
                : discardCandidate ? " Кандидат аннулирован." : "");
    }

    private static boolean includes(Model model, UUID id) {
        return model != null && model.captures.contains(id);
    }

    void pruneIfDue() throws IOException {
        long now = System.currentTimeMillis();
        if (now < nextPruneAt) return;
        nextPruneAt = now + Duration.ofHours(1).toMillis();
        prune();
    }

    private void prune() throws IOException {
        long cutoff = System.currentTimeMillis() - RETENTION_MS;
        for (Path path : paths()) {
            if (Files.getLastModifiedTime(path).toMillis() < cutoff) Files.deleteIfExists(path);
        }
    }

    private static long lastModified(Path path) {
        try {
            return Files.getLastModifiedTime(path).toMillis();
        } catch (IOException e) {
            return 0;
        }
    }

    private List<Path> paths() throws IOException {
        if (!Files.exists(directory)) return List.of();
        try (var stream = Files.list(directory)) {
            return stream.filter(path -> path.getFileName().toString().endsWith(EXTENSION)).sorted().toList();
        }
    }

    private Path path(UUID id) {
        return directory.resolve(id + EXTENSION);
    }

    private Capture load(Path path) throws IOException {
        try (DataInputStream in = input(path)) {
            Header header = header(path, in);
            List<Example> examples = new ArrayList<>(header.examples);
            for (int i = 0; i < header.examples; i++) examples.add(new Example(sample(in), sample(in)));
            return new Capture(header.id, header.player, header.moderator, header.name, header.cheat, header.reason, header.started, examples);
        }
    }

    private static Header header(Path path, DataInputStream in) throws IOException {
        if (in.readInt() != CAPTURE_MAGIC) throw new IOException("Unsupported capture format " + path.getFileName());
        UUID id = uuid(in);
        UUID player = uuid(in);
        UUID moderator = uuid(in);
        long started = in.readLong();
        boolean cheat = in.readBoolean();
        String name = in.readUTF();
        String reason = in.readUTF();
        int examples = in.readInt();
        if (examples < 0 || examples > MAX_EXAMPLES
                || !path.getFileName().toString().equals(id + EXTENSION)) {
            throw new IOException("Invalid capture " + path.getFileName());
        }
        return new Header(id, player, moderator, cheat, started, name, reason, examples);
    }

    private State readState() throws IOException {
        if (!Files.exists(modelFile)) return new State(null, null);
        try (DataInputStream in = input(modelFile)) {
            if (in.readInt() != STATE_MAGIC) throw new IOException("Unsupported calibration format");
            Model active = model(in);
            Model candidate = model(in);
            if (wasDiscarded(active)) return new State(null, null);
            return new State(active, wasDiscarded(candidate) ? null : candidate);
        }
    }

    private Path tombstone(UUID id) {
        return directory.resolve(id + ".discarded");
    }

    private boolean wasDiscarded(Model model) {
        if (model == null) return false;
        for (UUID id : model.captures) {
            if (Files.exists(tombstone(id))) return true;
        }
        return false;
    }

    private void saveState(State state) throws IOException {
        writeAtomically(modelFile, out -> {
            out.writeInt(STATE_MAGIC);
            model(out, state.active);
            model(out, state.candidate);
        });
    }

    private static Model model(DataInputStream in) throws IOException {
        if (!in.readBoolean()) return null;
        UUID id = uuid(in);
        Profile profile = new Profile(in.readUnsignedByte(), in.readUnsignedByte(), in.readUnsignedByte());
        int count = in.readInt();
        if (count < 1 || count > MAX_CAPTURES) throw new IOException("Invalid calibration provenance");
        Set<UUID> captures = new HashSet<>();
        for (int i = 0; i < count; i++) captures.add(uuid(in));
        return new Model(id, profile, captures);
    }

    private static void model(DataOutputStream out, Model model) throws IOException {
        out.writeBoolean(model != null);
        if (model == null) return;
        uuid(out, model.id);
        out.writeByte(model.profile.aim());
        out.writeByte(model.profile.hitbox());
        out.writeByte(model.profile.switching());
        out.writeInt(model.captures.size());
        for (UUID id : model.captures) uuid(out, id);
    }

    private static Profile rules(Model model) {
        return model == null ? Profile.DEFAULT : model.profile;
    }

    private static void sample(DataOutputStream out, Sample sample) throws IOException {
        out.writeLong(sample.masks());
        out.writeLong(sample.durationMs());
        out.writeInt(sample.averagePing());
        out.writeDouble(sample.averageTurn());
        out.writeInt(sample.protocol());
    }

    private static Sample sample(DataInputStream in) throws IOException {
        return new Sample(in.readLong(), in.readLong(), in.readInt(), in.readDouble(), in.readInt());
    }

    private static void uuid(DataOutputStream out, UUID uuid) throws IOException {
        out.writeLong(uuid.getMostSignificantBits());
        out.writeLong(uuid.getLeastSignificantBits());
    }

    private static UUID uuid(DataInputStream in) throws IOException {
        return new UUID(in.readLong(), in.readLong());
    }

    private static DataInputStream input(Path path) throws IOException {
        return new DataInputStream(new BufferedInputStream(Files.newInputStream(path)));
    }

    private void writeAtomically(Path target, Encoder encoder) throws IOException {
        Files.createDirectories(directory);
        Path temp = Files.createTempFile(directory, "training-", ".tmp");
        try {
            try (var out = new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(temp)))) {
                encoder.write(out);
            }
            Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    private interface Encoder {
        void write(DataOutputStream out) throws IOException;
    }

    private record Header(UUID id, UUID player, UUID moderator, boolean cheat, long started, String name, String reason, int examples) {}
    private record Model(UUID id, Profile profile, Set<UUID> captures) {}
    private record State(Model active, Model candidate) {}
}
