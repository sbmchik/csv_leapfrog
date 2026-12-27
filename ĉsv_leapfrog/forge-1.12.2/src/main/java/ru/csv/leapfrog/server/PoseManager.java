package ru.csv.leapfrog.server;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.text.TextComponentTranslation;
import ru.csv.leapfrog.core.PoseType;
import ru.csv.leapfrog.net.Messages.PoseSyncS2C;
import ru.csv.leapfrog.net.Net;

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
        Vec3d anchor;
        int airTicks;
        long settleUntil;

        Entry(PoseType type, Vec3d anchor, long settleUntil) {
            this.type = type;
            this.anchor = anchor;
            this.settleUntil = settleUntil;
        }
    }

    private static final class Pending {
        final PoseType type;
        final long expire;

        Pending(PoseType type, long expire) {
            this.type = type;
            this.expire = expire;
        }
    }

    private static final Map<UUID, Entry> POSES = new HashMap<UUID, Entry>();
    private static final Map<UUID, Pending> PENDING = new HashMap<UUID, Pending>();

    private PoseManager() {
    }

    private static Vec3d pos(EntityPlayerMP p) {
        return new Vec3d(p.posX, p.posY, p.posZ);
    }

    public static PoseType get(EntityPlayerMP p) {
        Entry e = POSES.get(p.getUniqueID());
        return e == null ? PoseType.NONE : e.type;
    }

    /** Попытка принять позу (или выйти из неё при {@code NONE}). Возвращает итоговую позу. */
    public static PoseType set(EntityPlayerMP p, PoseType wanted) {
        return set(p, wanted, true);
    }

    private static PoseType set(EntityPlayerMP p, PoseType wanted, boolean notify) {
        PENDING.remove(p.getUniqueID());
        if (!wanted.active()) {
            if (POSES.remove(p.getUniqueID()) != null) {
                broadcast(p, PoseType.NONE);
            }
            return PoseType.NONE;
        }
        if (LeapService.inSession(p)) {
            return get(p);
        }
        if (!canStand(p)) {
            if (notify) {
                p.sendStatusMessage(new TextComponentTranslation("message.csv_leapfrog.pose_fail"), true);
            }
            return get(p);
        }
        long now = p.world.getTotalWorldTime();
        Entry e = POSES.get(p.getUniqueID());
        if (e == null) {
            POSES.put(p.getUniqueID(), new Entry(wanted, pos(p), now + SETTLE_TICKS));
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
    public static void queue(EntityPlayerMP p, PoseType wanted) {
        if (!wanted.active()) return;
        if (canStand(p) && !LeapService.inSession(p)) {
            set(p, wanted, false);
        } else {
            PENDING.put(p.getUniqueID(), new Pending(wanted, p.world.getTotalWorldTime() + PENDING_TICKS));
        }
    }

    private static boolean canStand(EntityPlayerMP p) {
        return p.onGround
                && !p.isRiding()
                && !p.isInWater()
                && !p.isElytraFlying()
                && !p.isPlayerSleeping()
                && !p.isSpectator()
                && !p.capabilities.isFlying
                && p.isEntityAlive();
    }

    public static void clear(EntityPlayerMP p) {
        PENDING.remove(p.getUniqueID());
        if (POSES.remove(p.getUniqueID()) != null) {
            broadcast(p, PoseType.NONE);
        }
    }

    public static void tick(MinecraftServer server) {
        if (!PENDING.isEmpty()) {
            Iterator<Map.Entry<UUID, Pending>> pi = PENDING.entrySet().iterator();
            while (pi.hasNext()) {
                Map.Entry<UUID, Pending> me = pi.next();
                EntityPlayerMP p = server.getPlayerList().getPlayerByUUID(me.getKey());
                Pending pend = me.getValue();
                if (p == null || !p.isEntityAlive() || p.world.getTotalWorldTime() > pend.expire) {
                    pi.remove();
                } else if (canStand(p) && !LeapService.inSession(p)) {
                    pi.remove();
                    set(p, pend.type, false);
                }
            }
        }

        Iterator<Map.Entry<UUID, Entry>> it = POSES.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, Entry> me = it.next();
            EntityPlayerMP p = server.getPlayerList().getPlayerByUUID(me.getKey());
            if (p == null || !p.isEntityAlive()) {
                it.remove();
                continue;
            }
            Entry e = me.getValue();
            long now = p.world.getTotalWorldTime();
            e.airTicks = p.onGround ? 0 : e.airTicks + 1;

            boolean bad = p.isInWater() || p.isRiding();
            if (now < e.settleUntil) {
                // «Доезжаем» по инерции после прыжка: пока не успокоились, якорь едет за игроком.
                e.anchor = pos(p);
            } else {
                double dx = p.posX - e.anchor.x;
                double dz = p.posZ - e.anchor.z;
                bad |= dx * dx + dz * dz > MAX_DRIFT_SQR || e.airTicks > MAX_AIR_TICKS;
            }
            if (bad) {
                it.remove();
                broadcast(p, PoseType.NONE);
            }
        }
    }

    /** Отправить текущую позу {@code target} конкретному наблюдателю (при начале слежения). */
    public static void sendTo(EntityPlayerMP viewer, EntityPlayerMP target) {
        Net.sendTo(viewer, new PoseSyncS2C(target.getEntityId(), get(target).id));
    }

    private static void broadcast(EntityPlayerMP p, PoseType t) {
        Net.sendToTrackingAndSelf(p, new PoseSyncS2C(p.getEntityId(), t.id));
    }
}
