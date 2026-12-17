// This file was designed and is an original check for GrimAC
// Copyright (C) 2021 DefineOutside
//
// This program is free software: you can redistribute it and/or modify
// it under the terms of the GNU General Public License as published by
// the Free Software Foundation, either version 3 of the License, or
// (at your option) any later version.
//
// This program is distributed in the hope that it will be useful,
// but WITHOUT ANY WARRANTY; without even the implied warranty of
// MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
// GNU General Public License for more details.
//
// You should have received a copy of the GNU General Public License
// along with this program.  If not, see <http://www.gnu.org/licenses/>.
package ru.BirkaSQ.checks.impl.combat;

import ac.grim.grimac.api.config.ConfigManager;
import ac.grim.grimac.api.storage.verbose.Verbose;
import ru.BirkaSQ.checks.Check;
import ru.BirkaSQ.checks.CheckData;
import ru.BirkaSQ.checks.type.PacketReceiveListener;
import ru.BirkaSQ.player.GrimPlayer;
import ru.BirkaSQ.utils.collisions.datatypes.SimpleCollisionBox;
import ru.BirkaSQ.utils.data.packetentity.PacketEntity;
import ru.BirkaSQ.utils.data.packetentity.PacketEntitySizeable;
import ru.BirkaSQ.utils.data.packetentity.dragon.PacketEntityEnderDragonPart;
import ru.BirkaSQ.utils.math.Vector3dm;
import ru.BirkaSQ.utils.nmsutil.ReachUtils;
import ru.BirkaSQ.utils.viaversion.ViaVersionUtil;
import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.manager.server.ServerVersion;
import com.github.retrooper.packetevents.protocol.attribute.Attributes;
import com.github.retrooper.packetevents.protocol.component.ComponentTypes;
import com.github.retrooper.packetevents.protocol.component.builtin.item.ItemAttackRange;
import com.github.retrooper.packetevents.protocol.entity.type.EntityType;
import com.github.retrooper.packetevents.protocol.entity.type.EntityTypes;
import com.github.retrooper.packetevents.protocol.item.ItemStack;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.player.ClientVersion;
import com.github.retrooper.packetevents.protocol.player.GameMode;
import com.github.retrooper.packetevents.protocol.player.InteractionHand;
import com.github.retrooper.packetevents.util.Vector3d;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientAttack;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientInteractEntity;
import com.viaversion.viaversion.api.Via;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

// You may not copy the check unless you are licensed under GPL
@CheckData(name = "Reach", stableKey = "grim.combat.reach", description = "Attacked an entity from too far away")
public class Reach extends Check implements PacketReceiveListener {
    private static final Verbose V = Verbose.of("{f64:%.5f} blocks, type={entity}");

    private static final List<EntityType> blacklisted = Arrays.asList(
            EntityTypes.BOAT,
            EntityTypes.CHEST_BOAT,
            EntityTypes.SHULKER);
    private static final CheckResult NONE = new CheckResult(ResultType.NONE, 0, 0, false);
    // Only one flag per reach attack, per entity, per tick.
    // We store position because lastX isn't reliable on teleports.
    private final Int2ObjectMap<InteractionData> playerAttackQueue = new Int2ObjectOpenHashMap<>();
    private final Int2ObjectMap<InteractionData> modernAttackQueue = new Int2ObjectOpenHashMap<>();
    // Read by KillAura during the same packet dispatch, after other checks can cancel it.
    private InteractionData combatAttack;
    private boolean cancelImpossibleHits;
    private double threshold;
    private double cancelBuffer; // For the next 4 hits after using reach, we aggressively cancel reach

    public Reach(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketReceive(final PacketReceiveEvent event) {
        combatAttack = null;
        if (!player.disableGrim && event.getPacketType() == PacketType.Play.Client.ATTACK) {
            WrapperPlayClientAttack packet = new WrapperPlayClientAttack(event);
            onInteract(event, packet.getEntityId(), InteractionHand.MAIN_HAND, true);
        }

        if (!player.disableGrim && event.getPacketType() == PacketType.Play.Client.INTERACT_ENTITY) {
            WrapperPlayClientInteractEntity packet = new WrapperPlayClientInteractEntity(event);
            boolean attack = packet.getAction() == WrapperPlayClientInteractEntity.InteractAction.ATTACK;
            onInteract(event, packet.getEntityId(), attack ? InteractionHand.MAIN_HAND : packet.getHand(), attack);
        }

        // If the player set their look, or we know they have a new tick
        if (isUpdate(event.getPacketType())) {
            tickBetterReachCheckWithAngle(false, false);
        }
    }

    private void onInteract(PacketReceiveEvent event, int entityId, InteractionHand hand, boolean attack) {
        // Don't let the player teleport to bypass reach
        if (player.getSetbackTeleportUtil().shouldBlockMovement()) {
            event.setCancelled(true);
            player.onPacketCancel();
            return;
        }

        PacketEntity entity = player.compensatedEntities.entityMap.get(entityId);
        // Stop people from freezing transactions before an entity spawns to bypass reach
        // TODO: implement dragon parts?
        if (entity == null || entity instanceof PacketEntityEnderDragonPart) {
            // Only cancel if and only if we are tracking this entity
            // This is because we don't track paintings.
            if (shouldModifyPackets() && player.compensatedEntities.serverPositionsMap.containsKey(entityId)) {
                event.setCancelled(true);
                player.onPacketCancel();
            }
            return;
        }

        // Dead entities cause false flags (https://github.com/GrimAnticheat/Grim/issues/546)
        if (entity.isDead) return;

        // TODO: Remove when in front of via
        if (entity.getType() == EntityTypes.ARMOR_STAND && player.getClientVersion().isOlderThan(ClientVersion.V_1_8))
            return;
        // Prevents Happy Ghast Reach false on 1.21.6+ servers with ViaBackwards set up
        if (entity.getType() == EntityTypes.HAPPY_GHAST && player.getClientVersion().isOlderThan(ClientVersion.V_1_21_6))
            return;
        if (player.gamemode == GameMode.CREATIVE || player.gamemode == GameMode.SPECTATOR)
            return;
        if (player.inVehicle()) return;
        if (entity.riding != null) return;

        ItemStack currentStack = player.inventory.getItemInHand(hand);
        ItemStack startStack = player.inventory.getStartOfTickStack();

        boolean hasRange = false;
        float maxReach = 0f;
        float hitboxMargin = 0f;
        Vector3dm attackRangeMovement = null;

        boolean clientAttackRangeExists = player.getClientVersion().isNewerThanOrEquals(ClientVersion.V_1_21_11);
        boolean clientAndServerAgrees = clientAttackRangeExists && ATTACK_RANGE_COMPONENT_EXISTS;

        boolean viaVersionAvailable = false;
        if (USE_1_8_HITBOX_MARGIN && ViaVersionUtil.isAvailable) {
            viaVersionAvailable = Via.getConfig().getValues().containsKey("use-1_8-hitbox-margin") && Via.getConfig().use1_8HitboxMargin();
        }

        boolean clientAndViaVersion = clientAttackRangeExists && viaVersionAvailable;
        if (clientAndServerAgrees || clientAndViaVersion) {
            ItemAttackRange startRange = startStack.getComponentOr(ComponentTypes.ATTACK_RANGE, null);
            ItemAttackRange currentRange = currentStack.getComponentOr(ComponentTypes.ATTACK_RANGE, null);

            if (clientAndViaVersion) {
                if (startStack != ItemStack.EMPTY) {
                    startRange = new ItemAttackRange(0F, 3F, 0F, 4F, 0.1F, 1F);
                }

                if (currentStack != ItemStack.EMPTY) {
                    currentRange = new ItemAttackRange(0F, 3F, 0F, 4F, 0.1F, 1F);
                }
            }

            // If the start stack has no range component, the client defaults to vanilla reach behavior,
            // regardless of what the current stack is (No Range -> X = No Range used).
            if (startRange != null) {
                hasRange = true;
                if (currentRange == null) {
                    // Range (Start) -> No Range (Current)
                    // Client logic uses Start Range, including the attack_range movement projection.
                    if (!clientAndViaVersion) {
                        attackRangeMovement = player.clientVelocity.clone();
                    }
                    maxReach = startRange.getMaxRange();
                    hitboxMargin = startRange.getHitboxMargin();
                } else {
                    // Range (Start) -> Range (Current)
                    // Client logic requires satisfying BOTH constraints
                    maxReach = Math.min(startRange.getMaxRange(), currentRange.getMaxRange());
                    hitboxMargin = Math.min(startRange.getHitboxMargin(), currentRange.getHitboxMargin());
                }
            }
        }

        boolean tooManyAttacks = playerAttackQueue.size() + modernAttackQueue.size() > 10;
        if (!tooManyAttacks) {
            boolean modernPvp = attack && entity.getType() == EntityTypes.PLAYER && player.supportsEndTick();
            PvpSnapshot snapshot = modernPvp ? new PvpSnapshot(entity, getTargetBox(entity), player.getPossibleEyeHeights().clone(),
                    player.yaw, player.pitch, System.nanoTime()) : null;
            InteractionData interaction = new InteractionData(entityId, player.x, player.y, player.z,
                    hasRange, maxReach, hitboxMargin, attackRangeMovement, snapshot);
            (modernPvp ? modernAttackQueue : playerAttackQueue).put(entityId, interaction);
            if (attack && entity.getType() == EntityTypes.PLAYER) combatAttack = interaction; // Queue for next tick for very precise check
        }

        boolean knownInvalid = attackRangeMovement == null && isKnownInvalid(entity, hasRange, maxReach, hitboxMargin);

        if ((shouldModifyPackets() && cancelImpossibleHits && knownInvalid) || tooManyAttacks) {
            event.setCancelled(true);
            player.onPacketCancel();
            combatAttack = null;
        }
    }

    InteractionData combatAttack() {
        return combatAttack;
    }

    ResultType combatGeometry(PacketEntity target, InteractionData attack) {
        return geometry(target, attack, false, null).type();
    }

    // This method finds the most optimal point at which the user should be aiming at
    // and then measures the distance between the player's eyes and this target point
    //
    // It will not cancel every invalid attack but should cancel 3.05+ or so in real-time
    // Let the post look check measure the distance, as it will always return equal or higher
    // than this method.  If this method flags, the other method WILL flag.
    //
    // Meaning that the other check should be the only one that flags.
    private boolean isKnownInvalid(PacketEntity reachEntity, boolean hasAttackRange, float itemMaxReach, float itemHitboxMargin) {
        // If the entity doesn't exist, or if it is exempt, or if it is dead
        if ((blacklisted.contains(reachEntity.getType()) || !reachEntity.isLivingEntity) && reachEntity.getType() != EntityTypes.END_CRYSTAL)
            return false; // exempt

        if (player.gamemode == GameMode.CREATIVE || player.gamemode == GameMode.SPECTATOR)
            return false;
        if (player.inVehicle()) return false;

        // Filter out what we assume to be cheats
        if (cancelBuffer != 0 && !(player.supportsEndTick() && reachEntity.getType() == EntityTypes.PLAYER)) {
            CheckResult result = checkReach(reachEntity, player.x, player.y, player.z, hasAttackRange, itemMaxReach, itemHitboxMargin, null, true, true, null, null);
            return result.isFlag();
        } else {
            SimpleCollisionBox targetBox = getTargetBox(reachEntity);

            double maxReach = applyReachModifiers(targetBox, hasAttackRange, itemMaxReach, itemHitboxMargin, !player.packetStateData.didLastMovementIncludePosition);
            return ReachUtils.getMinReachToBox(player, targetBox) > maxReach;
        }
    }

    void discardCombatAttack(InteractionData attack) {
        if (modernAttackQueue.get(attack.entityId) == attack) modernAttackQueue.remove(attack.entityId);
        if (combatAttack == attack) combatAttack = null;
    }

    void finishPvpTick(boolean reliable) {
        tickBetterReachCheckWithAngle(true, reliable);
    }

    private CheckResult geometry(PacketEntity target, InteractionData attack, boolean updateBuffer, List<AttackRay> rays) {
        return checkReach(target, attack.x, attack.y, attack.z, attack.hasAttackRange,
                attack.maxReach, attack.hitboxMargin, attack.attackRangeMovement, false, updateBuffer, attack.pvp, rays);
    }

    List<AttackRay> immediateWallPaths(PacketEntity target, InteractionData attack) {
        List<AttackRay> rays = new ArrayList<>();
        return geometry(target, attack, false, rays).type == ResultType.NONE ? rays : List.of();
    }

    SimpleCollisionBox wallProofBox(InteractionData attack) {
        SimpleCollisionBox box = attack.pvp.box.copy();
        applyReachModifiers(box, attack.hasAttackRange, attack.maxReach, attack.hitboxMargin, true);
        box.expand(0.05);
        return box;
    }

    private void tickBetterReachCheckWithAngle(boolean modernPvp, boolean reliable) {
        var iterator = (modernPvp ? modernAttackQueue : playerAttackQueue).int2ObjectEntrySet().iterator();
        while (iterator.hasNext()) {
            var entry = iterator.next();
            InteractionData attack = entry.getValue();
            iterator.remove();
            PacketEntity target = player.compensatedEntities.entityMap.get(attack.entityId);
            if (target == null) continue;
            if (modernPvp && (!reliable || target != attack.pvp.target
                    || target.isDead || target.riding != null
                    || System.nanoTime() - attack.pvp.now > 250_000_000L)) continue;

            WallHit walls = modernPvp ? player.checkManager.get(WallHit.class) : null;
            List<AttackRay> rays = walls != null && walls.hasSnapshot(attack) ? new ArrayList<>() : null;
            CheckResult result = geometry(target, attack, true, rays);
            switch (result.type) {
                case REACH -> flag(
                        V.write(verbose()).f64(result.minDistance).uint(Math.max(0, target.getType().getId(PacketEvents.getAPI().getServerManager().getVersion().toClientVersion()))),
                        () -> {
                            String added = ", type=" + target.getType().getName().getKey();
                            if (target instanceof PacketEntitySizeable sizeable) added += ", size=" + sizeable.size;
                            return result.verbose() + added;
                        });
                case HITBOX -> {
                    String added = "type=" + target.getType().getName().getKey();
                    if (modernPvp) {
                        added += String.format(java.util.Locale.ROOT, ", nearest=%.3f, reach=%.3f, rays=%d",
                                result.nearest, result.reach, result.rays);
                    }
                    player.checkManager.get(Hitboxes.class).flag(added);
                }
                case NONE -> {
                    if (rays != null) walls.inspect(attack, rays);
                }
                case UNKNOWN -> {}
            }
        }
    }

    @NotNull
    private CheckResult checkReach(PacketEntity reachEntity, double x, double y, double z, boolean hasAttackRange, float itemMaxReach, float itemHitboxMargin, Vector3dm attackRangeMovement, boolean isPrediction, boolean updateBuffer, PvpSnapshot snapshot, List<AttackRay> paths) {
        SimpleCollisionBox targetBox = getTargetBox(reachEntity);
        if (snapshot != null) targetBox.encompass(snapshot.box);

        double movementAllowance = attackRangeMovement == null ? 0 : getAttackRangeMovementAllowance(attackRangeMovement);
        double maxReach = applyReachModifiers(targetBox, hasAttackRange, itemMaxReach, itemHitboxMargin, !player.packetStateData.didLastLastMovementIncludePosition) + movementAllowance;
        double minDistance = Double.MAX_VALUE;

        // https://bugs.mojang.com/browse/MC-67665
        List<Vector3dm> possibleLookDirs = new ArrayList<>(Collections.singletonList(ReachUtils.getLook(player, player.yaw, player.pitch)));

        // If we are a tick behind, we don't know their next look so don't bother doing this
        if (!isPrediction) {
            // 1.7 players do not have any of these issues! They are always on the latest look vector
            if (player.getClientVersion().isNewerThanOrEquals(ClientVersion.V_1_8)) {
                possibleLookDirs.add(ReachUtils.getLook(player, player.lastYaw, player.pitch));

                // 1.9+ players could be a tick behind because we don't get skipped ticks
                if (player.getClientVersion().isNewerThanOrEquals(ClientVersion.V_1_9)) {
                    possibleLookDirs.add(ReachUtils.getLook(player, player.lastYaw, player.lastPitch));
                }
            }
        }

        if (snapshot != null) possibleLookDirs.add(ReachUtils.getLook(player, snapshot.yaw, snapshot.pitch));

        // +3 would be 3 + 3 = 6, which is the pre-1.20.5 behaviour, preventing "Missed Hitbox"
        final double distance = maxReach + 3;

        final double[] possibleEyeHeights = snapshot == null ? player.getPossibleEyeHeights()
                : java.util.stream.DoubleStream.concat(Arrays.stream(snapshot.eyes), Arrays.stream(player.getPossibleEyeHeights()))
                        .distinct().toArray();
        int rayCount = 0;
        for (Vector3dm lookVec : possibleLookDirs) {
            lookVec.multiply(distance);

            for (double eye : possibleEyeHeights) {
                rayCount++;
                final Vector3d eyePos = new Vector3d(x, y + eye, z);
                Vector3d endReachPos = eyePos.add(lookVec.getX(), lookVec.getY(), lookVec.getZ());

                Vector3d intercept = ReachUtils.calculateIntercept(targetBox, eyePos, endReachPos).first();

                if (ReachUtils.isVecInside(targetBox, eyePos)) {
                    minDistance = 0;
                    if (paths != null) paths.add(new AttackRay(eyePos, eyePos));
                    break;
                }

                if (intercept != null) {
                    double hitDistance = eyePos.distance(intercept);
                    minDistance = Math.min(hitDistance, minDistance);
                    if (paths != null && CombatGeometry.isInReach(hitDistance, maxReach)) {
                        paths.add(new AttackRay(eyePos, intercept));
                    }
                }
            }
        }

        if (snapshot != null) {
            double nearest = nearestDistance(targetBox, x, y, z, possibleEyeHeights);
            var outcome = CombatGeometry.classify(nearest, minDistance == Double.MAX_VALUE
                    ? Double.POSITIVE_INFINITY : minDistance, maxReach, rayCount);
            ResultType type = switch (outcome) {
                case UNKNOWN -> ResultType.UNKNOWN;
                case REACH -> ResultType.REACH;
                case HITBOX -> ResultType.HITBOX;
                case OPEN -> ResultType.NONE;
            };
            if (updateBuffer && type != ResultType.UNKNOWN) {
                cancelBuffer = type == ResultType.NONE ? Math.max(0, cancelBuffer - 0.25) : 1;
            }
            return new CheckResult(type, Double.isFinite(minDistance) && minDistance != Double.MAX_VALUE
                    ? minDistance : nearest, movementAllowance, attackRangeMovement != null, nearest, maxReach, rayCount);
        }

        // if the entity is not exempt and the entity is alive
        if ((!blacklisted.contains(reachEntity.getType()) && reachEntity.isLivingEntity) || reachEntity.getType() == EntityTypes.END_CRYSTAL) {
            if (minDistance == Double.MAX_VALUE) {
                if (updateBuffer) {
                    cancelBuffer = 1;
                } else if (nearestDistance(targetBox, x, y, z, possibleEyeHeights) > maxReach) {
                    return new CheckResult(ResultType.REACH, 0, movementAllowance, attackRangeMovement != null);
                }
                return new CheckResult(ResultType.HITBOX, 0, 0, false);
            } else if (minDistance > maxReach) {
                if (updateBuffer) cancelBuffer = 1;
                return new CheckResult(ResultType.REACH, minDistance, movementAllowance, attackRangeMovement != null);
            } else if (updateBuffer) {
                cancelBuffer = Math.max(0, cancelBuffer - 0.25);
            }
        }

        return NONE;
    }

    private static double nearestDistance(SimpleCollisionBox box, double x, double y, double z, double[] heights) {
        double dx = Math.max(0, Math.max(box.minX - x, x - box.maxX));
        double dz = Math.max(0, Math.max(box.minZ - z, z - box.maxZ));
        double best = Double.POSITIVE_INFINITY;
        for (double height : heights) {
            double eye = y + height;
            double dy = Math.max(0, Math.max(box.minY - eye, eye - box.maxY));
            best = Math.min(best, dx * dx + dy * dy + dz * dz);
        }
        return Math.sqrt(best);
    }

    private SimpleCollisionBox getTargetBox(PacketEntity reachEntity) {
        if (reachEntity.getType() == EntityTypes.END_CRYSTAL) { // Hardcode end crystal box
            return new SimpleCollisionBox(reachEntity.trackedServerPosition.getPos().subtract(1, 0, 1), reachEntity.trackedServerPosition.getPos().add(1, 2, 1));
        }
        return reachEntity.getPossibleCollisionBoxes();
    }

    private double getAttackRangeMovementAllowance(Vector3dm attackRangeMovement) {
        if (attackRangeMovement.lengthSquared() == 0) {
            return 0;
        }

        return getForwardMovement(attackRangeMovement, player.yaw, player.pitch);
    }

    private double getForwardMovement(Vector3dm movement, float yaw, float pitch) {
        return Math.max(0, movement.dot(ReachUtils.getLook(player, yaw, pitch)));
    }

    private static final boolean ATTACK_RANGE_COMPONENT_EXISTS = PacketEvents.getAPI().getServerManager().getVersion().isNewerThanOrEquals(ServerVersion.V_1_21_11);
    private static final boolean USE_1_8_HITBOX_MARGIN = PacketEvents.getAPI().getServerManager().getVersion().isOlderThanOrEquals(ServerVersion.V_1_8_8);

    private double applyReachModifiers(SimpleCollisionBox targetBox, boolean hasAttackRange, float itemMaxReach, float itemHitboxMargin, boolean giveMovementThreshold) {
        double maxReach;
        double hitboxMargin = threshold;

        if (hasAttackRange) {
            maxReach = itemMaxReach;
            hitboxMargin += itemHitboxMargin;
        } else {
            maxReach = player.compensatedEntities.self.getAttributeValue(Attributes.ENTITY_INTERACTION_RANGE);
            // 1.7 and 1.8 players get a bit of extra hitbox (this is why you should use 1.8 on cross version servers)
            // Yes, this is vanilla and not uncertainty.  All reach checks have this or they are wrong.
            if (player.getClientVersion().isOlderThan(ClientVersion.V_1_9)) {
                hitboxMargin += 0.1f;
            }
        }

        // This is better than adding to the reach, as 0.03 can cause a player to miss their target
        // Adds some more than 0.03 uncertainty in some cases, but a good trade off for simplicity
        //
        // Just give the uncertainty on 1.9+ clients as we have no way of knowing whether they had 0.03 movement
        // However, on 1.21.2+ we do know if they had 0.03 movement
        if (giveMovementThreshold || player.canSkipTicks()) {
            hitboxMargin += player.getMovementThreshold();
        }

        targetBox.expand(hitboxMargin);

        return maxReach;
    }

    @Override
    public void onReload(@NotNull ConfigManager config) {
        this.cancelImpossibleHits = config.getBooleanElse("Reach.block-impossible-hits", true);
        this.threshold = config.getDoubleElse("Reach.threshold", 0.0005);
    }

    enum ResultType {
        REACH, HITBOX, NONE, UNKNOWN
    }

    private record CheckResult(ResultType type, double minDistance, double extraMovement, boolean hasExtraMovement,
                               double nearest, double reach, int rays) {
        private CheckResult(ResultType type, double minDistance, double extraMovement, boolean hasExtraMovement) {
            this(type, minDistance, extraMovement, hasExtraMovement, 0, 0, 0);
        }

        public boolean isFlag() {
            return type != ResultType.NONE;
        }

        public String verbose() {
            if (type != ResultType.REACH) {
                return "";
            }

            String verbose = String.format("%.5f", minDistance) + " blocks";
            if (hasExtraMovement) {
                verbose += String.format(", extraMovement=%.5f", extraMovement);
            }
            return verbose;
        }
    }

    record InteractionData(int entityId, double x, double y, double z, boolean hasAttackRange,
                                   float maxReach, float hitboxMargin, Vector3dm attackRangeMovement, PvpSnapshot pvp) {}

    record PvpSnapshot(PacketEntity target, SimpleCollisionBox box, double[] eyes, float yaw, float pitch, long now) {}

    record AttackRay(Vector3d eye, Vector3d hit) {}
}
