package ru.BirkaSQ.checks.impl.combat;

import ac.grim.grimac.api.config.ConfigManager;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.player.GameMode;
import org.jetbrains.annotations.NotNull;
import ru.BirkaSQ.GrimAPI;
import ru.BirkaSQ.checks.Check;
import ru.BirkaSQ.checks.CheckData;
import ru.BirkaSQ.checks.impl.combat.killaura.CombatEvidence;
import ru.BirkaSQ.checks.impl.combat.killaura.CombatTraining;
import ru.BirkaSQ.checks.impl.combat.killaura.CombatWindow;
import ru.BirkaSQ.checks.impl.combat.killaura.RotationTelemetry;
import ru.BirkaSQ.checks.impl.combat.killaura.CombatWindow.Profile;
import ru.BirkaSQ.checks.impl.combat.killaura.CombatWindow.Sample;
import ru.BirkaSQ.checks.type.PacketReceiveListener;
import ru.BirkaSQ.player.GrimPlayer;
import ru.BirkaSQ.utils.data.packetentity.PacketEntity;
import ru.BirkaSQ.utils.math.Vector3dm;
import ru.BirkaSQ.utils.nmsutil.ReachUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

@CheckData(name = "KillAura", stableKey = "banticheat.combat.killaura",
        description = "Repeated PvP attack patterns involving aim, hitboxes or switching targets", setback = -1)
public final class KillAura extends Check implements PacketReceiveListener {
    private static final long COOLDOWN = TimeUnit.SECONDS.toNanos(30);
    private static final long MAX_TICK_GAP = TimeUnit.MILLISECONDS.toNanos(250);
    private static final long MIN_TICK_GAP = TimeUnit.MILLISECONDS.toNanos(5);
    private static final int MAX_TICK_ATTACKS = 4;
    private static final int MAX_PING = 250;

    private final CombatTraining training = GrimAPI.INSTANCE.getCombatTraining();
    private final List<Attack> attacks = new ArrayList<>(MAX_TICK_ATTACKS);
    private final List<Resolved> awaitingNextLook = new ArrayList<>(MAX_TICK_ATTACKS);
    private final RotationTelemetry rotation = new RotationTelemetry();
    private final Lane detection = new Lane();
    private final Lane recording = new Lane();
    private CombatTraining.Recording recordedSession;
    private Profile lastProfile = Profile.DEFAULT;
    private volatile RotationReport latestRotation;

    private boolean configured;
    private boolean reliableTick;
    private boolean overflowed;
    private Vector3dm previousLook;
    private long previousTickEnd;
    private boolean hasFlagged;
    private long lastFlag;

    public KillAura(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onReload(@NotNull ConfigManager config) {
        configured = config.getBooleanElse("KillAura.enabled", false);
    }

    @Override
    public boolean isReportOnly() {
        return true;
    }

    @Override
    public boolean isApplicable() {
        return player.supportsEndTick();
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        var type = event.getPacketType();
        if (isAsync(type)) return;
        long now = System.nanoTime();
        boolean detecting = configured && isEnabled() && !isExemptPermission();
        CombatTraining.Recording session = training.recording(player.uuid, now);
        if ((!detecting && session == null) || player.disableGrim || !player.isTickingReliablyFor(3)
                || player.packetStateData.lastPacketWasTeleport || player.getSetbackTeleportUtil().shouldBlockMovement()
                || player.inVehicle() || player.gamemode == GameMode.CREATIVE || player.gamemode == GameMode.SPECTATOR
                || player.getTransactionPing() > MAX_PING) {
            reset();
            return;
        }
        if (!detecting) detection.clear();
        if (session != recordedSession) {
            recording.clear();
            recordedSession = session;
        }

        if (type == PacketType.Play.Client.CLIENT_TICK_END) {
            finishTick(now, event.isCancelled(), detecting);
            return;
        }

        Reach reach = player.checkManager.get(Reach.class);
        Reach.InteractionData geometry = reach.combatAttack();
        if (geometry == null || event.isCancelled() || !reliableTick || overflowed) return;
        PacketEntity target = player.compensatedEntities.entityMap.get(geometry.entityId());
        if (target == null || target.isDead || target.riding != null) return;
        for (Attack attack : attacks) {
            if (attack.target == target) return;
        }
        if (attacks.size() == MAX_TICK_ATTACKS) {
            overflowed = true;
            attacks.clear();
            return;
        }
        attacks.add(new Attack(geometry, target, now, session, detecting));
    }

    private void finishTick(long now, boolean cancelled, boolean detecting) {
        long gap = now - previousTickEnd;
        boolean confirmed = reliableTick && !cancelled && !overflowed && gap >= MIN_TICK_GAP && gap <= MAX_TICK_GAP;
        Vector3dm currentLook = ReachUtils.getLook(player, player.yaw, player.pitch);
        if (confirmed) {
            RotationTelemetry.Update motion = rotation.update(now, player.yaw, player.pitch);
            for (Resolved attack : awaitingNextLook) accept(attack, currentLook, detecting, now);
            awaitingNextLook.clear();
            resolveTick(currentLook, motion);
        } else {
            reset();
        }
        attacks.clear();
        overflowed = false;
        previousLook = currentLook;
        previousTickEnd = now;
        reliableTick = !cancelled;
    }

    private void resolveTick(Vector3dm currentLook, RotationTelemetry.Update motion) {
        Vector3dm priorBearing = null;
        Reach reach = player.checkManager.get(Reach.class);
        int protocol = player.getClientVersion().getProtocolVersion();
        int ping = player.getTransactionPing();
        double turn = angle(previousLook, currentLook);
        for (Attack attack : attacks) {
            Reach.InteractionData geometry = attack.geometry;
            PacketEntity target = attack.target;
            if (player.compensatedEntities.entityMap.get(geometry.entityId()) != target
                    || target.isDead || target.riding != null) {
                priorBearing = null;
                continue;
            }

            Reach.ResultType result = reach.combatGeometry(target, geometry);
            if (result == Reach.ResultType.REACH || result == Reach.ResultType.UNKNOWN) {
                priorBearing = null;
                continue;
            }

            var box = target.getPossibleCollisionBoxes();
            double[] eyeHeights = player.getPossibleEyeHeights();
            if (eyeHeights.length == 0) continue;
            Vector3dm bearing = new Vector3dm((box.minX + box.maxX) * 0.5 - geometry.x(),
                    (box.minY + box.maxY) * 0.5 - geometry.y() - eyeHeights[0],
                    (box.minZ + box.maxZ) * 0.5 - geometry.z()).normalize();

            boolean hit = result == Reach.ResultType.NONE;
            double separation = priorBearing == null ? 0 : angle(priorBearing, bearing);
            double aimError = angle(currentLook, bearing);
            boolean snap = CombatEvidence.snapCandidate(hit, turn, aimError);
            awaitingNextLook.add(new Resolved(attack, result, separation, snap, previousLook, turn, ping, protocol, motion, aimError));
            priorBearing = hit ? bearing : null;
        }
    }

    private void accept(Resolved observation, Vector3dm nextLook, boolean detecting, long now) {
        Attack attack = observation.attack;
        int mask = CombatEvidence.groups(observation.geometry == Reach.ResultType.HITBOX,
                observation.geometry == Reach.ResultType.NONE, observation.separation,
                observation.snap, angle(observation.before, nextLook));

        if (recordedSession != null && attack.recording == recordedSession) {
            Sample previous = recording.previous;
            Sample next = recording.add(observation, mask);
            if (next != null && previous != null && recording.connected) recordedSession.add(previous, next);
        }

        if (!detecting || !attack.detecting) return;
        Profile current = training.profile();
        if (!current.equals(lastProfile)) {
            detection.clear();
            lastProfile = current;
        }
        Sample previous = detection.previous;
        Sample next = detection.add(observation, mask);
        if (next != null && next.motion() != null) {
            latestRotation = new RotationReport(next.motion(), next.averagePing(), next.attacksWith(CombatWindow.AIM),
                    next.attacksWith(CombatWindow.HITBOX), next.attacksWith(CombatWindow.SWITCH), now);
        }
        if (next == null || previous == null || !detection.connected) return;
        int previousGroups = current.groups(previous);
        int currentGroups = current.groups(next);
        if (previousGroups == 0 || currentGroups == 0 || (hasFlagged && now - lastFlag < COOLDOWN)) return;
        String evidence = "Aim=" + (previous.attacksWith(CombatWindow.AIM) + next.attacksWith(CombatWindow.AIM))
                + ", Hitboxes=" + (previous.attacksWith(CombatWindow.HITBOX) + next.attacksWith(CombatWindow.HITBOX))
                + ", TargetSwitch=" + (previous.attacksWith(CombatWindow.SWITCH) + next.attacksWith(CombatWindow.SWITCH))
                + " / " + (CombatWindow.SIZE * 2) + " attacks";
        if (next.motion() != null) {
            var motion = next.motion();
            evidence += String.format(java.util.Locale.ROOT, ", aim-error=%.2f°, turn-speed=%.0f°/s, ping=%dms",
                    motion.aimError(), motion.speed(), next.averagePing());
        }
        if (flag(evidence)) {
            hasFlagged = true;
            lastFlag = now;
            detection.clear();
        }
    }

    public RotationReport recentRotation() {
        RotationReport report = latestRotation;
        return report != null && System.nanoTime() - report.observedAt <= COOLDOWN ? report : null;
    }

    public record RotationReport(RotationTelemetry.Summary motion, int ping, int aim, int hitbox,
                                 int switching, long observedAt) {}

    private void reset() {
        reliableTick = false;
        overflowed = false;
        previousLook = null;
        rotation.reset();
        attacks.clear();
        awaitingNextLook.clear();
        detection.clear();
        recording.clear();
    }

    private static double angle(Vector3dm first, Vector3dm second) {
        return Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, first.dot(second)))));
    }

    private record Attack(Reach.InteractionData geometry, PacketEntity target, long time,
                          CombatTraining.Recording recording, boolean detecting) {}

    private record Resolved(Attack attack, Reach.ResultType geometry, double separation, boolean snap,
                            Vector3dm before, double turn, int ping, int protocol, RotationTelemetry.Update motion, double aimError) {}

    private static final class Lane {
        private final CombatWindow window = new CombatWindow();
        private Sample previous;
        private long previousEnd;
        private boolean connected;

        private Sample add(Resolved observation, int mask) {
            long time = observation.attack.time;
            Sample sample = window.add(time, mask, observation.ping, observation.turn, observation.protocol,
                    observation.motion, observation.aimError);
            if (sample != null) {
                connected = previous != null && time - previousEnd <= CombatWindow.MAX_DURATION
                        && previous.protocol() == sample.protocol();
                previous = sample;
                previousEnd = time;
            }
            return sample;
        }

        private void clear() {
            window.clear();
            previous = null;
            connected = false;
        }
    }
}
