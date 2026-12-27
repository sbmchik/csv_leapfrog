package ru.csv.leapfrog.server;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import ru.csv.leapfrog.config.LeapConfig;
import ru.csv.leapfrog.core.ChainPlanner;
import ru.csv.leapfrog.core.LeapOutcome;
import ru.csv.leapfrog.core.LeapPlan;
import ru.csv.leapfrog.core.LeapRules;
import ru.csv.leapfrog.core.LeapStyle;
import ru.csv.leapfrog.core.PoseType;
import ru.csv.leapfrog.core.Rating;
import ru.csv.leapfrog.net.Payloads.LeapAnimS2C;
import ru.csv.leapfrog.net.Payloads.LeapBeginS2C;
import ru.csv.leapfrog.net.Payloads.LeapEndS2C;
import ru.csv.leapfrog.net.Payloads.JumpedOverS2C;
import ru.csv.leapfrog.net.Payloads.LeapFlightS2C;
import ru.csv.leapfrog.net.Payloads.LeapLandC2S;
import ru.csv.leapfrog.net.Payloads.LeapResultC2S;

import java.util.ArrayList;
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

    private static final Map<UUID, LeapSession> SESSIONS = new HashMap<>();
    private static final Map<UUID, Long> COOLDOWN = new HashMap<>();
    private static int nextId = 1;

    private LeapService() {
    }

    public static boolean inSession(ServerPlayer p) {
        return SESSIONS.containsKey(p.getUUID());
    }

    // ------------------------------------------------------------------ старт

    /** Начать чехарду. Можно и из позы: последний в очереди встаёт и прыгает через остальных. */
    public static void start(ServerPlayer p) {
        long now = p.level().getGameTime();
        Long cd = COOLDOWN.get(p.getUUID());
        if (SESSIONS.containsKey(p.getUUID()) || (cd != null && now < cd)) return;
        if (!p.onGround() || p.isPassenger() || p.isSpectator() || p.isInWaterOrBubble()) return;

        boolean wasPosed = PoseManager.get(p).active();
        Vec3 look = p.getLookAngle();
        Vec3 dir = new Vec3(look.x, 0, look.z);
        if (dir.lengthSqr() < 1.0E-4) return;
        dir = dir.normalize();
        final Vec3 d = dir;
        final Vec3 origin = p.position();

        // Кандидаты: стоящие в позе впереди, примерно на линии прыжка.
        record Cand(ServerPlayer player, double along) {
        }
        List<Cand> cands = new ArrayList<>();
        for (ServerPlayer o : p.serverLevel().players()) {
            if (o == p || !PoseManager.get(o).active()) continue;
            double rx = o.getX() - origin.x;
            double rz = o.getZ() - origin.z;
            double along = rx * d.x + rz * d.z;
            double lateral = Math.abs(rx * d.z - rz * d.x);
            if (along > 0 && lateral <= LeapRules.LATERAL_LIMIT
                    && Math.abs(o.getY() - origin.y) <= LeapRules.VERTICAL_LIMIT) {
                cands.add(new Cand(o, along));
            }
        }
        cands.sort(Comparator.comparingDouble(Cand::along));
        double[] arr = cands.stream().mapToDouble(Cand::along).toArray();

        // Из позы разбега нет. Иначе стиль решает спринт в момент нажатия, а от стиля зависит и дальность.
        boolean running = !wasPosed && p.isSprinting();
        List<Integer> chain = new ArrayList<>(ChainPlanner.chain(arr,
                LeapConfig.REACH_MIN.get(), LeapConfig.reachMaxFor(running), LeapConfig.LINK_GAP.get()));
        int max = LeapConfig.MAX_CHAIN.get();
        while (chain.size() > max) chain.remove(chain.size() - 1);
        if (chain.isEmpty()) {
            p.displayClientMessage(Component.translatable("message.csv_leapfrog.no_target"), true);
            return;
        }

        List<UUID> bases = new ArrayList<>();
        for (int idx : chain) bases.add(cands.get(idx).player().getUUID());

        if (wasPosed) PoseManager.clear(p);
        LeapStyle style = LeapStyle.fromRunUp(running);
        LeapSession s = new LeapSession(nextId++, p.getUUID(), style, bases, arr, chain, origin, d);
        SESSIONS.put(p.getUUID(), s);
        beginHop(p, s);
    }

    private static double alongOf(LeapSession s, ServerPlayer p) {
        return (p.getX() - s.origin.x) * s.dir.x + (p.getZ() - s.origin.z) * s.dir.z;
    }

    /** Строит план очередного прыжка и отправляет его клиенту. */
    private static void beginHop(ServerPlayer p, LeapSession s) {
        ServerPlayer base = p.server.getPlayerList().getPlayer(s.bases.get(s.hop));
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
        double difficulty = LeapConfig.DIFFICULTY.get();
        boolean full = s.hop == 0;

        s.plan = LeapPlan.create(s.style, baseType, flightDistance, gap, difficulty);
        s.phase = LeapSession.Phase.AWAIT_QTE;
        s.phaseStart = p.level().getGameTime();
        int runWait = s.focus ? (int) Math.ceil(LeapRules.runTicks(runLen) * s.timeScale) : 0;
        s.qteTimeoutTicks = (int) Math.ceil(s.plan.maxQteSeconds(full) * 20.0 * s.timeScale)
                + runWait + LeapConfig.QTE_GRACE_TICKS.get();
        s.landReceived = false;

        PacketDistributor.sendToPlayer(p, new LeapBeginS2C(s.id, s.hop, s.chain.size(), s.style.ordinal(),
                baseType.id, flightDistance, gap, difficulty, full, s.lastLandOrdinal, s.combo,
                s.focus, runLen, s.origin.x, s.origin.z, s.dir.x, s.dir.z));
    }

    // ------------------------------------------------------------------ ответы клиента

    public static void onResult(ServerPlayer p, LeapResultC2S r) {
        LeapSession s = SESSIONS.get(p.getUUID());
        if (s == null || s.id != r.sessionId() || s.hop != r.hop() || s.phase != LeapSession.Phase.AWAIT_QTE) return;

        boolean full = s.hop == 0;
        LeapPlan plan = s.plan;
        Rating angleR = plan.angle().rate(r.angle());
        // В повторных прыжках цепочки сила и руки не запрашиваются: берём хорошие значения.
        double power = full ? r.power() : plan.power().center();
        Rating powerR = full ? plan.power().rate(power) : Rating.GOOD;
        Rating handsR = full ? plan.hands().rate(r.hands()) : Rating.GOOD;

        s.outcome = LeapOutcome.compute(plan, r.angle(), power, handsR);
        // Оценены только те стадии, что были в этом прыжке; приземление добавится в finishHop.
        s.ratedBeforeLand = full ? new Rating[]{angleR, powerR, handsR} : new Rating[]{angleR};
        long now = p.level().getGameTime();
        s.phase = LeapSession.Phase.FLIGHT;
        s.phaseStart = now;
        s.flightEnd = now + (long) Math.ceil(s.outcome.durationTicks() * s.timeScale);
        s.landReceived = false;
        s.lastLand = null;

        LeapOutcome o = s.outcome;
        PacketDistributor.sendToPlayer(p, new LeapFlightS2C(s.id, s.hop, o.apex(), o.travel(), o.landOffset(),
                o.durationTicks(), o.clipped(), o.tooTight(), o.overshoot(), s.dir.x, s.dir.z,
                angleR.ordinal(), powerR.ordinal(), handsR.ordinal()));
        sendAnim(p, 1, o.durationTicks(), 0, s.timeScale);
        effects(p, true, false, false);
    }

    public static void onLand(ServerPlayer p, LeapLandC2S l) {
        LeapSession s = SESSIONS.get(p.getUUID());
        if (s == null || s.id != l.sessionId() || s.hop != l.hop()) return;
        if (s.phase != LeapSession.Phase.FLIGHT && s.phase != LeapSession.Phase.AWAIT_LAND) return;
        if (s.landReceived) return;
        s.landReceived = true;
        s.landValue = l.value();
        if (s.phase == LeapSession.Phase.AWAIT_LAND) finishHop(p, s);
    }

    // ------------------------------------------------------------------ тик

    public static void tick(MinecraftServer server) {
        if (SESSIONS.isEmpty()) return;
        for (LeapSession s : new ArrayList<>(SESSIONS.values())) {
            ServerPlayer p = server.getPlayerList().getPlayer(s.leaper);
            if (p == null || !p.isAlive()) {
                SESSIONS.remove(s.leaper);
                continue;
            }
            if (interrupted(server, p, s)) {
                end(p, s, 3, false);
                continue;
            }
            long now = p.level().getGameTime();
            switch (s.phase) {
                case AWAIT_QTE -> {
                    if (now - s.phaseStart > s.qteTimeoutTicks) end(p, s, 2, false);
                }
                case FLIGHT -> {
                    if (now >= s.flightEnd) {
                        s.phase = LeapSession.Phase.AWAIT_LAND;
                        s.phaseStart = now;
                        if (s.landReceived) finishHop(p, s);
                    }
                }
                case AWAIT_LAND -> {
                    if (s.landReceived || now - s.phaseStart > LAND_WAIT_TICKS * s.timeScale) finishHop(p, s);
                }
            }
        }
    }

    /**
     * «Помешали»: цель пропала (встала из позы или ушла), прыгающий в воде или сильно сбился с линии.
     * Допуски средние, чтобы одно случайное касание не срывало заход.
     */
    private static boolean interrupted(MinecraftServer server, ServerPlayer p, LeapSession s) {
        if (s.hop >= s.bases.size()) return false;
        ServerPlayer base = server.getPlayerList().getPlayer(s.bases.get(s.hop));
        if (base == null || !PoseManager.get(base).active()) return true;
        if (p.isInWaterOrBubble() || p.isPassenger() || p.isSpectator()) return true;
        double lateral = Math.abs((p.getX() - s.origin.x) * s.dir.z - (p.getZ() - s.origin.z) * s.dir.x);
        return lateral > LeapRules.LATERAL_ABORT;
    }

    /** Урон прыгающему во время захода срывает его (мелкие царапины меньше 1 HP не считаются). */
    public static void onHurt(ServerPlayer p, float amount) {
        LeapSession s = SESSIONS.get(p.getUUID());
        if (s != null && amount >= 1.0f) end(p, s, 3, false);
    }

    // ------------------------------------------------------------------ итоги прыжка

    private static void finishHop(ServerPlayer p, LeapSession s) {
        LeapOutcome o = s.outcome;
        Rating land = s.landReceived ? s.plan.land().rate(s.landValue) : Rating.MISS;
        s.lastLand = land;
        s.lastLandOrdinal = land.ordinal();
        p.fallDistance = 0;

        int fall = LeapConfig.RAGDOLL.get()
                ? LeapRules.pickFall(o.clipped(), land, s.focus, p.getRandom().nextDouble(), p.getRandom().nextDouble())
                : -1;
        boolean clean = !o.clipped() && land != Rating.MISS && fall < 0;
        int points = land.points + (o.clipped() ? 0 : 2);
        s.score += points * (1 + s.combo);
        s.combo = clean ? s.combo + 1 : 0;

        if (fall >= 0) {
            p.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, LeapRules.FALL_TICKS, 6, false, false, false));
            sendAnim(p, 4, LeapRules.FALL_TICKS, fall, 1.0);
            fallEffects(p);
        } else {
            int stumble = LeapOutcome.stumbleTicks(land, o.clipped(), LeapConfig.STUMBLE_TICKS.get());
            if (stumble > 0) {
                p.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, stumble, 2, false, false, false));
                sendAnim(p, 2, stumble, 0, 1.0);
            } else if (land == Rating.PERFECT) {
                sendAnim(p, 3, 8, 0, 1.0);
            }
            effects(p, false, o.clipped(), land == Rating.PERFECT);
        }

        // Опыт за чистый прыжок: доля шкалы текущего уровня (в ваниле опыта на уровень нужно по-разному).
        if (clean) {
            Rating[] all = java.util.Arrays.copyOf(s.ratedBeforeLand, s.ratedBeforeLand.length + 1);
            all[all.length - 1] = land;
            double frac = LeapRules.xpFraction(LeapConfig.XP_PER_HOP.get(), LeapConfig.XP_MULTIPLIER.get(),
                    LeapRules.quality(all));
            if (frac > 0.0) p.giveExperiencePoints(Math.max(1, (int) Math.ceil(p.getXpNeededForNextLevel() * frac)));
        }

        // Тому, через кого перепрыгнули чисто, сообщаем об этом: встанет ли он, решает его собственная настройка.
        if (!o.clipped()) {
            ServerPlayer jumped = p.server.getPlayerList().getPlayer(s.bases.get(s.hop));
            if (jumped != null) PacketDistributor.sendToPlayer(jumped, new JumpedOverS2C());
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
    private static void end(ServerPlayer p, LeapSession s, int reason, boolean takePose) {
        SESSIONS.remove(s.leaper);
        COOLDOWN.put(s.leaper, p.level().getGameTime() + LeapConfig.COOLDOWN_TICKS.get());
        p.fallDistance = 0;

        int finalPose = 0;
        if (takePose && (reason == 0 || reason == 1) && LeapConfig.FINISH_IN_POSE.get()) {
            // Встаём в ту же позу, что была у последнего стоящего (даже если он уже встал после прыжка через него).
            PoseType t = s.lastBasePose != null && s.lastBasePose.active() ? s.lastBasePose : PoseType.O;
            // Встаём, как только приземлимся и остановимся: сразу на конце захода игрок ещё может быть в воздухе.
            PoseManager.queue(p, t);
            finalPose = t.id;
        }
        PacketDistributor.sendToPlayer(p, new LeapEndS2C(s.id, reason, s.score, s.combo,
                s.lastLandOrdinal, finalPose));
    }

    public static void abort(ServerPlayer p) {
        LeapSession s = SESSIONS.get(p.getUUID());
        if (s != null) end(p, s, 2, false);
    }

    public static void forget(ServerPlayer p) {
        SESSIONS.remove(p.getUUID());
        COOLDOWN.remove(p.getUUID());
    }

    // ------------------------------------------------------------------ анимации и эффекты

    /**
     * Анимация для самого игрока идёт в его (возможно замедленных) клиентских тиках, для остальных — в обычных.
     * Поэтому зрителям длительность растягивается на {@code observerScale}.
     */
    private static void sendAnim(ServerPlayer p, int kind, int ticks, int variant, double observerScale) {
        PacketDistributor.sendToPlayer(p, new LeapAnimS2C(p.getId(), kind, ticks, variant));
        PacketDistributor.sendToPlayersTrackingEntity(p,
                new LeapAnimS2C(p.getId(), kind, (int) Math.ceil(ticks * observerScale), variant));
    }

    private static void fallEffects(ServerPlayer p) {
        if (!LeapConfig.PLAY_EFFECTS.get()) return;
        ServerLevel level = p.serverLevel();
        level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.PLAYER_BIG_FALL, SoundSource.PLAYERS, 0.9f, 1.1f);
        level.sendParticles(ParticleTypes.POOF, p.getX(), p.getY() + 0.2, p.getZ(), 14, 0.4, 0.1, 0.4, 0.03);
    }

    private static void effects(ServerPlayer p, boolean takeoff, boolean clipped, boolean perfect) {
        if (!LeapConfig.PLAY_EFFECTS.get()) return;
        ServerLevel level = p.serverLevel();
        double x = p.getX(), y = p.getY(), z = p.getZ();
        if (takeoff) {
            level.playSound(null, x, y, z, SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 0.6f, 1.5f);
            level.sendParticles(ParticleTypes.CLOUD, x, y + 0.1, z, 6, 0.25, 0.02, 0.25, 0.01);
        } else if (clipped) {
            level.playSound(null, x, y, z, SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.PLAYERS, 0.7f, 0.7f);
            level.sendParticles(ParticleTypes.POOF, x, y + 0.2, z, 10, 0.3, 0.1, 0.3, 0.02);
        } else {
            level.playSound(null, x, y, z, SoundEvents.GENERIC_SMALL_FALL, SoundSource.PLAYERS, 0.8f, 1.0f);
            level.sendParticles(ParticleTypes.CLOUD, x, y + 0.1, z, 8, 0.3, 0.02, 0.3, 0.02);
            if (perfect) {
                level.playSound(null, x, y, z, SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 0.8f, 1.6f);
                level.sendParticles(ParticleTypes.CRIT, x, y + 0.9, z, 14, 0.4, 0.4, 0.4, 0.2);
            }
        }
    }
}
