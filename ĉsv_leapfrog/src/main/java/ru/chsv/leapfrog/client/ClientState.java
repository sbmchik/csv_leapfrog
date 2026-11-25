package ru.chsv.leapfrog.client;

import net.minecraft.client.CameraType;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import ru.chsv.leapfrog.core.LeapPlan;
import ru.chsv.leapfrog.core.LeapStyle;
import ru.chsv.leapfrog.core.PoseType;
import ru.chsv.leapfrog.core.QteSetup;
import ru.chsv.leapfrog.core.Rating;
import ru.chsv.leapfrog.net.Payloads.LeapFlightS2C;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Всё клиентское состояние мода: позы игроков, анимации, текущий заход локального игрока. */
public final class ClientState {
    private ClientState() {
    }

    /** Тики клиента (для анимаций моделей). */
    public static int ticks;

    public static final Map<Integer, PoseType> POSES = new HashMap<>();
    public static final Map<Integer, Anim> ANIMS = new HashMap<>();

    /** Текущий заход локального игрока или null. */
    public static Session session;
    /** Последний результат для показа на экране. */
    public static Result lastResult;

    /** Моменты (секунды) для кинематографичных полос и тряски камеры при приземлении. */
    public static double cinemaBegan = -100, cinemaEnded = -100, shakeAt = -100;
    public static float shakeAmp;
    /** Пока тик меньше этого значения, ввод движения заморожен (ждём ответ сервера на запрос чехарды). */
    public static int pendingLeapUntil = -1;
    public static int lastLeapRequestTick = -1000;

    /** Плавные переходы между позами (для анимации входа и выхода). */
    public static final Map<Integer, PoseChange> CHANGES = new HashMap<>();

    public record PoseChange(PoseType from, PoseType to, int tick) {
    }

    public static double nowSec() {
        return System.nanoTime() / 1.0e9;
    }

    public static PoseType poseOf(int entityId) {
        return POSES.getOrDefault(entityId, PoseType.NONE);
    }

    public static void reset() {
        POSES.clear();
        ANIMS.clear();
        CHANGES.clear();
        session = null;
        lastResult = null;
        cinemaBegan = cinemaEnded = shakeAt = -100;
        pendingLeapUntil = -1;
        lastLeapRequestTick = -1000;
        ticks = 0;
    }

    /** Анимация модели: kind 1 — полёт, 2 — спотыкание, 3 — эффектное приземление, 4 — падение (variant 0..5). */
    public record Anim(int kind, int startTick, int durationTicks, int variant) {
        public float progress(float partial) {
            if (durationTicks <= 0) return 1f;
            return (ticks + partial - startTick) / (float) durationTicks;
        }
    }

    /** Итог захода для табло. reason: 0 — чисто, 1 — споткнулся, 2 — прервано. */
    public record Result(int reason, int score, int combo, double shownAt) {
    }

    /** Всплывающая оценка. */
    public record Popup(Component text, int color, double at) {
    }

    public static final class Session {
        public enum Phase {QTE, FLIGHT, WAIT}

        public final int id;
        public int hop;
        public int hopCount;
        public LeapStyle style;
        public PoseType base;
        public LeapPlan plan;
        public boolean full;
        public Phase phase = Phase.QTE;

        public final List<QteSetup> stages = new ArrayList<>();
        public int stageIdx;
        public double stageStart;
        public final double[] values = new double[3];
        public final Rating[] ratings = new Rating[3];

        public final double sessionStart = nowSec();
        public double hopStart = nowSec();
        public double introUntil;

        public LeapFlightS2C flight;
        public Vec3 flightOrigin;
        public double flightStart;
        public double flightEnd;
        public int flightTick;
        public double ringStart;
        public boolean landSent;
        public boolean shaken;

        /** Фокус (слоу-мо) и разбег до точки отрыва. */
        public boolean focus;
        public double runLen;
        public double ox, oz, dirX, dirZ;
        public boolean runDone = true;
        public boolean qteDone;
        public boolean resultSent;
        /** Время (сек), за которое разбег естественно доходит почти до точки отрыва, и конец последнего рывка от нажатия. */
        public double runBudget;
        public double boostUntil;

        public int combo;
        public int score;
        public int prevLand = -1;
        public double landAt;
        public Rating landRating;

        public CameraType savedCamera;
        public boolean cameraForced;

        public final List<Popup> popups = new ArrayList<>();

        public Session(int id) {
            this.id = id;
        }

        public QteSetup stage() {
            return stageIdx < stages.size() ? stages.get(stageIdx) : null;
        }
    }
}
