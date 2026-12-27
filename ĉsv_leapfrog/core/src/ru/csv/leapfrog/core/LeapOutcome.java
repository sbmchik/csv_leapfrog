package ru.csv.leapfrog.core;

/**
 * Итог одного прыжка через одного стоящего.
 *
 * @param apex          высота дуги над стартом, блоки
 * @param travel        горизонтальная длина полёта от точки старта, блоки
 * @param landOffset    на сколько дальше центра стоящего приземлился прыгающий
 * @param durationTicks длительность полёта в тиках
 * @param clipped       задел спину или приземлился на неё: спотыкание
 * @param tooTight      впереди слишком мало места между стоящими
 * @param overshoot     пришлось обрезать дальность, чтобы не врезаться в следующего
 * @param shove         сила толчка руками (в блоках/тик), стоящий чуть подаётся вперёд
 */
public final class LeapOutcome {
    private final double apex;
    private final double travel;
    private final double landOffset;
    private final int durationTicks;
    private final boolean clipped;
    private final boolean tooTight;
    private final boolean overshoot;
    private final double shove;

    public LeapOutcome(double apex, double travel, double landOffset, int durationTicks,
                       boolean clipped, boolean tooTight, boolean overshoot, double shove) {
        this.apex = apex;
        this.travel = travel;
        this.landOffset = landOffset;
        this.durationTicks = durationTicks;
        this.clipped = clipped;
        this.tooTight = tooTight;
        this.overshoot = overshoot;
        this.shove = shove;
    }

    public double apex() { return apex; }
    public double travel() { return travel; }
    public double landOffset() { return landOffset; }
    public int durationTicks() { return durationTicks; }
    public boolean clipped() { return clipped; }
    public boolean tooTight() { return tooTight; }
    public boolean overshoot() { return overshoot; }
    public double shove() { return shove; }

    public static final double MIN_CLEARANCE = 0.08;
    public static final double MIN_LAND_OFFSET = 0.80;
    public static final double SAFE_MARGIN = 0.90;
    public static final double MIN_GAP = 1.70;

    public static LeapOutcome compute(LeapPlan plan, double angleValue, double powerValue, Rating hands) {
        double a = Qte.clampValue(angleValue, QteSetup.Kind.ANGLE);
        double p = Qte.clampValue(powerValue, QteSetup.Kind.POWER);

        double apex = Qte.lerp(LeapPlan.APEX_MIN, LeapPlan.APEX_MAX, a)
                + plan.style().handsApexBonus * hands.multiplier;
        double travel = Qte.lerp(LeapPlan.TRAVEL_MIN, LeapPlan.TRAVEL_MAX, p) * plan.style().reachScale;
        double landOffset = travel - plan.distance();

        boolean tooTight = Double.isFinite(plan.gapToNext()) && plan.gapToNext() < MIN_GAP;
        boolean clipped = tooTight
                || apex - plan.base().backHeight < MIN_CLEARANCE
                || landOffset < MIN_LAND_OFFSET;

        boolean overshoot = false;
        if (!clipped && Double.isFinite(plan.gapToNext())) {
            double maxOffset = plan.gapToNext() - SAFE_MARGIN;
            if (landOffset > maxOffset) {
                landOffset = Math.max(MIN_LAND_OFFSET, maxOffset);
                travel = plan.distance() + landOffset;
                overshoot = true;
            }
        }

        if (clipped) {
            // Споткнулся об спину: падает чуть не долетев.
            travel = Math.max(0.5, plan.distance() - 0.6);
            landOffset = travel - plan.distance();
            apex = Math.min(apex, plan.base().backHeight + 0.15) * 0.8;
        }

        int ticks = (int) Math.round((10 + apex * 3.0 + travel * 0.8) * plan.style().durationScale);
        ticks = Math.max(8, Math.min(26, ticks));
        // Лёгкий толчок руками: стоящий подаётся вперёд на ~0.3 блока, не больше (иначе рвётся зазор цепочки).
        double shove = clipped ? 0.0 : 0.06 * hands.multiplier;

        return new LeapOutcome(apex, travel, landOffset, ticks, clipped, tooTight, overshoot, shove);
    }

    /** Горизонталь (блоки от старта) в момент t01 = 0..1. */
    public double horizontalAt(double t01) {
        return travel * Qte.clamp(t01, 0, 1);
    }

    /** Высота над стартом (блоки) в момент t01 = 0..1: парабола с вершиной {@code apex} в середине. */
    public double heightAt(double t01) {
        double t = Qte.clamp(t01, 0, 1);
        return 4.0 * apex * t * (1.0 - t);
    }

    /** Сколько тиков спотыкается после приземления в зависимости от оценки кольца. */
    public static int stumbleTicks(Rating landing, boolean clipped, int baseTicks) {
        if (clipped) return baseTicks;
        switch (landing) {
            case PERFECT:
            case GOOD:
                return 0;
            case OK:
                return baseTicks / 3;
            default:
                return baseTicks;
        }
    }
}
