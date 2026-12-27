package ru.csv.leapfrog.core;

import java.util.List;

/** Самотест core без JUnit: java -ea ru.csv.leapfrog.core.CoreSelfTest */
public final class CoreSelfTest {
    private static int checks = 0;

    private static void check(boolean cond, String what) {
        checks++;
        if (!cond) throw new AssertionError("FAIL: " + what);
    }

    public static void main(String[] args) {
        // треугольная волна
        check(Qte.triangle(0, 1) == 0.0, "triangle(0)=0");
        check(Math.abs(Qte.triangle(0.5, 1) - 1.0) < 1e-9, "triangle(T/2)=1");
        check(Math.abs(Qte.triangle(1.0, 1) - 0.0) < 1e-9, "triangle(T)=0");
        check(Math.abs(Qte.triangle(-0.25, 1) - 0.5) < 1e-9, "triangle отрицательного времени");

        // PoseType
        check(PoseType.O.next() == PoseType.V && PoseType.V.next() == PoseType.O, "цикл поз");
        check(PoseType.byId(PoseType.V.id) == PoseType.V && PoseType.byId(99) == PoseType.NONE, "byId");
        check(PoseType.V.backHeight > PoseType.O.backHeight, "V выше O");

        // стиль по разбегу
        check(LeapStyle.fromRunUp(true) == LeapStyle.V, "бег -> V");
        check(LeapStyle.fromRunUp(false) == LeapStyle.O, "шаг -> O");

        // зоны оценки
        LeapPlan o = LeapPlan.create(LeapStyle.O, PoseType.O, 3.0, Double.POSITIVE_INFINITY, 1.0);
        LeapPlan v = LeapPlan.create(LeapStyle.V, PoseType.V, 3.0, Double.POSITIVE_INFINITY, 1.0);
        check(o.angle().rate(o.angle().center()) == Rating.PERFECT, "центр = PERFECT");
        check(o.angle().rate(o.angle().center() + 0.10) == Rating.GOOD, "край = GOOD");
        check(o.angle().rate(o.angle().center() + 0.20) == Rating.OK, "дальше = OK");
        check(o.angle().rate(o.angle().center() + 0.40) == Rating.MISS, "совсем мимо = MISS");
        check(v.angle().center() > o.angle().center(), "для V нужен более крутой угол");
        check(v.angle().seconds() < o.angle().seconds(), "у V меньше времени на QTE");
        check(o.hands().rate(1.0) == Rating.PERFECT && o.hands().rate(1.25) != Rating.PERFECT, "кольцо: 1.0 идеально");
        check(Double.isFinite(o.hands().rate(Double.NaN).multiplier), "NaN не ломает оценку");

        // идеальное нажатие => чистый прыжок для O и V
        for (LeapPlan plan : List.of(o, v)) {
            LeapOutcome r = LeapOutcome.compute(plan, plan.angle().center(), plan.power().center(), Rating.PERFECT);
            check(!r.clipped(), plan.style() + ": идеал не задевает");
            check(r.apex() - plan.base().backHeight >= LeapOutcome.MIN_CLEARANCE, plan.style() + ": запас высоты");
            check(r.landOffset() >= LeapOutcome.MIN_LAND_OFFSET, plan.style() + ": приземление за спиной");
            check(r.durationTicks() >= 8 && r.durationTicks() <= 26, plan.style() + ": длительность в границах");
            check(Math.abs(r.heightAt(0.5) - r.apex()) < 1e-9, plan.style() + ": вершина в середине");
            check(r.heightAt(0) == 0 && r.heightAt(1) == 0, plan.style() + ": старт/финиш на земле");
        }

        // низкий угол — задел спину
        LeapOutcome low = LeapOutcome.compute(o, 0.0, o.power().center(), Rating.MISS);
        check(low.clipped() && low.shove() == 0.0, "низкий угол = спотыкание");
        // слабый толчок — не долетел
        LeapOutcome weak = LeapOutcome.compute(o, o.angle().center(), 0.0, Rating.PERFECT);
        check(weak.clipped(), "слабый толчок = спотыкание");

        // тесно между стоящими
        LeapPlan tight = LeapPlan.create(LeapStyle.O, PoseType.O, 3.0, 1.2, 1.0);
        check(LeapOutcome.compute(tight, tight.angle().center(), tight.power().center(), Rating.PERFECT).tooTight(), "зазор < MIN_GAP");

        // перелёт обрезается, чтобы не врезаться в следующего
        LeapPlan next = LeapPlan.create(LeapStyle.O, PoseType.O, 3.0, 2.2, 1.0);
        LeapOutcome far = LeapOutcome.compute(next, next.angle().center(), 1.0, Rating.PERFECT);
        check(far.overshoot() && far.landOffset() <= 2.2 - LeapOutcome.SAFE_MARGIN + 1e-9, "перелёт обрезан");

        // спотыкание после приземления
        check(LeapOutcome.stumbleTicks(Rating.PERFECT, false, 24) == 0, "идеальное приземление без спотыкания");
        check(LeapOutcome.stumbleTicks(Rating.MISS, false, 24) == 24, "промах = полное спотыкание");
        check(LeapOutcome.stumbleTicks(Rating.PERFECT, true, 24) == 24, "задел = спотыкание в любом случае");

        // цепочка
        double[] d = {0.5, 2.5, 4.4, 5.0, 9.0};
        check(ChainPlanner.chain(d, 0.8, 7.0, 3.0).equals(List.of(1, 2, 3)), "цепочка начинается с ближайшего в зоне досягаемости");
        check(ChainPlanner.chain(new double[]{9.0}, 0.8, 7.0, 3.0).isEmpty(), "никого в зоне — пусто");
        check(ChainPlanner.chain(new double[]{2.0, 6.5}, 0.8, 7.0, 3.0).equals(List.of(0)), "большой разрыв обрывает цепочку");
        check(Double.isInfinite(ChainPlanner.gapAfter(d, 4)) && Math.abs(ChainPlanner.gapAfter(d, 1) - 1.9) < 1e-9, "gapAfter");

        // fallback при отсутствии нажатия не даёт PERFECT
        for (LeapPlan plan : List.of(o, v)) {
            for (QteSetup s : List.of(plan.angle(), plan.power(), plan.hands(), plan.land())) {
                check(s.rate(LeapPlan.fallbackValue(s)) == Rating.MISS, plan.style() + " " + s.kind() + ": без нажатия = MISS");
            }
        }

        // разбег
        check(LeapRules.runLength(LeapStyle.V, 6.0) > 3.3 && LeapRules.runLength(LeapStyle.V, 6.0) < 3.5, "V: бежим до точки отрыва");
        check(LeapRules.runLength(LeapStyle.V, 2.0) == 0.0, "V: уже близко — разбега нет");
        check(LeapRules.runLength(LeapStyle.O, 6.0) == 0.0, "O: разбега нет");
        check(LeapRules.flightDistance(LeapStyle.V, 6.0) == LeapRules.TAKEOFF_V, "V: прыжок считается от точки отрыва");
        check(LeapRules.flightDistance(LeapStyle.O, 6.0) == 6.0, "O: прыжок считается от места");
        check(LeapRules.runTicks(2.8) == 10, "10 тиков на 2.8 блока");
        check(LeapRules.timeScale(LeapStyle.V) > 2.5 && LeapRules.timeScale(LeapStyle.O) == 1.0, "масштаб времени");
        // прыжок от точки отрыва: идеальное нажатие даёт чистый результат и для V
        LeapPlan vt = LeapPlan.create(LeapStyle.V, PoseType.V, LeapRules.TAKEOFF_V, Double.POSITIVE_INFINITY, 1.0);
        LeapOutcome vo = LeapOutcome.compute(vt, vt.angle().center(), vt.power().center(), Rating.PERFECT);
        check(!vo.clipped() && vo.landOffset() >= LeapOutcome.MIN_LAND_OFFSET, "V от точки отрыва: чисто");

        // падения
        check(LeapRules.pickFall(true, Rating.PERFECT, false, 0.99, 0.0) == 0, "задел спину -> падение");
        check(LeapRules.pickFall(false, Rating.MISS, false, 0.99, 0.0) == 1, "промах приземления -> падение");
        check(LeapRules.pickFall(false, Rating.GOOD, false, 0.0, 0.5) == -1, "хорошее приземление не падает");
        check(LeapRules.pickFall(false, Rating.OK, false, 0.1, 0.0) >= 0, "OK иногда падает (шанс 20%)");
        check(LeapRules.pickFall(false, Rating.OK, false, 0.5, 0.0) == -1, "OK обычно обходится");
        check(LeapRules.pickFall(false, Rating.OK, true, 0.3, 0.0) >= 0, "в фокусе шанс выше (35%)");
        boolean[] seen = new boolean[LeapRules.FALL_VARIANTS];
        for (double a = 0; a < 1; a += 0.05) {
            for (boolean clipped : new boolean[]{true, false}) {
                int f = LeapRules.pickFall(clipped, Rating.MISS, false, 0.0, a);
                check(f >= 0 && f < LeapRules.FALL_VARIANTS, "вариант в границах");
                seen[f] = true;
            }
            int f2 = LeapRules.pickFall(true, Rating.GOOD, false, 0.0, a);
            seen[f2] = true;
        }
        for (int i = 0; i < seen.length; i++) check(seen[i], "вариант падения " + i + " достижим");
        check(LeapRules.pickFall(true, Rating.MISS, false, 0.0, 5.0) >= 0 && LeapRules.pickFall(true, Rating.MISS, false, 0.0, -3.0) >= 0,
                "случайные вне 0..1 не ломают выбор");

        // разбег в слоу-мо: симуляция по тикам (в слоу-мо тик = 1/7 секунды)
        for (double runLen : new double[]{0.0, 1.0, 3.0, 6.0, 9.4}) {
            double budget = LeapRules.runBudget(2.2);
            double[] pressAt = {0.9, 1.8, 2.6};
            double tickSec = 1.0 / 7.0;
            double traveled = 0.0, t = 0.0, prev = 0.0;
            int done = 0, ticksRunning = 0, ticksStalled = 0;
            double reach = runLen - LeapRules.runReserve(runLen);
            boolean arrived = false;
            for (int tick = 0; tick < 400 && !arrived; tick++, t += tickSec) {
                boolean boosted = false;
                if (done < 3 && t >= pressAt[done]) {
                    done++;
                    boosted = true;
                }
                boolean qteDone = done >= 3;
                double target = LeapRules.runTarget(runLen, t, budget, done, 3, qteDone);
                double step = LeapRules.runStep(runLen, traveled, target, qteDone, boosted || (t - pressAt[Math.max(0, done - 1)] < 0.3 && done > 0));
                check(step >= 0.0 && step <= LeapRules.RUN_SPEED * LeapRules.BURST_FACTOR + 1e-9, "шаг разбега в границах");
                traveled += step;
                check(traveled >= prev - 1e-12 && traveled <= runLen + 1e-9, "разбег монотонен и не выходит за длину");
                if (!qteDone) {
                    check(traveled <= reach + 1e-9, "до последнего нажатия не прибегает (runLen=" + runLen + ")");
                    if (traveled < reach - 1e-6) {
                        ticksRunning++;
                        if (step <= 1e-9) ticksStalled++;
                    }
                }
                prev = traveled;
                if (runLen - traveled <= 0.04 || runLen <= 0.05) arrived = true;
            }
            check(arrived, "бегущий в итоге прибегает (runLen=" + runLen + ")");
            check(ticksStalled == 0, "пока не дошёл до резерва, бежит каждый тик (runLen=" + runLen + ")");
            if (runLen > 3.0) check(ticksRunning >= 8, "бежит заметно долго, а не одним рывком (runLen=" + runLen + ")");
            check(t < 2.6 + 1.5 + 4.0, "после финального нажатия не отстаёт надолго (runLen=" + runLen + ")");
        }
        check(LeapRules.runTarget(5.0, 0.0, 2.0, 1, 3, false) > 0.0, "нажатие подтягивает вперёд, даже если время не прошло");
        check(LeapRules.runTarget(5.0, 99.0, 2.0, 0, 3, false) < 5.0, "по времени до конца не добегает без финального нажатия");
        check(LeapRules.runTarget(5.0, 0.0, 2.0, 3, 3, true) == 5.0, "после финального нажатия цель — конец разбега");

        // реплей: сегменты записи, углы, начало, камера
        double[] tm = {10, 11, 12, 15, 16};
        check(ReplayMath.segment(tm, 5, 10) == 0 && ReplayMath.segment(tm, 5, 10.99) == 0, "сегмент: начало");
        check(ReplayMath.segment(tm, 5, 11) == 1 && ReplayMath.segment(tm, 5, 14.9) == 2, "сегмент: середина");
        check(ReplayMath.segment(tm, 5, 15.0) == 3 && ReplayMath.segment(tm, 5, 99) == 3, "сегмент: конец зажат в count-2");
        check(ReplayMath.segment(tm, 5, -5) == 0 && ReplayMath.segment(tm, 1, 3) == 0 && ReplayMath.segment(tm, 0, 3) == 0,
                "сегмент: до начала и мало кадров");
        for (int i = 0; i < 4; i++) {
            double mid = (tm[i] + tm[i + 1]) / 2.0;
            check(ReplayMath.segment(tm, 5, mid) == i, "сегмент " + i + ": середина попадает в свой");
        }
        check(Math.abs(ReplayMath.fraction(12, 15, 13.5) - 0.5) < 1e-9, "доля между кадрами");
        check(ReplayMath.fraction(12, 15, 0) == 0.0 && ReplayMath.fraction(12, 15, 99) == 1.0 && ReplayMath.fraction(5, 5, 5) == 1.0,
                "доля зажата в 0..1, равные времена не делят на ноль");
        check(Math.abs(ReplayMath.lerpAngle(350, 10, 0.5) - 360.0) < 1e-9, "угол идёт через 360 по короткой дуге");
        check(Math.abs(ReplayMath.lerpAngle(10, 350, 0.5) - (-0.0)) < 1e-9 || Math.abs(ReplayMath.lerpAngle(10, 350, 0.5)) < 1e-9,
                "угол в обратную сторону");
        check(Math.abs(ReplayMath.lerpAngle(0, 90, 0.5) - 45.0) < 1e-9, "угол без перехода");
        check(ReplayMath.startTick(true, 100, 180) == 100, "с разбегом реплей с начала захода");
        check(ReplayMath.startTick(false, 100, 180) == 180 - ReplayMath.LEAD_TICKS, "без разбега: чуть до первого полёта");
        check(ReplayMath.startTick(false, 100, 105) == 100, "без разбега: не раньше начала захода");
        check(Math.abs(ReplayMath.durationSeconds(0, 40, 1.0) - 2.0) < 1e-9 && Math.abs(ReplayMath.durationSeconds(0, 40, 0.5) - 4.0) < 1e-9,
                "длительность реплея обратно пропорциональна скорости");
        check(ReplayMath.durationSeconds(50, 10, 1.0) == 0.0 && Double.isFinite(ReplayMath.durationSeconds(0, 40, 0.0)),
                "длительность не отрицательна и не бесконечна");
        check(Math.abs(ReplayMath.dirYaw(0, 1)) < 1e-9 && Math.abs(ReplayMath.dirYaw(-1, 0) - 90) < 1e-9
                && Math.abs(ReplayMath.dirYaw(1, 0) + 90) < 1e-9 && Math.abs(Math.abs(ReplayMath.dirYaw(0, -1)) - 180) < 1e-9, "yaw по направлению");
        for (double yaw : new double[]{0, 37, -90, 135, 270}) {
            for (double pitch : new double[]{-20, 0, 25}) {
                double[] l = ReplayMath.look(yaw, pitch);
                check(Math.abs(Math.sqrt(l[0] * l[0] + l[1] * l[1] + l[2] * l[2]) - 1.0) < 1e-9, "взгляд — единичный вектор");
            }
        }
        double[] fwd = ReplayMath.look(ReplayMath.dirYaw(0, 1), 0);
        check(Math.abs(fwd[0]) < 1e-9 && Math.abs(fwd[1]) < 1e-9 && Math.abs(fwd[2] - 1.0) < 1e-9, "взгляд по направлению прыжка");
        for (boolean run : new boolean[]{false, true}) {
            for (double side : new double[]{1, -1}) {
                double prevOff = -1;
                for (int i = 0; i <= 20; i++) {
                    double u = i / 20.0;
                    ReplayMath.Cam c = ReplayMath.camera(30.0, u, side, run);
                    double off = Math.abs(c.yaw() - 30.0);
                    check(off >= prevOff - 1e-9, "облёт идёт в одну сторону без откатов");
                    prevOff = off;
                    check(c.dist() >= 2.2 && c.dist() <= 7.0 && c.pitch() >= 0 && c.pitch() <= 25, "камера в разумных границах");
                    check(side > 0 ? c.yaw() >= 30.0 : c.yaw() <= 30.0, "сторона облёта соблюдается");
                    // камера ванили стоит на 4 блока позади оператора: итог должен быть ровно в dist блоках от цели
                    double[] op = ReplayMath.operatorPos(5, 2, -3, c);
                    double[] l = ReplayMath.look(c.yaw(), c.pitch());
                    double cx = op[0] - l[0] * ReplayMath.VANILLA_DETACH;
                    double cy = op[1] - l[1] * ReplayMath.VANILLA_DETACH;
                    double cz = op[2] - l[2] * ReplayMath.VANILLA_DETACH;
                    double camDist = Math.sqrt((cx - 5) * (cx - 5) + (cy - 2) * (cy - 2) + (cz + 3) * (cz + 3));
                    check(Math.abs(camDist - c.dist()) < 1e-9, "камера оказывается ровно в dist блоках от цели");
                }
            }
        }
        check(ReplayMath.camera(0, 0, 1, true).dist() > ReplayMath.camera(0, 0, 1, false).dist(), "с разбегом камера стартует дальше");
        check(ReplayMath.camera(0, 1, 1, true).dist() < ReplayMath.camera(0, 0, 1, true).dist(), "камера подъезжает к концу");

        // опыт: чем лучше прыжок, тем больше; множитель и ноль работают
        double qBest = LeapRules.quality(Rating.PERFECT, Rating.PERFECT, Rating.PERFECT, Rating.PERFECT);
        double qMid = LeapRules.quality(Rating.GOOD, Rating.OK);
        double qLow = LeapRules.quality(Rating.OK, Rating.MISS);
        check(qBest == 1.0 && qBest > qMid && qMid > qLow && qLow >= 0.0, "качество растёт с оценками");
        check(Math.abs(LeapRules.xpFraction(0.25, 1.0, qBest) - 0.25) < 1e-12, "идеальный прыжок = базовая четверть");
        check(LeapRules.xpFraction(0.25, 1.0, qBest) > LeapRules.xpFraction(0.25, 1.0, qMid)
                && LeapRules.xpFraction(0.25, 1.0, qMid) > LeapRules.xpFraction(0.25, 1.0, 0.0), "лучше прыжок, больше опыта");
        check(Math.abs(LeapRules.xpFraction(0.25, 1.0, 0.0) - 0.25 * LeapRules.XP_MIN_SHARE) < 1e-12, "минимум = 40% базы");
        check(Math.abs(LeapRules.xpFraction(0.25, 2.0, qMid) - 2.0 * LeapRules.xpFraction(0.25, 1.0, qMid)) < 1e-12, "множитель линеен");
        check(LeapRules.xpFraction(0.25, 0.0, qBest) == 0.0 && LeapRules.xpFraction(0.0, 1.0, qBest) == 0.0, "ноль выключает опыт");
        check(LeapRules.xpFraction(0.25, 1.0, 5.0) == LeapRules.xpFraction(0.25, 1.0, 1.0), "качество зажато в 0..1");

        System.out.println("OK: " + checks + " проверок пройдено");
    }
}
