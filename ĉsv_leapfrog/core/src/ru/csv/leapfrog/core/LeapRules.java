package ru.csv.leapfrog.core;

/** Общие правила чехарды: допуски, разбег и выбор падения. Без зависимостей от Minecraft. */
public final class LeapRules {
    private LeapRules() {
    }

    /** Насколько в сторону от линии прыжка может стоять цель, блоки. */
    public static final double LATERAL_LIMIT = 1.1;
    public static final double VERTICAL_LIMIT = 1.5;
    /** Если прыгающий ушёл от линии дальше этого, заход срывается («помешали»). */
    public static final double LATERAL_ABORT = 1.6;

    /** Дистанция до стоящего в момент отрыва при разбеге (V): всё, что дальше, пробегается. */
    public static final double TAKEOFF_V = 2.6;
    /** Шаг разбега за клиентский тик, блоки (спринт). */
    public static final double RUN_SPEED = 0.28;
    /** Во сколько раз клиент прыгающего замедляет свой тик в режиме фокуса. Сервер считает по этому числу. */
    public static final double FOCUS_FACTOR = 0.35;

    public static final int FALL_TICKS = 44;
    public static final int FALL_VARIANTS = 6;

    /** Дистанция, на которую рассчитан прыжок. При разбеге он всегда стартует с точки отрыва. */
    public static double flightDistance(LeapStyle style, double distance) {
        return style == LeapStyle.V ? Math.min(distance, TAKEOFF_V) : distance;
    }

    /** Сколько блоков надо пробежать до точки отрыва. */
    public static double runLength(LeapStyle style, double distance) {
        return style == LeapStyle.V ? Math.max(0.0, distance - TAKEOFF_V) : 0.0;
    }

    public static int runTicks(double runLength) {
        return (int) Math.ceil(runLength / RUN_SPEED);
    }

    /** Множитель серверного времени: в фокусе клиент идёт медленнее, и сервер ждёт соответственно дольше. */
    public static double timeScale(LeapStyle style) {
        return style == LeapStyle.V ? 1.0 / FOCUS_FACTOR : 1.0;
    }

    /**
     * Выбор падения.
     *
     * @param chance  случайное 0..1: проходит ли «может упасть» при посредственном приземлении
     * @param pick    случайное 0..1: какой вариант из подходящих
     * @return вариант 0..5 или -1, если обошлось спотыканием
     *         (0 лицом вниз, 1 на спину, 2/3 на бок, 4 кувырок, 5 звезда)
     */
    public static int pickFall(boolean clipped, Rating landing, boolean focus, double chance, double pick) {
        int[] pool;
        if (clipped) {
            pool = new int[]{0, 4, 2, 3, 1};
        } else if (landing == Rating.MISS) {
            pool = new int[]{1, 5, 0, 2, 3};
        } else if (landing == Rating.OK && chance < (focus ? 0.35 : 0.20)) {
            pool = new int[]{2, 3, 0};
        } else {
            return -1;
        }
        int i = (int) (Math.max(0.0, Math.min(0.999999, pick)) * pool.length);
        return pool[i];
    }

    // ------------------------------------------------------------------ опыт

    /** Худший чистый прыжок даёт столько от максимума (идеальный даёт 1.0). */
    public static final double XP_MIN_SHARE = 0.4;

    /** Качество прыжка 0..1: среднее множителей оценок тех стадий, что были в этом прыжке. */
    public static double quality(Rating... rated) {
        if (rated == null || rated.length == 0) return 0.0;
        double sum = 0.0;
        for (Rating r : rated) sum += r.multiplier;
        return sum / rated.length;
    }

    /**
     * Доля шкалы текущего уровня за чистый прыжок: {@code base} (по умолчанию 0.25) для идеального прыжка,
     * хуже качество — меньше (до {@link #XP_MIN_SHARE} от базы), всё умножается на {@code multiplier}.
     */
    public static double xpFraction(double base, double multiplier, double quality) {
        double q = Math.max(0.0, Math.min(1.0, quality));
        return Math.max(0.0, base) * Math.max(0.0, multiplier) * (XP_MIN_SHARE + (1.0 - XP_MIN_SHARE) * q);
    }

    // ------------------------------------------------------------------ разбег в слоу-мо

    /** Максимальный шаг рывка (блоков за тик) после нажатия QTE и на финальном отрезке: во столько раз быстрее обычного. */
    public static final double BURST_FACTOR = 1.6;
    /** Минимальный «трусцой» шаг, чтобы анимация бега не замирала, пока идёт QTE (блоков за тик). */
    public static final double JOG_STEP = 0.1;

    /** Сколько блоков не добегаем до точки отрыва, пока QTE не закончено: последний рывок делается после финального нажатия. */
    public static double runReserve(double runLen) {
        return Math.min(0.5, Math.max(0.0, runLen) * 0.2);
    }

    /** Время, за которое разбег «естественно» доходит почти до точки отрыва: суммарная длительность стадий с запасом. */
    public static double runBudget(double sumStageSeconds) {
        return Math.max(0.5, sumStageSeconds * 1.25);
    }

    /**
     * Где должен быть бегущий (блоков от старта разбега). Бежит всё время QTE: по времени равномерно, каждое нажатие
     * подтягивает его вперёд (не меньше доли пройденных стадий), после финального нажатия добегает до конца.
     *
     * @param runLen      длина разбега
     * @param elapsedSec  секунд с начала QTE (реальных, слоу-мо их не растягивает)
     * @param budgetSec   {@link #runBudget}
     * @param stagesDone  сколько стадий уже нажато
     * @param stagesTotal сколько стадий всего
     * @param qteDone     все стадии нажаты
     */
    public static double runTarget(double runLen, double elapsedSec, double budgetSec,
                                   int stagesDone, int stagesTotal, boolean qteDone) {
        if (runLen <= 0.0) return 0.0;
        if (qteDone) return runLen;
        double reach = runLen - runReserve(runLen);
        double byTime = reach * Math.max(0.0, Math.min(1.0, elapsedSec / Math.max(0.2, budgetSec)));
        double byPress = stagesTotal <= 0 ? 0.0
                : reach * Math.max(0.0, Math.min(1.0, stagesDone / (double) stagesTotal));
        return Math.max(byTime, byPress);
    }

    /**
     * Шаг разбега за тик.
     *
     * @param traveled уже пройдено вдоль разбега
     * @param boosting только что было нажатие QTE (рывок)
     */
    public static double runStep(double runLen, double traveled, double target, boolean qteDone, boolean boosting) {
        double remaining = runLen - traveled;
        if (remaining <= 0.0) return 0.0;
        double cap = RUN_SPEED * (qteDone || boosting ? BURST_FACTOR : 1.0);
        double step = Math.min(Math.max(0.0, target - traveled), cap);
        if (!qteDone) {
            double reach = runLen - runReserve(runLen);
            if (traveled < reach) step = Math.max(step, Math.min(JOG_STEP, reach - traveled));
        }
        return Math.min(step, remaining);
    }
}
