package ru.BirkaSQ.checks.impl.combat;

import ru.BirkaSQ.checks.Check;
import ru.BirkaSQ.checks.type.PacketReceiveListener;
import ru.BirkaSQ.player.GrimPlayer;
import ru.BirkaSQ.utils.data.packetentity.PacketEntity;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.entity.type.EntityTypes;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.player.GameMode;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientAttack;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientInteractEntity;

import java.util.Locale;

abstract class AttackTimingCheck extends Check implements PacketReceiveListener {
    private final AttackTimingWindow timing;

    protected AttackTimingCheck(GrimPlayer player, int windowSize) {
        super(player);
        timing = new AttackTimingWindow(windowSize);
    }

    @Override
    public final void onPacketReceive(PacketReceiveEvent event) {
        if (!isEnabled() || !player.isExperimentalChecks() || player.disableGrim || isExemptPermission()
                || player.gamemode == GameMode.CREATIVE || player.gamemode == GameMode.SPECTATOR
                || player.inVehicle() || !player.isTickingReliablyFor(3)) {
            timing.reset();
            return;
        }

        int targetId;
        if (event.getPacketType() == PacketType.Play.Client.ATTACK) {
            targetId = new WrapperPlayClientAttack(event).getEntityId();
        } else if (event.getPacketType() == PacketType.Play.Client.INTERACT_ENTITY) {
            WrapperPlayClientInteractEntity packet = new WrapperPlayClientInteractEntity(event);
            if (packet.getAction() != WrapperPlayClientInteractEntity.InteractAction.ATTACK) return;
            targetId = packet.getEntityId();
        } else {
            return;
        }

        PacketEntity target = player.compensatedEntities.entityMap.get(targetId);
        if (event.isCancelled() || target == null || target.getType() != EntityTypes.PLAYER || target.isDead) {
            timing.reset();
            return;
        }

        AttackTimingWindow.Sample sample = timing.record(System.nanoTime(), this::matches);
        if (sample != null) {
            flag(String.format(Locale.ROOT, "attacks/s=%.1f, spread=%.1fms",
                    sample.attacksPerSecond(), (sample.maxNanos() - sample.minNanos()) / 1_000_000.0));
        }
    }

    protected abstract boolean matches(AttackTimingWindow.Sample sample);
}
