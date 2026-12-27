package ru.csv.leapfrog.core;

import static ru.csv.leapfrog.core.Qte.clamp;

/**
 * План прыжка: какие QTE-стадии показать и где у них «золотая зона».
 * Зоны зависят от ситуации: чем выше спина (V) — тем круче нужен угол, чем дальше цель — тем сильнее толчок.
 */
public final class LeapPlan {
    private final LeapStyle style;
    private final PoseType base;
    private final double distance;
    private final double gapToNext;
    private final QteSetup angle;
    private final QteSetup power;
    private final QteSetup hands;
    private final QteSetup land;

    public LeapPlan(LeapStyle style, PoseType base, double distance, double gapToNext,
                    QteSetup angle, QteSetup power, QteSetup hands, QteSetup land) {
        this.style = style;
        this.base = base;
        this.distance = distance;
        this.gapToNext = gapToNext;
        this.angle = angle;
        this.power = power;
        this.hands = hands;
        this.land = land;
    }

    public LeapStyle style() { return style; }
    public PoseType base() { return base; }
    public double distance() { return distance; }
    public double gapToNext() { return gapToNext; }
    public QteSetup angle() { return angle; }
    public QteSetup power() { return power; }
    public QteSetup hands() { return hands; }
    public QteSetup land() { return land; }

    // Границы физики прыжка (блоки). Одинаковы на сервере и клиенте.
    public static final double APEX_MIN = 0.50;
    public static final double APEX_MAX = 2.20;
    public static final double TRAVEL_MIN = 1.50;
    public static final double TRAVEL_MAX = 7.00;
    public static final double IDEAL_CLEARANCE = 0.45;

    public static LeapPlan create(LeapStyle style, PoseType base, double distance, double gapToNext, double difficulty) {
        double diff = clamp(difficulty, 0.4, 2.5);
        double perfect = 0.05 / diff;
        double good = 0.12 / diff;
        double ok = 0.22 / diff;
        double w = style.windowScale;

        double apexIdeal = base.backHeight + IDEAL_CLEARANCE;
        double angleCenter = clamp((apexIdeal - APEX_MIN) / (APEX_MAX - APEX_MIN), 0.05, 0.95);

        double landIdeal = style == LeapStyle.V ? 1.7 : 1.4;
        double travelIdeal = (distance + landIdeal) / style.reachScale;
        double powerCenter = clamp((travelIdeal - TRAVEL_MIN) / (TRAVEL_MAX - TRAVEL_MIN), 0.05, 0.95);

        return new LeapPlan(style, base, distance, gapToNext,
                new QteSetup(QteSetup.Kind.ANGLE, angleCenter, perfect, good, ok, 1.10 * w),
                new QteSetup(QteSetup.Kind.POWER, powerCenter, perfect, good, ok, 0.95 * w),
                new QteSetup(QteSetup.Kind.HANDS, 1.0, perfect * 0.8, good * 0.9, ok * 0.9, 0.70 * w),
                new QteSetup(QteSetup.Kind.LAND, 1.0, perfect * 0.8, good * 0.9, ok * 0.9, 0.60 * w));
    }

    /**
     * Максимум времени, которое клиент может потратить на QTE до броска: шкала ходит до двух проходов,
     * кольцо один раз. По этому числу сервер ставит таймаут.
     */
    public double maxQteSeconds(boolean fullQte) {
        double t = angle.seconds() * 2.0;
        if (fullQte) {
            t += power.seconds() * 2.0 + hands.seconds() * 1.25;
        }
        return t;
    }

    /** Для повторных прыжков в цепочке: только шкала угла и приземление, с новой дистанцией. */
    public LeapPlan forNextHop(double newDistance, double newGapToNext, double difficulty) {
        return create(style, base, newDistance, newGapToNext, difficulty);
    }

    /** Значение, если игрок не нажал вовремя: кольцо — «опоздал», шкала — самый дальний от центра край. */
    public static double fallbackValue(QteSetup s) {
        if (s.kind().isRing()) return 1.25;
        return s.center() > 0.5 ? 0.0 : 1.0;
    }
}
