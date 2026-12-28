package ru.csv.leapfrog.server;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.MobEffects;
import net.minecraft.init.SoundEvents;
import net.minecraft.potion.PotionEffect;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.EnumParticleTypes;
import net.minecraft.util.SoundCategory;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.world.WorldServer;
import ru.csv.leapfrog.config.LeapConfig;
import ru.csv.leapfrog.core.ChainPlanner;
import ru.csv.leapfrog.core.LeapOutcome;
import ru.csv.leapfrog.core.LeapPlan;
import ru.csv.leapfrog.core.LeapRules;
import ru.csv.leapfrog.core.LeapStyle;
import ru.csv.leapfrog.core.PoseType;
import ru.csv.leapfrog.core.Rating;
import ru.csv.leapfrog.net.Messages.JumpedOverS2C;
import ru.csv.leapfrog.net.Messages.LeapAnimS2C;
import ru.csv.leapfrog.net.Messages.LeapBeginS2C;
import ru.csv.leapfrog.net.Messages.LeapEndS2C;
import ru.csv.leapfrog.net.Messages.LeapFlightS2C;
import ru.csv.leapfrog.net.Messages.LeapLandC2S;
import ru.csv.leapfrog.net.Messages.LeapResultC2S;
import ru.csv.leapfrog.net.Net;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Серверная логика чехарды: подбор цепочки, конечный автомат QTE → полёт → приземление, комбо, падения.
 * Сервер авторитетен: клиент присылает только «куда нажал», оценку и траекторию считает сервер (общий core).
 *
 * Причины конца захода (LeapEndS2C.reason): 0 — чисто, 1 — споткнулся/упал, 2 — прервано/таймаут, 3 — помешали.
 */
public final class LeapService {
    private static final int LAND_WAIT_TICKS = 8;

    private static final Map<UUID, LeapSession> SESSIONS = new HashMap<UUID, LeapSession>();
    private static final Map<UUID, Long> COOLDOWN = new HashMap<UUID, Long>();
    private static int nextId = 1;

    /**
     * Защита от кика «Flying is not enabled on this server»: во время захода клиент ведёт игрока по дуге, да ещё в слоу-мо
     * (пакеты движения идут редко), и ваниль решает, что он «висит в воздухе» дольше 5 секунд. На сервере временно
     * разрешаем полёт (клиенту об этом не сообщаем), а сразу после захода возвращаем как было.
     */
    private static final class Guard {
        final boolean original;
        long releaseAt = Long.MAX_VALUE;

        Guard(boolean original) {
            this.original = original;
        }
    }

    private static final Map<UUID, Guard> GUARDS = new HashMap<UUID, Guard>();
    private static final int GUARD_TAIL_TICKS = 60;

    private static void guardOn(EntityPlayerMP p) {
        Guard g = GUARDS.get(p.getUniqueID());
        if (g == null) {
            g = new Guard(p.capabilities.allowFlight);
            GUARDS.put(p.getUniqueID(), g);
        }
        g.releaseAt = Long.MAX_VALUE;
        p.capabilities.allowFlight = true;
    }

    private static void guardRelease(EntityPlayerMP p) {
        Guard g = GUARDS.remove(p.getUniqueID());
        if (g != null) p.capabilities.allowFlight = g.original;
    }

    private LeapService() {
    }

    public static boolean inSession(EntityPlayerMP p) {
        return SESSIONS.containsKey(p.getUniqueID());
    }

    private static final class Cand {
        final EntityPlayerMP player;
        final double along;

        Cand(EntityPlayerMP player, double along) {
            this.player = player;
            this.along = along;
        }
    }

    private static EntityPlayerMP playerOf(MinecraftServer server, UUID id) {
        return server.getPlayerList().getPlayerByUUID(id);
    }

    // ------------------------------------------------------------------ старт

    /** Начать чехарду. Можно и из позы: последний в очереди встаёт и прыгает через остальных. */
    public static void start(EntityPlayerMP p) {
        long now = p.world.getTotalWorldTime();
        Long cd = COOLDOWN.get(p.getUniqueID());
        if (SESSIONS.containsKey(p.getUniqueID()) || (cd != null && now < cd)) return;
        if (!p.onGround || p.isRiding() || p.isSpectator() || p.isInWater()) return;

        boolean wasPosed = PoseManager.get(p).active();
        Vec3d look = p.getLookVec();
        Vec3d dir = new Vec3d(look.x, 0, look.z);
        if (dir.lengthSquared() < 1.0E-4) return;
        dir = dir.normalize();
        final Vec3d d = dir;
        final Vec3d origin = new Vec3d(p.posX, p.posY, p.posZ);

        // Кандидаты: стоящие в позе впереди, примерно на линии прыжка.
        List<Cand> cands = new ArrayList<Cand>();
        for (EntityPlayer ep : p.world.playerEntities) {
            if (!(ep instanceof EntityPlayerMP)) continue;
            EntityPlayerMP o = (EntityPlayerMP) ep;
            if (o == p || !PoseManager.get(o).active()) continue;
            double rx = o.posX - origin.x;
            double rz = o.posZ - origin.z;
            double along = rx * d.x + rz * d.z;
            double lateral = Math.abs(rx * d.z - rz * d.x);
            if (along > 0 && lateral <= LeapRules.LATERAL_LIMIT
                    && Math.abs(o.posY - origin.y) <= LeapRules.VERTICAL_LIMIT) {
                cands.add(new Cand(o, along));
            }
        }
        Collections.sort(cands, new Comparator<Cand>() {
            @Override
            public int compare(Cand a, Cand b) {
                return Double.compare(a.along, b.along);
            }
        });
        double[] arr = new double[cands.size()];
        for (int i = 0; i < arr.length; i++) arr[i] = cands.get(i).along;

        // Из позы разбега нет. Иначе стиль решает спринт в момент нажатия, а от стиля зависит и дальность.
        boolean running = !wasPosed && p.isSprinting();
        List<Integer> chain = new ArrayList<Integer>(ChainPlanner.chain(arr,
                LeapConfig.leap.reachMin, LeapConfig.reachMaxFor(running), LeapConfig.leap.linkGap));
        int max = LeapConfig.leap.maxChain;
        while (chain.size() > max) chain.remove(chain.size() - 1);
        if (chain.isEmpty()) {
            p.sendStatusMessage(new TextComponentTranslation("message.csv_leapfrog.no_target"), true);
            return;
        }

        List<UUID> bases = new ArrayList<UUID>();
        for (int idx : chain) bases.add(cands.get(idx).player.getUniqueID());

        if (wasPosed) PoseManager.clear(p);
        LeapStyle style = LeapStyle.fromRunUp(running);
        LeapSession s = new LeapSession(nextId++, p.getUniqueID(), style, bases, arr, chain, origin, d);
        SESSIONS.put(p.getUniqueID(), s);
        guardOn(p);
        beginHop(p, s);
    }

    private static double alongOf(LeapSession s, EntityPlayerMP p) {
        return (p.posX - s.origin.x) * s.dir.x + (p.posZ - s.origin.z) * s.dir.z;
    }

    /** Строит план очередного прыжка и отправляет его клиенту. */
    private static void beginHop(EntityPlayerMP p, LeapSession s) {
        EntityPlayerMP base = playerOf(p.server, s.bases.get(s.hop));
        PoseType baseType = base == null ? PoseType.NONE : PoseManager.get(base);
        if (!baseType.active()) {
            // Стоящий успел встать из позы: заход заканчивается здесь.
            end(p, s, 3, false);
            return;
        }
        s.lastBasePose = baseType;
        int idx = s.chain.get(s.hop);
        double distance = Math.max(0.6, s.hop == 0 ? s.along[idx] : s.along[idx] - alongOf(s, p));
        // При разбеге прыжок считается от точки отрыва, а всё лишнее до неё клиент пробегает сам.
        double flightDistance = s.hop == 0 ? Math.max(0.6, LeapRules.flightDistance(s.style, distance)) : distance;
        double runLen = s.hop == 0 ? LeapRules.runLength(s.style, distance) : 0.0;
        double gap = ChainPlanner.gapAfter(s.along, idx);
        double difficulty = LeapConfig.qte.difficulty;
        boolean full = s.hop == 0;

        s.plan = LeapPlan.create(s.style, baseType, flightDistance, gap, difficulty);
        s.phase = LeapSession.Phase.AWAIT_QTE;
        s.phaseStart = p.world.getTotalWorldTime();
        int runWait = s.focus ? (int) Math.ceil(LeapRules.runTicks(runLen) * s.timeScale) : 0;
        s.qteTimeoutTicks = (int) Math.ceil(s.plan.maxQteSeconds(full) * 20.0 * s.timeScale)
                + runWait + LeapConfig.qte.qteGraceTicks;
        s.landReceived = false;

        Net.sendTo(p, new LeapBeginS2C(s.id, s.hop, s.chain.size(), s.style.ordinal(),
                baseType.id, flightDistance, gap, difficulty, full, s.lastLandOrdinal, s.combo,
                s.focus, runLen, s.origin.x, s.origin.z, s.dir.x, s.dir.z));
    }

    // ------------------------------------------------------------------ ответы клиента

    public static void onResult(EntityPlayerMP p, LeapResultC2S r) {
        LeapSession s = SESSIONS.get(p.getUniqueID());
        if (s == null || s.id != r.sessionId || s.hop != r.hop || s.phase != LeapSession.Phase.AWAIT_QTE) return;

        boolean full = s.hop == 0;
        LeapPlan plan = s.plan;
        Rating angleR = plan.angle().rate(r.angle);
        // В повторных прыжках цепочки сила и руки не запрашиваются: берём хорошие значения.
        double power = full ? r.power : plan.power().center();
        Rating powerR = full ? plan.power().rate(power) : Rating.GOOD;
        Rating handsR = full ? plan.hands().rate(r.hands) : Rating.GOOD;

        s.outcome = LeapOutcome.compute(plan, r.angle, power, handsR);
        // Оценены только те стадии, что были в этом прыжке; приземление добавится в finishHop.
        s.ratedBeforeLand = full ? new Rating[]{angleR, powerR, handsR} : new Rating[]{angleR};
        long now = p.world.getTotalWorldTime();
        s.phase = LeapSession.Phase.FLIGHT;
        s.phaseStart = now;
        s.flightEnd = now + (long) Math.ceil(s.outcome.durationTicks() * s.timeScale);
        s.landReceived = false;
        s.lastLand = null;

        LeapOutcome o = s.outcome;
        Net.sendTo(p, new LeapFlightS2C(s.id, s.hop, o.apex(), o.travel(), o.landOffset(),
                o.durationTicks(), o.clipped(), o.tooTight(), o.overshoot(), s.dir.x, s.dir.z,
                angleR.ordinal(), powerR.ordinal(), handsR.ordinal()));
        sendAnim(p, 1, o.durationTicks(), 0, s.timeScale);
        effects(p, true, false, false);
    }

    public static void onLand(EntityPlayerMP p, LeapLandC2S l) {
        LeapSession s = SESSIONS.get(p.getUniqueID());
        if (s == null || s.id != l.sessionId || s.hop != l.hop) return;
        if (s.phase != LeapSession.Phase.FLIGHT && s.phase != LeapSession.Phase.AWAIT_LAND) return;
        if (s.landReceived) return;
        s.landReceived = true;
        s.landValue = l.value;
        if (s.phase == LeapSession.Phase.AWAIT_LAND) finishHop(p, s);
    }

    // ------------------------------------------------------------------ тик

    public static void tick(MinecraftServer server) {
        if (!GUARDS.isEmpty()) {
            for (UUID id : new ArrayList<UUID>(GUARDS.keySet())) {
                EntityPlayerMP gp = playerOf(server, id);
                Guard g = GUARDS.get(id);
                if (gp == null) {
                    GUARDS.remove(id);
                } else if (!SESSIONS.containsKey(id) && gp.world.getTotalWorldTime() >= g.releaseAt) {
                    guardRelease(gp);
                }
            }
        }
        if (SESSIONS.isEmpty()) return;
        for (LeapSession s : new ArrayList<LeapSession>(SESSIONS.values())) {
            EntityPlayerMP p = playerOf(server, s.leaper);
            if (p == null || !p.isEntityAlive()) {
                SESSIONS.remove(s.leaper);
                if (p != null) guardRelease(p);
                continue;
            }
            if (interrupted(server, p, s)) {
                end(p, s, 3, false);
                continue;
            }
            long now = p.world.getTotalWorldTime();
            switch (s.phase) {
                case AWAIT_QTE:
                    if (now - s.phaseStart > s.qteTimeoutTicks) end(p, s, 2, false);
                    break;
                case FLIGHT:
                    if (now >= s.flightEnd) {
                        s.phase = LeapSession.Phase.AWAIT_LAND;
                        s.phaseStart = now;
                        if (s.landReceived) finishHop(p, s);
                    }
                    break;
                case AWAIT_LAND:
                    if (s.landReceived || now - s.phaseStart > LAND_WAIT_TICKS * s.timeScale) finishHop(p, s);
                    break;
            }
        }
    }

    /**
     * «Помешали»: цель пропала (встала из позы или ушла), прыгающий в воде или сильно сбился с линии.
     * Допуски средние, чтобы одно случайное касание не срывало заход.
     */
    private static boolean interrupted(MinecraftServer server, EntityPlayerMP p, LeapSession s) {
        if (s.hop >= s.bases.size()) return false;
        EntityPlayerMP base = playerOf(server, s.bases.get(s.hop));
        if (base == null || !PoseManager.get(base).active()) return true;
        if (p.isInWater() || p.isRiding() || p.isSpectator()) return true;
        double lateral = Math.abs((p.posX - s.origin.x) * s.dir.z - (p.posZ - s.origin.z) * s.dir.x);
        return lateral > LeapRules.LATERAL_ABORT;
    }

    /** Урон прыгающему во время захода срывает его (мелкие царапины меньше 1 HP не считаются). */
    public static void onHurt(EntityPlayerMP p, float amount) {
        LeapSession s = SESSIONS.get(p.getUniqueID());
        if (s != null && amount >= 1.0f) end(p, s, 3, false);
    }

    // ------------------------------------------------------------------ итоги прыжка

    private static void finishHop(EntityPlayerMP p, LeapSession s) {
        LeapOutcome o = s.outcome;
        Rating land = s.landReceived ? s.plan.land().rate(s.landValue) : Rating.MISS;
        s.lastLand = land;
        s.lastLandOrdinal = land.ordinal();
        p.fallDistance = 0;

        int fall = LeapConfig.qte.ragdoll
                ? LeapRules.pickFall(o.clipped(), land, s.focus, p.getRNG().nextDouble(), p.getRNG().nextDouble())
                : -1;
        boolean clean = !o.clipped() && land != Rating.MISS && fall < 0;
        int points = land.points + (o.clipped() ? 0 : 2);
        s.score += points * (1 + s.combo);
        s.combo = clean ? s.combo + 1 : 0;

        if (fall >= 0) {
            p.addPotionEffect(new PotionEffect(MobEffects.SLOWNESS, LeapRules.FALL_TICKS, 6, false, false));
            sendAnim(p, 4, LeapRules.FALL_TICKS, fall, 1.0);
            fallEffects(p);
        } else {
            int stumble = LeapOutcome.stumbleTicks(land, o.clipped(), LeapConfig.qte.stumbleTicks);
            if (stumble > 0) {
                p.addPotionEffect(new PotionEffect(MobEffects.SLOWNESS, stumble, 2, false, false));
                sendAnim(p, 2, stumble, 0, 1.0);
            } else if (land == Rating.PERFECT) {
                sendAnim(p, 3, 8, 0, 1.0);
            }
            effects(p, false, o.clipped(), land == Rating.PERFECT);
        }

        // Опыт за чистый прыжок: доля шкалы текущего уровня, чем лучше оценки QTE и приземление, тем больше.
        if (clean) {
            Rating[] all = Arrays.copyOf(s.ratedBeforeLand, s.ratedBeforeLand.length + 1);
            all[all.length - 1] = land;
            double frac = LeapRules.xpFraction(LeapConfig.qte.xpPerHop, LeapConfig.qte.xpMultiplier,
                    LeapRules.quality(all));
            if (frac > 0.0) p.addExperience(Math.max(1, (int) Math.ceil(p.xpBarCap() * frac)));
        }

        // Тому, через кого перепрыгнули чисто, сообщаем об этом: встанет ли он, решает его собственная настройка.
        if (!o.clipped()) {
            EntityPlayerMP jumped = playerOf(p.server, s.bases.get(s.hop));
            if (jumped != null) Net.sendTo(jumped, new JumpedOverS2C());
        }

        if (clean && s.hop + 1 < s.chain.size()) {
            s.hop++;
            beginHop(p, s);
        } else {
            boolean bad = o.clipped() || land == Rating.MISS || fall >= 0;
            end(p, s, bad ? 1 : 0, !o.clipped() && fall < 0);
        }
    }

    /**
     * Завершение захода.
     *
     * @param takePose встать ли в позу перед последним (если включено в конфиге)
     */
    private static void end(EntityPlayerMP p, LeapSession s, int reason, boolean takePose) {
        SESSIONS.remove(s.leaper);
        Guard g = GUARDS.get(s.leaper);
        if (g != null) g.releaseAt = p.world.getTotalWorldTime() + GUARD_TAIL_TICKS;
        COOLDOWN.put(s.leaper, p.world.getTotalWorldTime() + LeapConfig.leap.cooldownTicks);
        p.fallDistance = 0;

        int finalPose = 0;
        if (takePose && (reason == 0 || reason == 1) && LeapConfig.leap.finishInPose) {
            // Встаём в ту же позу, что была у последнего стоящего (даже если он уже встал после прыжка через него).
            PoseType t = s.lastBasePose != null && s.lastBasePose.active() ? s.lastBasePose : PoseType.O;
            // Встаём, как только приземлимся и остановимся: сразу на конце захода игрок ещё может быть в воздухе.
            PoseManager.queue(p, t);
            finalPose = t.id;
        }
        Net.sendTo(p, new LeapEndS2C(s.id, reason, s.score, s.combo, s.lastLandOrdinal, finalPose));
    }

    public static void abort(EntityPlayerMP p) {
        LeapSession s = SESSIONS.get(p.getUniqueID());
        if (s != null) end(p, s, 2, false);
    }

    public static void forget(EntityPlayerMP p) {
        guardRelease(p);
        SESSIONS.remove(p.getUniqueID());
        COOLDOWN.remove(p.getUniqueID());
    }

    // ------------------------------------------------------------------ анимации и эффекты

    /**
     * Анимация для самого игрока идёт в его (возможно замедленных) клиентских тиках, для остальных — в обычных.
     * Поэтому зрителям длительность растягивается на {@code observerScale}.
     */
    private static void sendAnim(EntityPlayerMP p, int kind, int ticks, int variant, double observerScale) {
        Net.sendTo(p, new LeapAnimS2C(p.getEntityId(), kind, ticks, variant));
        Net.sendToTracking(p, new LeapAnimS2C(p.getEntityId(), kind, (int) Math.ceil(ticks * observerScale), variant));
    }

    private static void fallEffects(EntityPlayerMP p) {
        if (!LeapConfig.qte.playEffects) return;
        WorldServer level = p.getServerWorld();
        level.playSound(null, p.posX, p.posY, p.posZ, SoundEvents.ENTITY_PLAYER_BIG_FALL, SoundCategory.PLAYERS, 0.9f, 1.1f);
        level.spawnParticle(EnumParticleTypes.EXPLOSION_NORMAL, p.posX, p.posY + 0.2, p.posZ, 14, 0.4, 0.1, 0.4, 0.03);
    }

    private static void effects(EntityPlayerMP p, boolean takeoff, boolean clipped, boolean perfect) {
        if (!LeapConfig.qte.playEffects) return;
        WorldServer level = p.getServerWorld();
        double x = p.posX, y = p.posY, z = p.posZ;
        if (takeoff) {
            level.playSound(null, x, y, z, SoundEvents.ENTITY_PLAYER_ATTACK_KNOCKBACK, SoundCategory.PLAYERS, 0.6f, 1.5f);
            level.spawnParticle(EnumParticleTypes.CLOUD, x, y + 0.1, z, 6, 0.25, 0.02, 0.25, 0.01);
        } else if (clipped) {
            level.playSound(null, x, y, z, SoundEvents.ENTITY_PLAYER_ATTACK_CRIT, SoundCategory.PLAYERS, 0.7f, 0.7f);
            level.spawnParticle(EnumParticleTypes.EXPLOSION_NORMAL, x, y + 0.2, z, 10, 0.3, 0.1, 0.3, 0.02);
        } else {
            level.playSound(null, x, y, z, SoundEvents.ENTITY_PLAYER_SMALL_FALL, SoundCategory.PLAYERS, 0.8f, 1.0f);
            level.spawnParticle(EnumParticleTypes.CLOUD, x, y + 0.1, z, 8, 0.3, 0.02, 0.3, 0.02);
            if (perfect) {
                level.playSound(null, x, y, z, SoundEvents.ENTITY_EXPERIENCE_ORB_PICKUP, SoundCategory.PLAYERS, 0.8f, 1.6f);
                level.spawnParticle(EnumParticleTypes.CRIT, x, y + 0.9, z, 14, 0.4, 0.4, 0.4, 0.2);
            }
        }
    }
}
