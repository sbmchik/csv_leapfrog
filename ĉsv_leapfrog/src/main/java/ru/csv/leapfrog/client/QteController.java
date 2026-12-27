package ru.csv.leapfrog.client;

import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import ru.csv.leapfrog.config.ClientConfig;
import ru.csv.leapfrog.core.LeapOutcome;
import ru.csv.leapfrog.core.LeapPlan;
import ru.csv.leapfrog.core.LeapRules;
import ru.csv.leapfrog.core.LeapStyle;
import ru.csv.leapfrog.core.PoseType;
import ru.csv.leapfrog.core.Qte;
import ru.csv.leapfrog.core.QteSetup;
import ru.csv.leapfrog.core.Rating;
import ru.csv.leapfrog.net.Payloads.LeapBeginS2C;
import ru.csv.leapfrog.net.Payloads.LeapEndS2C;
import ru.csv.leapfrog.net.Payloads.LeapFlightS2C;
import ru.csv.leapfrog.net.Payloads.LeapLandC2S;
import ru.csv.leapfrog.net.Payloads.LeapResultC2S;

import static ru.csv.leapfrog.client.ClientState.nowSec;

/**
 * Клиентский контроллер QTE: запускает стадии, принимает нажатия, ведёт игрока по разбегу и по дуге полёта.
 * Решения принимает сервер: здесь только ввод, тайминги и отображение. Все тайминги в реальных секундах,
 * поэтому слоу-мо (замедленные клиентские тики) их не растягивает: успеть нужно так же быстро.
 */
public final class QteController {
    private static final double LAND_LATE_SEC = 0.30;
    private static final double SESSION_WATCHDOG_SEC = 60.0;
    private static final double PRESS_DEBOUNCE_SEC = 0.08;

    private QteController() {
    }

    // ------------------------------------------------------------------ события сервера

    public static void begin(LeapBeginS2C m) {
        Minecraft mc = Minecraft.getInstance();
        ClientState.Session s = ClientState.session;
        if (s == null || s.id != m.sessionId()) {
            s = new ClientState.Session(m.sessionId());
            ClientState.session = s;
            ClientState.lastResult = null;
            ClientState.cinemaBegan = nowSec();
            ClientState.cinemaEnded = -100;
            ClientState.pendingLeapUntil = -1;
            Replay.onSessionBegin(m);
            applyCamera(mc, s);
            s.introUntil = nowSec() + 0.9;
        }
        LeapStyle[] styles = LeapStyle.values();
        s.hop = m.hop();
        s.hopCount = m.hopCount();
        s.style = styles[Math.max(0, Math.min(styles.length - 1, m.style()))];
        s.base = PoseType.byId(m.baseId());
        s.full = m.fullQte();
        s.combo = m.combo();
        s.prevLand = m.prevLand();
        s.plan = LeapPlan.create(s.style, s.base, m.distance(), m.gapToNext(), m.difficulty());

        s.focus = m.focus();
        s.ox = m.originX();
        s.oz = m.originZ();
        s.dirX = m.dirX();
        s.dirZ = m.dirZ();
        s.runLen = m.runLen();
        s.runDone = s.runLen <= 0.05;
        s.qteDone = false;
        s.resultSent = false;

        s.stages.clear();
        s.stages.add(s.plan.angle());
        if (s.full) {
            s.stages.add(s.plan.power());
            s.stages.add(s.plan.hands());
        }
        double stagesSum = 0.0;
        for (QteSetup q : s.stages) stagesSum += q.seconds();
        s.runBudget = LeapRules.runBudget(stagesSum);
        s.boostUntil = 0.0;
        s.stageIdx = 0;
        s.stageStart = nowSec();
        s.hopStart = s.stageStart;
        s.phase = ClientState.Session.Phase.QTE;
        s.flight = null;
        s.landSent = false;
        s.shaken = false;
        s.ratings[0] = s.ratings[1] = s.ratings[2] = null;
        uiSound(mc, 1.2f);
    }

    public static void flight(LeapFlightS2C m) {
        Minecraft mc = Minecraft.getInstance();
        ClientState.Session s = ClientState.session;
        LocalPlayer p = mc.player;
        if (s == null || s.id != m.sessionId() || p == null) return;

        Replay.onFlight();
        s.flight = m;
        s.phase = ClientState.Session.Phase.FLIGHT;
        s.flightOrigin = p.position();
        s.flightStart = nowSec();
        // Реальная длительность: в фокусе клиентские тики идут медленнее, и полёт растягивается.
        s.flightEnd = s.flightStart + m.ticks() / (20.0 * FocusFx.sessionTimeFactor(s));
        s.flightTick = 0;
        s.landSent = false;
        s.shaken = false;
        s.landRating = null;
        s.ringStart = s.flightEnd - s.plan.land().seconds();

        Rating a = Rating.byOrdinal(m.angleRating());
        popup(s, Component.translatable("hud.csv_leapfrog.stage.angle").append(": ")
                .append(Component.translatable(ratingKey(a))), ratingColor(a));
        if (s.full) {
            Rating pw = Rating.byOrdinal(m.powerRating());
            Rating h = Rating.byOrdinal(m.handsRating());
            popup(s, Component.translatable("hud.csv_leapfrog.stage.power").append(": ")
                    .append(Component.translatable(ratingKey(pw))), ratingColor(pw));
            popup(s, Component.translatable("hud.csv_leapfrog.stage.hands").append(": ")
                    .append(Component.translatable(ratingKey(h))), ratingColor(h));
        }
        if (m.clipped()) {
            popup(s, Component.translatable(m.tooTight() ? "hud.csv_leapfrog.too_tight" : "hud.csv_leapfrog.clipped"),
                    0xFFFF5555);
        }
    }

    public static void end(LeapEndS2C m) {
        Minecraft mc = Minecraft.getInstance();
        ClientState.Session s = ClientState.session;
        if (s != null && s.id == m.sessionId()) {
            restoreCamera(mc, s);
            ClientState.session = null;
            ClientState.cinemaEnded = nowSec();
            Replay.onEnd();
        }
        ClientState.lastResult = new ClientState.Result(m.reason(), m.score(), m.combo(), nowSec());
        if (m.reason() == 0) {
            mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.0f));
        } else if (m.reason() == 1 || m.reason() == 3) {
            uiSound(mc, 0.6f);
        }
    }

    /** Аварийный сброс (выход с сервера, смена мира, зависший заход). */
    public static void abortLocal() {
        ClientState.Session s = ClientState.session;
        if (s != null) {
            restoreCamera(Minecraft.getInstance(), s);
            ClientState.cinemaEnded = nowSec();
            Replay.cancelRecording();
        }
        ClientState.session = null;
        ClientState.pendingLeapUntil = -1;
    }

    // ------------------------------------------------------------------ ввод

    /**
     * Нажата кнопка действия (пробел / клавиша чехарды / левая кнопка мыши).
     *
     * @return true, если нажатие поглощено QTE
     */
    public static boolean onPress() {
        ClientState.Session s = ClientState.session;
        if (s == null) return false;
        double now = nowSec();

        if (s.phase == ClientState.Session.Phase.QTE) {
            QteSetup st = s.stage();
            if (st == null) return true;
            double t = now - s.stageStart;
            if (t < PRESS_DEBOUNCE_SEC) return true;
            record(s, st, Qte.markerAt(st, t));
            return true;
        }
        if (s.flight != null && s.flight.hop() == s.hop && !s.landSent) {
            double t = now - s.ringStart;
            if (t < 0) return true; // кольцо ещё не появилось
            QteSetup land = s.plan.land();
            sendLand(s, Qte.clampValue(t / land.seconds(), land.kind()));
        }
        return true;
    }

    private static void record(ClientState.Session s, QteSetup st, double value) {
        int idx = switch (st.kind()) {
            case ANGLE -> 0;
            case POWER -> 1;
            default -> 2;
        };
        s.values[idx] = value;
        Rating r = st.rate(value);
        s.ratings[idx] = r;
        uiSound(Minecraft.getInstance(), r == Rating.PERFECT ? 1.8f : r == Rating.MISS ? 0.5f : 1.2f);

        s.stageIdx++;
        s.stageStart = nowSec();
        s.boostUntil = s.stageStart + 0.30; // каждое нажатие подталкивает бегущего вперёд
        if (s.stageIdx >= s.stages.size()) {
            s.qteDone = true;
            s.phase = ClientState.Session.Phase.WAIT;
            trySendResult(s);
        }
    }

    /** Результат уходит на сервер, когда все стадии нажаты И прыгающий добежал до точки отрыва. */
    private static void trySendResult(ClientState.Session s) {
        if (s.qteDone && s.runDone && !s.resultSent) {
            s.resultSent = true;
            PacketDistributor.sendToServer(new LeapResultC2S(s.id, s.hop, s.values[0], s.values[1], s.values[2]));
        }
    }

    private static void sendLand(ClientState.Session s, double value) {
        s.landSent = true;
        Rating r = s.plan.land().rate(value);
        s.landRating = r;
        s.landAt = nowSec();
        popup(s, Component.translatable("hud.csv_leapfrog.stage.land").append(": ")
                .append(Component.translatable(ratingKey(r))), ratingColor(r));
        uiSound(Minecraft.getInstance(), r == Rating.PERFECT ? 1.8f : r == Rating.MISS ? 0.5f : 1.2f);
        PacketDistributor.sendToServer(new LeapLandC2S(s.id, s.hop, value));
    }

    // ------------------------------------------------------------------ тики

    /** Раз в клиентский тик (конец тика): таймауты стадий и приземления. */
    public static void tick() {
        ClientState.Session s = ClientState.session;
        if (s == null) return;
        double now = nowSec();

        if (now - s.hopStart > SESSION_WATCHDOG_SEC) {
            abortLocal();
            return;
        }
        if (s.phase == ClientState.Session.Phase.QTE) {
            QteSetup st = s.stage();
            if (st != null) {
                double limit = st.kind().isRing() ? st.seconds() * 1.25 : st.seconds() * 2.0;
                if (now - s.stageStart > limit) {
                    record(s, st, LeapPlan.fallbackValue(st));
                }
            }
        } else if (s.flight != null && s.flight.hop() == s.hop && !s.landSent && now > s.flightEnd + LAND_LATE_SEC) {
            sendLand(s, 1.25);
        }
        if (s.phase == ClientState.Session.Phase.FLIGHT && s.flight != null && s.flightTick >= s.flight.ticks()) {
            s.phase = ClientState.Session.Phase.WAIT;
        }
        // Касание земли: тряска камеры, сила зависит от качества приземления.
        if (s.flight != null && s.flight.hop() == s.hop && !s.shaken && now >= s.flightEnd) {
            s.shaken = true;
            Rating lr = s.landRating == null ? Rating.MISS : s.landRating;
            ClientState.shakeAt = now;
            ClientState.shakeAmp = s.flight.clipped() ? 2.2f : switch (lr) {
                case PERFECT -> 0.35f;
                case GOOD -> 0.8f;
                case OK -> 1.4f;
                case MISS -> 2.2f;
            };
        }
        s.popups.removeIf(pp -> now - pp.at() > 1.6);
    }

    /** Перед физикой тика локального игрока: ведём его по разбегу, а потом по параболе полёта. */
    public static void steerPlayer(LocalPlayer p) {
        ClientState.Session s = ClientState.session;
        if (s == null) return;
        Vec3 dm = p.getDeltaMovement();

        // Разбег: бежим к точке отрыва шагом спринта (в фокусе клиентские тики медленные, и это выглядит как слоу-мо).
        if (s.phase != ClientState.Session.Phase.FLIGHT && s.hop == 0 && s.runLen > 0.05) {
            if (!s.runDone) {
                double traveled = (p.getX() - s.ox) * s.dirX + (p.getZ() - s.oz) * s.dirZ;
                double remaining = s.runLen - traveled;
                if (remaining <= 0.04) {
                    s.runDone = true;
                } else {
                    // Бежит всё время QTE (ванильная анимация бега идёт сама по шагу), нажатия подталкивают,
                    // после финального нажатия добегает до точки отрыва.
                    double now = nowSec();
                    double target = LeapRules.runTarget(s.runLen, now - s.hopStart, s.runBudget,
                            s.stageIdx, s.stages.size(), s.qteDone);
                    double step = LeapRules.runStep(s.runLen, traveled, target, s.qteDone, now < s.boostUntil);
                    p.setDeltaMovement(s.dirX * step, dm.y, s.dirZ * step);
                }
            }
            if (s.runDone) {
                p.setDeltaMovement(0.0, dm.y, 0.0);
            }
        } else if (s.phase != ClientState.Session.Phase.FLIGHT) {
            p.setDeltaMovement(0.0, dm.y, 0.0);
        }
        trySendResult(s);

        if (s.phase != ClientState.Session.Phase.FLIGHT || s.flight == null) return;
        LeapFlightS2C f = s.flight;
        if (s.flightTick >= f.ticks()) return;

        LeapOutcome o = outcomeOf(f);
        double t01 = (s.flightTick + 1) / (double) f.ticks();
        Vec3 o0 = s.flightOrigin;
        Vec3 target = new Vec3(
                o0.x + f.dirX() * o.horizontalAt(t01),
                o0.y + o.heightAt(t01),
                o0.z + f.dirZ() * o.horizontalAt(t01));
        p.setDeltaMovement(target.subtract(p.position()));
        p.fallDistance = 0;
        s.flightTick++;
    }

    public static LeapOutcome outcomeOf(LeapFlightS2C f) {
        return new LeapOutcome(f.apex(), f.travel(), f.landOffset(), f.ticks(), f.clipped(), f.tooTight(),
                f.overshoot(), 0.0);
    }

    // ------------------------------------------------------------------ камера и мелочи

    private static void applyCamera(Minecraft mc, ClientState.Session s) {
        CameraType current = mc.options.getCameraType();
        s.savedCamera = current;
        CameraType wanted = switch (ClientConfig.CAMERA_MODE.get()) {
            case THIRD -> CameraType.THIRD_PERSON_BACK;
            case FIRST -> CameraType.FIRST_PERSON;
            case KEEP -> current;
        };
        if (wanted != current) {
            mc.options.setCameraType(wanted);
            s.cameraForced = true;
        }
    }

    private static void restoreCamera(Minecraft mc, ClientState.Session s) {
        if (s.cameraForced && s.savedCamera != null) {
            mc.options.setCameraType(s.savedCamera);
        }
    }

    static void popup(ClientState.Session s, Component text, int color) {
        s.popups.add(new ClientState.Popup(text, color, nowSec()));
        if (s.popups.size() > 6) s.popups.remove(0);
    }

    static void uiSound(Minecraft mc, float pitch) {
        if (ClientConfig.UI_SOUNDS.get()) {
            mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, pitch));
        }
    }

    public static String ratingKey(Rating r) {
        return "hud.csv_leapfrog.rating." + r.name().toLowerCase();
    }

    public static int ratingColor(Rating r) {
        return switch (r) {
            case PERFECT -> 0xFF55FF55;
            case GOOD -> 0xFFFFFF55;
            case OK -> 0xFFFFAA00;
            case MISS -> 0xFFFF5555;
        };
    }
}
