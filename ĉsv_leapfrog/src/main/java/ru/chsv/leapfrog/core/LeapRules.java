package ru.chsv.leapfrog.core;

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
}
