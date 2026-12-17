package ru.BirkaSQ.checks.impl.combat;

import ac.grim.grimac.api.config.ConfigManager;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.player.GameMode;
import com.github.retrooper.packetevents.protocol.world.states.WrappedBlockState;
import com.github.retrooper.packetevents.protocol.world.states.type.StateTypes;
import com.github.retrooper.packetevents.util.Vector3d;
import com.github.retrooper.packetevents.util.Vector3i;
import org.jetbrains.annotations.NotNull;
import ru.BirkaSQ.checks.Check;
import ru.BirkaSQ.checks.CheckData;
import ru.BirkaSQ.checks.type.PacketReceiveListener;
import ru.BirkaSQ.player.GrimPlayer;
import ru.BirkaSQ.utils.collisions.HitboxData;
import ru.BirkaSQ.utils.collisions.datatypes.SimpleCollisionBox;
import ru.BirkaSQ.utils.data.HitData;
import ru.BirkaSQ.utils.latency.CombatWorldChanges;
import ru.BirkaSQ.utils.math.Vector3dm;
import ru.BirkaSQ.utils.nmsutil.ReachUtils;
import ru.BirkaSQ.utils.nmsutil.WorldRayTrace;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;

@CheckData(name = "WallHit", stableKey = "banticheat.combat.wall_hit",
        description = "Attacked a player through a stable block obstruction", setback = -1)
public final class WallHit extends Check implements PacketReceiveListener {
    private static final long MAX_TICK_GAP = TimeUnit.MILLISECONDS.toNanos(250);
    private static final long MIN_TICK_GAP = TimeUnit.MILLISECONDS.toNanos(5);
    private static final long BURST = TimeUnit.SECONDS.toNanos(5);
    private static final long COOLDOWN = TimeUnit.SECONDS.toNanos(10);
    private static final int SNAPSHOT_RADIUS = 9;

    private final Map<Integer, Snapshot> snapshots = new HashMap<>();
    private final ArrayDeque<Long> hits = new ArrayDeque<>(3);
    private boolean configured;
    private boolean cancelConfirmed;
    private boolean previousTick;
    private boolean reported;
    private long lastTick;
    private long lastReport;

    public WallHit(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onReload(@NotNull ConfigManager config) {
        configured = config.getBooleanElse("WallHit.enabled", false);
        cancelConfirmed = config.getBooleanElse("WallHit.cancel-confirmed-hits", false);
        player.compensatedWorld.combatWorldChanges.configure(configured && player.supportsEndTick(),
                player.lastTransactionSent.get() + 2, System.nanoTime());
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
        Reach reach = player.checkManager.get(Reach.class);
        long now = System.nanoTime();
        if (!reliablePlayer()) {
            reach.finishPvpTick(false);
            snapshots.clear();
            hits.clear();
            previousTick = false;
            return;
        }
        if (event.getPacketType() == PacketType.Play.Client.CLIENT_TICK_END) {
            long gap = now - lastTick;
            boolean reliable = previousTick && !event.isCancelled() && gap >= MIN_TICK_GAP && gap <= MAX_TICK_GAP;
            reach.finishPvpTick(reliable);
            if (!reliable) hits.clear();
            snapshots.clear();
            lastTick = now;
            previousTick = !event.isCancelled();
            return;
        }

        Reach.InteractionData attack = reach.combatAttack();
        if (attack == null || attack.pvp() == null) return;
        snapshots.remove(attack.entityId());
        if (event.isCancelled()) {
            reach.discardCombatAttack(attack);
            return;
        }
        if (!active() || !previousTick || now - lastTick > MAX_TICK_GAP || attack.attackRangeMovement() != null
                || player.compensatedWorld.hasCombatBlockPredictions()) return;

        Snapshot snapshot = snapshot(attack, now);
        if (snapshot == null) return;
        snapshots.put(attack.entityId(), snapshot);
        if (!cancelConfirmed || !shouldModifyPackets() || !confirmedTarget(attack)) return;

        List<Reach.AttackRay> rays = reach.immediateWallPaths(attack.pvp().target(), attack);
        Obstruction obstruction = allBlocked(rays);
        if (obstruction == null || !stableFullBlock(attack, obstruction)
                || !worldUnchanged(snapshot, System.nanoTime())) return;

        record(obstruction, rays.size(), now, true);
        event.setCancelled(true);
        player.onPacketCancel();
        reach.discardCombatAttack(attack);
        snapshots.remove(attack.entityId());
    }

    boolean hasSnapshot(Reach.InteractionData attack) {
        Snapshot snapshot = snapshots.get(attack.entityId());
        return active() && snapshot != null && snapshot.attack == attack
                && worldUnchanged(snapshot, System.nanoTime());
    }

    void inspect(Reach.InteractionData attack, List<Reach.AttackRay> rays) {
        if (!hasSnapshot(attack)) return;
        Snapshot snapshot = snapshots.get(attack.entityId());
        Obstruction obstruction = allBlocked(rays);
        if (obstruction != null && worldUnchanged(snapshot, System.nanoTime())) {
            record(obstruction, rays.size(), System.nanoTime(), false);
        }
    }

    private boolean active() {
        return configured && isEnabled() && !isExemptPermission();
    }

    private boolean reliablePlayer() {
        return !player.disableGrim && !player.packetStateData.lastPacketWasTeleport
                && !player.getSetbackTeleportUtil().shouldBlockMovement()
                && player.isTickingReliablyFor(3) && player.getTransactionPing() <= 250
                && !player.inVehicle() && player.gamemode != GameMode.CREATIVE && player.gamemode != GameMode.SPECTATOR;
    }

    private Snapshot snapshot(Reach.InteractionData attack, long now) {
        int baseX = (int) Math.floor(attack.x());
        int baseZ = (int) Math.floor(attack.z());
        var chunks = new ArrayList<ChunkStamp>(9);
        for (int x = (baseX - SNAPSHOT_RADIUS) >> 4; x <= (baseX + SNAPSHOT_RADIUS) >> 4; x++) {
            for (int z = (baseZ - SNAPSHOT_RADIUS) >> 4; z <= (baseZ + SNAPSHOT_RADIUS) >> 4; z++) {
                if (!player.compensatedWorld.isChunkLoaded(x, z)) return null;
                var stamp = player.compensatedWorld.combatWorldChanges.stamp(x, z, player.lastTransactionReceived.get(), now);
                if (stamp == null) return null;
                chunks.add(new ChunkStamp(x, z, stamp));
            }
        }
        return new Snapshot(attack, chunks);
    }

    private boolean worldUnchanged(Snapshot snapshot, long now) {
        if (player.compensatedWorld.hasCombatBlockPredictions()) return false;
        int ack = player.lastTransactionReceived.get();
        for (ChunkStamp chunk : snapshot.chunks) {
            if (!player.compensatedWorld.isChunkLoaded(chunk.x, chunk.z)
                    || !chunk.stamp.equals(player.compensatedWorld.combatWorldChanges.stamp(chunk.x, chunk.z, ack, now))) {
                return false;
            }
        }
        return true;
    }

    private Obstruction allBlocked(List<Reach.AttackRay> rays) {
        Obstruction representative = null;
        for (Reach.AttackRay ray : rays) {
            double length = ray.hit().distance(ray.eye());
            if (!Double.isFinite(length) || length < CombatGeometry.EPSILON || length > SNAPSHOT_RADIUS - 1) return null;
            Obstruction obstruction = firstBlock(ray, length);
            if (obstruction == null) return null; // Clear or unknown is enough to withhold the finding.
            if (representative == null || obstruction.distance < representative.distance) representative = obstruction;
        }
        return representative;
    }

    private Obstruction firstBlock(Reach.AttackRay ray, double length) {
        var boxes = new ArrayList<SimpleCollisionBox>();
        HitData hit = WorldRayTrace.traverseBlocks(player, ray.eye(), ray.hit(), (block, pos) -> {
            HitData own = intersectBlock(ray, block, pos, boxes, length);
            if (own != null) return own;

            // Fences and walls have selection shapes that can extend above their own voxel.
            var below = new Vector3i(pos.getX(), pos.getY() - 1, pos.getZ());
            return intersectBlock(ray, player.compensatedWorld.getBlock(below.getX(), below.getY(), below.getZ()),
                    below, boxes, length);
        });
        if (hit == null || hit.blockHitLocation() == null) return null;
        double distance = hit.blockHitLocation().toVector3d().distance(ray.eye());
        return new Obstruction(hit.position(), hit.state(), distance);
    }

    private HitData intersectBlock(Reach.AttackRay ray, WrappedBlockState state, Vector3i pos,
                                   List<SimpleCollisionBox> boxes, double length) {
        if (state.getType().isAir()) return null;
        boxes.clear();
        HitboxData.getBlockHitbox(player, null, player.getClientVersion(), state, false,
                pos.getX(), pos.getY(), pos.getZ()).downCast(boxes);
        Vector3d nearest = null;
        double distance = length;
        for (SimpleCollisionBox box : boxes) {
            if (ReachUtils.isVecInside(box, ray.eye())) return new HitData(pos, null, null, state);
            var point = ReachUtils.calculateIntercept(box, ray.eye(), ray.hit()).first();
            if (point == null) continue;
            double candidate = point.distance(ray.eye());
            if (candidate <= CombatGeometry.EPSILON || Math.abs(candidate - length) <= CombatGeometry.EPSILON) {
                return new HitData(pos, null, null, state);
            }
            if (candidate < distance) {
                distance = candidate;
                nearest = point;
            }
        }
        return nearest == null ? null : new HitData(pos, Vector3dm.from(nearest), null, state);
    }

    private boolean confirmedTarget(Reach.InteractionData attack) {
        int ack = player.lastTransactionReceived.get();
        if (ack == 0 || ack != player.lastTransactionSent.get()) return false;
        var tracked = player.compensatedEntities.serverPositionsMap.get(attack.entityId());
        var position = attack.pvp().target().getPossibleLocationBoxes();
        return tracked != null && tracked.getLastTransactionHung() <= ack
                && inside(tracked.getX(), position.minX, position.maxX)
                && inside(tracked.getY(), position.minY, position.maxY)
                && inside(tracked.getZ(), position.minZ, position.maxZ);
    }

    private static boolean inside(double value, double min, double max) {
        return value >= min - CombatGeometry.EPSILON && value <= max + CombatGeometry.EPSILON;
    }

    private boolean stableFullBlock(Reach.InteractionData attack, Obstruction obstruction) {
        var type = obstruction.state.getType();
        // Keep cancellation more conservative than reporting, especially for custom or partial shapes.
        if (type != StateTypes.STONE && type != StateTypes.COBBLESTONE && type != StateTypes.OBSIDIAN
                && type != StateTypes.BEDROCK && type != StateTypes.DIRT) return false;

        var pos = obstruction.position;
        var target = player.checkManager.get(Reach.class).wallProofBox(attack);
        double[] targetMin = {target.minX, target.minY, target.minZ};
        double[] targetMax = {target.maxX, target.maxY, target.maxZ};
        double[] faceMin = {pos.getX(), pos.getY(), pos.getZ()};
        double[] faceMax = {pos.getX() + 1, pos.getY() + 1, pos.getZ() + 1};
        double[] eyes = attack.pvp().eyes();
        if (eyes.length == 0) return false;
        for (int axis = 0; axis < 3; axis++) {
            if (coversFromEveryEye(attack, eyes, targetMin, targetMax, axis, faceMin[axis], faceMin, faceMax)
                    || coversFromEveryEye(attack, eyes, targetMin, targetMax, axis, faceMax[axis], faceMin, faceMax)) {
                return true;
            }
        }
        return false;
    }

    private static boolean coversFromEveryEye(Reach.InteractionData attack, double[] heights, double[] targetMin,
                                               double[] targetMax, int axis, double plane, double[] min, double[] max) {
        for (double height : heights) {
            for (int corner = 0; corner < 8; corner++) {
                double[] eye = {attack.x() + ((corner & 1) == 0 ? -0.05 : 0.05),
                        attack.y() + height + ((corner & 2) == 0 ? -0.05 : 0.05),
                        attack.z() + ((corner & 4) == 0 ? -0.05 : 0.05)};
                if (!CombatGeometry.covers(eye, targetMin, targetMax, axis, plane, min, max)) return false;
            }
        }
        return true;
    }

    private void record(Obstruction obstruction, int rays, long now, boolean cancelled) {
        while (!hits.isEmpty() && now - hits.getFirst() > BURST) hits.removeFirst();
        if (hits.size() == 3) hits.removeFirst();
        hits.addLast(now);
        if (hits.size() < 3 || reported && now - lastReport < COOLDOWN) return;

        if (flag(String.format(Locale.ROOT, "block=%s, distance=%.3f, blocked-rays=%d, attacks=3, cancelled=%s",
                obstruction.state.getType().getName(), obstruction.distance, rays, cancelled))) {
            hits.clear();
            reported = true;
            lastReport = now;
        }
    }

    private record ChunkStamp(int x, int z, CombatWorldChanges.Stamp stamp) {}
    private record Snapshot(Reach.InteractionData attack, List<ChunkStamp> chunks) {}
    private record Obstruction(Vector3i position, WrappedBlockState state, double distance) {}
}
