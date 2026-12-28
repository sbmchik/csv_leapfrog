package ru.csv.leapfrog.client;

import ru.csv.leapfrog.core.LeapPlan;
import ru.csv.leapfrog.core.LeapStyle;
import ru.csv.leapfrog.core.PoseType;
import ru.csv.leapfrog.core.QteSetup;
import ru.csv.leapfrog.core.Rating;
import ru.csv.leapfrog.net.Messages.LeapFlightS2C;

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

    public static final Map<Integer, PoseType> POSES = new HashMap<Integer, PoseType>();
    public static final Map<Integer, Anim> ANIMS = new HashMap<Integer, Anim>();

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
    /** Пока тик меньше этого значения, обычный прыжок подавлен (настоящий делает мод). */
    public static int noJumpUntil = -1;

    /** Плавные переходы между позами (для анимации входа и выхода). */
    public static final Map<Integer, PoseChange> CHANGES = new HashMap<Integer, PoseChange>();

    public static final class PoseChange {
        public final PoseType from;
        public final PoseType to;
        public final int tick;

        public PoseChange(PoseType from, PoseType to, int tick) {
            this.from = from;
            this.to = to;
            this.tick = tick;
        }
    }

    public static double nowSec() {
        return System.nanoTime() / 1.0e9;
    }

    public static PoseType poseOf(int entityId) {
        PoseType t = POSES.get(entityId);
        return t == null ? PoseType.NONE : t;
    }

    public static void reset() {
        POSES.clear();
        ANIMS.clear();
        CHANGES.clear();
        session = null;
        lastResult = null;
        cinemaBegan = cinemaEnded = shakeAt = -100;
        pendingLeapUntil = -1;
        noJumpUntil = -1;
        lastLeapRequestTick = -1000;
        ticks = 0;
    }

    /** Анимация модели: kind 1 — полёт, 2 — спотыкание, 3 — эффектное приземление, 4 — падение (variant 0..5). */
    public static final class Anim {
        public final int kind;
        public final int startTick;
        public final int durationTicks;
        public final int variant;

        public Anim(int kind, int startTick, int durationTicks, int variant) {
            this.kind = kind;
            this.startTick = startTick;
            this.durationTicks = durationTicks;
            this.variant = variant;
        }

        public float progress(float partial) {
            if (durationTicks <= 0) return 1f;
            return (ticks + partial - startTick) / (float) durationTicks;
        }
    }

    /** Итог захода для табло. reason: 0 — чисто, 1 — споткнулся, 2 — прервано, 3 — помешали. */
    public static final class Result {
        public final int reason;
        public final int score;
        public final int combo;
        public final double shownAt;

        public Result(int reason, int score, int combo, double shownAt) {
            this.reason = reason;
            this.score = score;
            this.combo = combo;
            this.shownAt = shownAt;
        }
    }

    /** Всплывающая оценка (текст уже переведён). */
    public static final class Popup {
        public final String text;
        public final int color;
        public final double at;

        public Popup(String text, int color, double at) {
            this.text = text;
            this.color = color;
            this.at = at;
        }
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

        public final List<QteSetup> stages = new ArrayList<QteSetup>();
        public int stageIdx;
        public double stageStart;
        public final double[] values = new double[3];
        public final Rating[] ratings = new Rating[3];

        public final double sessionStart = nowSec();
        public double hopStart = nowSec();
        public double introUntil;

        public LeapFlightS2C flight;
        public double[] flightOrigin;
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

        public int savedCamera;
        public boolean cameraForced;

        public final List<Popup> popups = new ArrayList<Popup>();

        public Session(int id) {
            this.id = id;
        }

        public QteSetup stage() {
            return stageIdx < stages.size() ? stages.get(stageIdx) : null;
        }
    }
}
