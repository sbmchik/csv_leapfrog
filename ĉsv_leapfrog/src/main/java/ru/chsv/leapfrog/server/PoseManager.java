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
    /** Насколько можно сместиться от места, где встал, не выйдя из позы (блоки). */
    private static final double MAX_DRIFT_SQR = 0.9 * 0.9;
    private static final int MAX_AIR_TICKS = 10;
    /** После постановки в позу игрок ещё «доезжает» по инерции: якорь это время едет за ним. */
    private static final int SETTLE_TICKS = 20;
    /** Сколько тиков ждём, пока прыгавший приземлится, прежде чем встать в позу после чехарды. */
    private static final int PENDING_TICKS = 40;

    private static final class Entry {
        PoseType type;
        Vec3 anchor;
        int airTicks;
        long settleUntil;

        Entry(PoseType type, Vec3 anchor, long settleUntil) {
            this.type = type;
            this.anchor = anchor;
            this.settleUntil = settleUntil;
        }
    }

    private record Pending(PoseType type, long expire) {
    }

    private static final Map<UUID, Entry> POSES = new HashMap<>();
    private static final Map<UUID, Pending> PENDING = new HashMap<>();

    private PoseManager() {
    }

    public static PoseType get(ServerPlayer p) {
        Entry e = POSES.get(p.getUUID());
        return e == null ? PoseType.NONE : e.type;
    }

    /** Попытка принять позу (или выйти из неё при {@code NONE}). Возвращает итоговую позу. */
    public static PoseType set(ServerPlayer p, PoseType wanted) {
        return set(p, wanted, true);
    }

    private static PoseType set(ServerPlayer p, PoseType wanted, boolean notify) {
        PENDING.remove(p.getUUID());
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
            if (notify) {
                p.displayClientMessage(Component.translatable("message.chsv_leapfrog.pose_fail"), true);
            }
            return get(p);
        }
        long now = p.level().getGameTime();
        Entry e = POSES.get(p.getUUID());
        if (e == null) {
            POSES.put(p.getUUID(), new Entry(wanted, p.position(), now + SETTLE_TICKS));
        } else {
            e.type = wanted; // смена O <-> V без переякоривания
        }
        broadcast(p, wanted);
        return wanted;
    }

    /**
     * Встать в позу, как только игрок встанет на землю (до 2 секунд). Нужно после чехарды: в момент конца
     * захода прыгающий мог ещё быть в воздухе, и обычная попытка давала «сейчас нельзя».
     */
    public static void queue(ServerPlayer p, PoseType wanted) {
        if (!wanted.active()) return;
        if (canStand(p) && !LeapService.inSession(p)) {
            set(p, wanted, false);
        } else {
            PENDING.put(p.getUUID(), new Pending(wanted, p.level().getGameTime() + PENDING_TICKS));
        }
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
        PENDING.remove(p.getUUID());
        if (POSES.remove(p.getUUID()) != null) {
            broadcast(p, PoseType.NONE);
        }
    }

    public static void tick(MinecraftServer server) {
        if (!PENDING.isEmpty()) {
            Iterator<Map.Entry<UUID, Pending>> pi = PENDING.entrySet().iterator();
            while (pi.hasNext()) {
                Map.Entry<UUID, Pending> me = pi.next();
                ServerPlayer p = server.getPlayerList().getPlayer(me.getKey());
                Pending pend = me.getValue();
                if (p == null || !p.isAlive() || p.level().getGameTime() > pend.expire()) {
                    pi.remove();
                } else if (canStand(p) && !LeapService.inSession(p)) {
                    pi.remove();
                    set(p, pend.type(), false);
                }
            }
        }

        Iterator<Map.Entry<UUID, Entry>> it = POSES.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, Entry> me = it.next();
            ServerPlayer p = server.getPlayerList().getPlayer(me.getKey());
            if (p == null || !p.isAlive()) {
                it.remove();
                continue;
            }
            Entry e = me.getValue();
            long now = p.level().getGameTime();
            e.airTicks = p.onGround() ? 0 : e.airTicks + 1;

            boolean bad = p.isInWaterOrBubble() || p.isPassenger();
            if (now < e.settleUntil) {
                // «Доезжаем» по инерции после прыжка: пока не успокоились, якорь едет за игроком.
                e.anchor = p.position();
            } else {
                double dx = p.getX() - e.anchor.x;
                double dz = p.getZ() - e.anchor.z;
                bad |= dx * dx + dz * dz > MAX_DRIFT_SQR || e.airTicks > MAX_AIR_TICKS;
            }
            if (bad) {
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
