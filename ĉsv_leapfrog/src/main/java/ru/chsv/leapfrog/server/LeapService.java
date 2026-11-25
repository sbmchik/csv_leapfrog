package ru.chsv.leapfrog.server;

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
import ru.chsv.leapfrog.config.LeapConfig;
import ru.chsv.leapfrog.core.ChainPlanner;
import ru.chsv.leapfrog.core.LeapOutcome;
import ru.chsv.leapfrog.core.LeapPlan;
import ru.chsv.leapfrog.core.LeapStyle;
import ru.chsv.leapfrog.core.PoseType;
import ru.chsv.leapfrog.core.Rating;
import ru.chsv.leapfrog.net.Payloads.LeapAnimS2C;
import ru.chsv.leapfrog.net.Payloads.LeapBeginS2C;
import ru.chsv.leapfrog.net.Payloads.LeapEndS2C;
import ru.chsv.leapfrog.net.Payloads.LeapFlightS2C;
import ru.chsv.leapfrog.net.Payloads.LeapLandC2S;
import ru.chsv.leapfrog.net.Payloads.LeapResultC2S;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Серверная логика чехарды: подбор цепочки, конечный автомат QTE → полёт → приземление, комбо.
 * Сервер авторитетен: клиент присылает только «куда нажал», оценку и траекторию считает сервер (общий core).
 */
public final class LeapService {
    private static final int LAND_WAIT_TICKS = 8;
    private static final double LATERAL_LIMIT = 1.1;
    private static final double VERTICAL_LIMIT = 1.5;

    private static final Map<UUID, LeapSession> SESSIONS = new HashMap<>();
    private static final Map<UUID, Long> COOLDOWN = new HashMap<>();
    private static int nextId = 1;

    private LeapService() {
    }

    public static boolean inSession(ServerPlayer p) {
        return SESSIONS.containsKey(p.getUUID());
    }

    // ------------------------------------------------------------------ старт

    public static void start(ServerPlayer p) {
        long now = p.level().getGameTime();
        Long cd = COOLDOWN.get(p.getUUID());
        if (SESSIONS.containsKey(p.getUUID()) || (cd != null && now < cd)) return;
        if (PoseManager.get(p).active() || !p.onGround() || p.isPassenger() || p.isSpectator()) return;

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
            if (along > 0 && lateral <= LATERAL_LIMIT && Math.abs(o.getY() - origin.y) <= VERTICAL_LIMIT) {
                cands.add(new Cand(o, along));
            }
        }
        cands.sort(Comparator.comparingDouble(Cand::along));
        double[] arr = cands.stream().mapToDouble(Cand::along).toArray();

        List<Integer> chain = new ArrayList<>(ChainPlanner.chain(arr,
                LeapConfig.REACH_MIN.get(), LeapConfig.REACH_MAX.get(), LeapConfig.LINK_GAP.get()));
        int max = LeapConfig.MAX_CHAIN.get();
        while (chain.size() > max) chain.remove(chain.size() - 1);
        if (chain.isEmpty()) {
            p.displayClientMessage(Component.translatable("message.chsv_leapfrog.no_target"), true);
            return;
        }

        List<UUID> bases = new ArrayList<>();
        for (int idx : chain) bases.add(cands.get(idx).player().getUUID());

        LeapStyle style = LeapStyle.fromRunUp(p.isSprinting());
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
            // Следующий успел встать из позы: заход заканчивается здесь.
            end(p, s, 0, true);
            return;
        }
        int idx = s.chain.get(s.hop);
        double distance = Math.max(0.6, s.along[idx] - (s.hop == 0 ? 0.0 : alongOf(s, p)));
        double gap = ChainPlanner.gapAfter(s.along, idx);
        double difficulty = LeapConfig.DIFFICULTY.get();
        boolean full = s.hop == 0;

        s.plan = LeapPlan.create(s.style, baseType, distance, gap, difficulty);
        s.phase = LeapSession.Phase.AWAIT_QTE;
        s.phaseStart = p.level().getGameTime();
        s.qteTimeoutTicks = (int) Math.ceil(s.plan.maxQteSeconds(full) * 20.0) + LeapConfig.QTE_GRACE_TICKS.get();
        s.landReceived = false;

        PacketDistributor.sendToPlayer(p, new LeapBeginS2C(s.id, s.hop, s.chain.size(), s.style.ordinal(),
                baseType.id, distance, gap, difficulty, full, s.lastLandOrdinal, s.combo));
    }

    // ------------------------------------------------------------------ ответы клиента

    public static void onResult(ServerPlayer p, LeapResultC2S r) {
        LeapSession s = SESSIONS.get(p.getUUID());
        if (s == null || s.id != r.sessionId() || s.hop != r.hop() || s.phase != LeapSession.Phase.AWAIT_QTE) return;

        boolean full = s.hop == 0;
        LeapPlan plan = s.plan;
        Rating angleR = plan.angle().rate(r.angle());
        // В повторных прыжках цепочки сила и руки не запрашиваются: берём идеальные значения.
        double power = full ? r.power() : plan.power().center();
        Rating powerR = full ? plan.power().rate(power) : Rating.GOOD;
        Rating handsR = full ? plan.hands().rate(r.hands()) : Rating.GOOD;

        s.outcome = LeapOutcome.compute(plan, r.angle(), power, handsR);
        long now = p.level().getGameTime();
        s.phase = LeapSession.Phase.FLIGHT;
        s.phaseStart = now;
        s.flightEnd = now + s.outcome.durationTicks();
        s.landReceived = false;
        s.lastLand = null;

        LeapOutcome o = s.outcome;
        PacketDistributor.sendToPlayer(p, new LeapFlightS2C(s.id, s.hop, o.apex(), o.travel(), o.landOffset(),
                o.durationTicks(), o.clipped(), o.tooTight(), o.overshoot(), s.dir.x, s.dir.z,
                angleR.ordinal(), powerR.ordinal(), handsR.ordinal()));
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(p, new LeapAnimS2C(p.getId(), 1, o.durationTicks()));

        // Лёгкий толчок руками: стоящий слегка подаётся вперёд.
        ServerPlayer base = p.server.getPlayerList().getPlayer(s.bases.get(s.hop));
        if (base != null && o.shove() > 0) {
            base.setDeltaMovement(base.getDeltaMovement().add(s.dir.x * o.shove(), 0, s.dir.z * o.shove()));
            base.hurtMarked = true;
        }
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
                    if (s.landReceived || now - s.phaseStart > LAND_WAIT_TICKS) finishHop(p, s);
                }
            }
        }
    }

    // ------------------------------------------------------------------ итоги прыжка

    private static void finishHop(ServerPlayer p, LeapSession s) {
        LeapOutcome o = s.outcome;
        Rating land = s.landReceived ? s.plan.land().rate(s.landValue) : Rating.MISS;
        s.lastLand = land;
        s.lastLandOrdinal = land.ordinal();
        p.fallDistance = 0;

        boolean clean = !o.clipped() && land != Rating.MISS;
        int points = land.points + (o.clipped() ? 0 : 2);
        s.score += points * (1 + s.combo);
        s.combo = clean ? s.combo + 1 : 0;

        int stumble = LeapOutcome.stumbleTicks(land, o.clipped(), LeapConfig.STUMBLE_TICKS.get());
        if (stumble > 0) {
            p.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, stumble, 2, false, false, false));
            PacketDistributor.sendToPlayersTrackingEntityAndSelf(p, new LeapAnimS2C(p.getId(), 2, stumble));
        } else if (land == Rating.PERFECT) {
            PacketDistributor.sendToPlayersTrackingEntityAndSelf(p, new LeapAnimS2C(p.getId(), 3, 8));
        }
        effects(p, false, o.clipped(), land == Rating.PERFECT);

        if (clean && s.hop + 1 < s.chain.size()) {
            s.hop++;
            beginHop(p, s);
        } else {
            end(p, s, o.clipped() || land == Rating.MISS ? 1 : 0, !o.clipped());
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

        int finalPose = 0;
        if (takePose && reason != 2 && LeapConfig.FINISH_IN_POSE.get()) {
            ServerPlayer last = p.server.getPlayerList().getPlayer(s.bases.get(Math.min(s.hop, s.bases.size() - 1)));
            PoseType t = last == null ? PoseType.O : PoseManager.get(last);
            if (!t.active()) t = LeapConfig.defaultPose();
            finalPose = PoseManager.set(p, t).id;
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

    // ------------------------------------------------------------------ эффекты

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
