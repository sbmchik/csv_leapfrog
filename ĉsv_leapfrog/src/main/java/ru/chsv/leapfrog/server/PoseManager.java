package ru.chsv.leapfrog.server;

import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import ru.chsv.leapfrog.core.PoseType;
import ru.chsv.leapfrog.net.Payloads.PoseSyncS2C;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/** Серверное хранилище поз: кто в какой позе стоит и где. */
public final class PoseManager {
    private static final double MAX_DRIFT_SQR = 0.75 * 0.75;
    private static final int MAX_AIR_TICKS = 10;

    private static final class Entry {
        PoseType type;
        Vec3 anchor;
        int airTicks;

        Entry(PoseType type, Vec3 anchor) {
            this.type = type;
            this.anchor = anchor;
        }
    }

    private static final Map<UUID, Entry> POSES = new HashMap<>();

    private PoseManager() {
    }

    public static PoseType get(ServerPlayer p) {
        Entry e = POSES.get(p.getUUID());
        return e == null ? PoseType.NONE : e.type;
    }

    /** Попытка принять позу (или выйти из неё при {@code NONE}). Возвращает итоговую позу. */
    public static PoseType set(ServerPlayer p, PoseType wanted) {
        if (!wanted.active()) {
            if (POSES.remove(p.getUUID()) != null) {
                broadcast(p, PoseType.NONE);
            }
            return PoseType.NONE;
        }
        if (LeapService.inSession(p)) {
            return get(p);
        }
        if (!canStand(p)) {
            p.displayClientMessage(Component.translatable("message.chsv_leapfrog.pose_fail"), true);
            return get(p);
        }
        Entry e = POSES.get(p.getUUID());
        if (e == null) {
            POSES.put(p.getUUID(), new Entry(wanted, p.position()));
        } else {
            e.type = wanted; // смена O <-> V без переякоривания
        }
        broadcast(p, wanted);
        return wanted;
    }

    private static boolean canStand(ServerPlayer p) {
        return p.onGround()
                && !p.isPassenger()
                && !p.isSwimming()
                && !p.isInWaterOrBubble()
                && !p.isFallFlying()
                && !p.isSleeping()
                && !p.isSpectator()
                && !p.getAbilities().flying
                && p.isAlive();
    }

    public static void clear(ServerPlayer p) {
        if (POSES.remove(p.getUUID()) != null) {
            broadcast(p, PoseType.NONE);
        }
    }

    /** Если игрок ушёл с места, завис в воздухе или упал в воду — он выходит из позы. */
    public static void tick(MinecraftServer server) {
        Iterator<Map.Entry<UUID, Entry>> it = POSES.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, Entry> me = it.next();
            ServerPlayer p = server.getPlayerList().getPlayer(me.getKey());
            if (p == null || !p.isAlive()) {
                it.remove();
                continue;
            }
            Entry e = me.getValue();
            e.airTicks = p.onGround() ? 0 : e.airTicks + 1;
            double dx = p.getX() - e.anchor.x;
            double dz = p.getZ() - e.anchor.z;
            boolean drifted = dx * dx + dz * dz > MAX_DRIFT_SQR;
            if (drifted || e.airTicks > MAX_AIR_TICKS || p.isInWaterOrBubble() || p.isPassenger()) {
                it.remove();
                broadcast(p, PoseType.NONE);
            }
        }
    }

    /** Отправить текущую позу {@code target} конкретному наблюдателю (при начале слежения). */
    public static void sendTo(ServerPlayer viewer, ServerPlayer target) {
        PacketDistributor.sendToPlayer(viewer, new PoseSyncS2C(target.getId(), get(target).id));
    }

    private static void broadcast(ServerPlayer p, PoseType t) {
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(p, new PoseSyncS2C(p.getId(), t.id));
    }
}
