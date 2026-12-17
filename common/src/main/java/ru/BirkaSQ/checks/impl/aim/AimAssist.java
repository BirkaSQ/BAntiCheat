package ru.BirkaSQ.checks.impl.aim;

import ac.grim.grimac.api.config.ConfigManager;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.entity.type.EntityTypes;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.player.GameMode;
import com.github.retrooper.packetevents.util.Vector3d;
import org.jetbrains.annotations.NotNull;
import ru.BirkaSQ.checks.Check;
import ru.BirkaSQ.checks.CheckData;
import ru.BirkaSQ.checks.impl.aim.AimAssistEvidence.Direction;
import ru.BirkaSQ.checks.impl.aim.AimAssistEvidence.Sample;
import ru.BirkaSQ.checks.type.PacketReceiveListener;
import ru.BirkaSQ.player.GrimPlayer;
import ru.BirkaSQ.utils.data.packetentity.PacketEntity;
import ru.BirkaSQ.utils.nmsutil.WorldRayTrace;

import java.util.concurrent.TimeUnit;

@CheckData(name = "PlayerTracking", configName = "AimAssist", stableKey = "banticheat.combat.aim_assist",
        description = "Repeated suspicious aim tracking or snaps towards another player", setback = -1)
public final class AimAssist extends Check implements PacketReceiveListener {
    private static final long MIN_TICK_GAP = TimeUnit.MILLISECONDS.toNanos(5);
    private static final long MAX_TICK_GAP = TimeUnit.MILLISECONDS.toNanos(250);
    private static final double MAX_RANGE = 6;
    private static final double ACQUISITION_ANGLE = 30;
    private static final double MAX_POSITION_ANGLE = Math.tan(Math.toRadians(3));
    private static final int MAX_TRACKED_ENTITIES = 128;

    private final AimAssistEvidence evidence = new AimAssistEvidence();
    private boolean configured;
    private boolean previousTick;
    private long lastTick;

    public AimAssist(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onReload(@NotNull ConfigManager config) {
        configured = config.getBooleanElse("AimAssist.enabled", false);
    }

    @Override
    public boolean isApplicable() {
        return player.supportsEndTick();
    }

    @Override
    public boolean isReportOnly() {
        return true;
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (isAsync(event.getPacketType())) return;
        if (!configured || !isEnabled() || isExemptPermission() || player.disableGrim || !player.cameraEntity.isSelf()
                || player.packetStateData.lastPacketWasTeleport || player.getSetbackTeleportUtil().shouldBlockMovement()
                || player.inVehicle() || player.gamemode == GameMode.SPECTATOR || player.gamemode == GameMode.CREATIVE) {
            reset();
            return;
        }
        if (event.getPacketType() != PacketType.Play.Client.CLIENT_TICK_END) return;
        if (event.isCancelled() || !player.isTickingReliablyFor(3) || player.getTransactionPing() > 250) {
            reset();
            return;
        }

        long now = System.nanoTime();
        long gap = now - lastTick;
        boolean reliable = previousTick && gap >= MIN_TICK_GAP && gap <= MAX_TICK_GAP;
        lastTick = now;
        previousTick = true;

        if (!reliable) {
            evidence.reset();
            return;
        }
        Sample target = singleVisibleCandidate();
        if (target == null) {
            evidence.interrupt();
            return;
        }
        var report = evidence.observe(now, target);
        if (report != null) {
            flag("AimAssist: type=" + report.type() + ", episodes=" + report.episodes() + ", duration=" + report.durationMs() + "ms");
        }
    }

    private Sample singleVisibleCandidate() {
        if (player.compensatedEntities.entityMap.size() > MAX_TRACKED_ENTITIES
                || !Float.isFinite(player.yaw) || !Float.isFinite(player.pitch) || Math.abs(player.pitch) > 75) {
            return null;
        }
        double eyeY = player.y + player.getEyeHeight();
        Direction look = new Direction(player.yaw, player.pitch);
        Sample candidate = null;
        for (PacketEntity entity : player.compensatedEntities.entityMap.values()) {
            if (entity.getType() != EntityTypes.PLAYER || entity.isDead || entity.invisible
                    || entity.riding != null || player.uuid.equals(entity.getUuid())) continue;
            var hitbox = entity.getPossibleCollisionBoxes();
            double x = (hitbox.minX + hitbox.maxX) * 0.5;
            double y = (hitbox.minY + hitbox.maxY) * 0.5;
            double z = (hitbox.minZ + hitbox.maxZ) * 0.5;
            double dx = x - player.x;
            double dy = y - eyeY;
            double dz = z - player.z;
            double distanceSquared = dx * dx + dy * dy + dz * dz;
            if (!(distanceSquared > 0.25 && distanceSquared <= MAX_RANGE * MAX_RANGE)) continue;

            Direction bearing = Direction.toward(dx, dy, dz);
            if (look.distanceTo(bearing) > ACQUISITION_ANGLE) continue;
            if (candidate != null) return null;
            var bounds = entity.getPossibleLocationBoxes();
            double uncertainty = Math.hypot(Math.hypot(bounds.maxX - bounds.minX, bounds.maxZ - bounds.minZ),
                    bounds.maxY - bounds.minY) * 0.5;
            if (uncertainty > MAX_POSITION_ANGLE * Math.sqrt(distanceSquared)
                    || Math.abs(bearing.pitch()) > 75
                    || entity.transitionalPose != null) return null;

            candidate = new Sample(entity, look, bearing, x, y, z);
        }
        if (candidate != null && WorldRayTrace.hasClearBlockPath(player,
                new Vector3d(player.x, eyeY, player.z), new Vector3d(candidate.x(), candidate.y(), candidate.z()))) {
            return candidate;
        }
        return null;
    }

    private void reset() {
        if (previousTick) evidence.reset();
        previousTick = false;
    }
}
