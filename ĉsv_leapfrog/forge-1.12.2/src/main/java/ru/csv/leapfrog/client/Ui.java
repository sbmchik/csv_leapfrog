package ru.csv.leapfrog.client;

import net.minecraft.client.gui.Gui;
import ru.csv.leapfrog.core.LeapOutcome;
import ru.csv.leapfrog.core.LeapPlan;
import ru.csv.leapfrog.core.QteSetup;
import ru.csv.leapfrog.core.Rating;

/** Примитивы интерфейса в стиле Minecraft: только прямоугольники, без текстур — выглядит как ванильный GUI. */
public final class Ui {
    private Ui() {
    }

    public static final int BLACK = 0xFF000000;
    public static final int WHITE = 0xFFFFFFFF;
    public static final int TOOLTIP_BG = 0xF0100010;
    public static final int TOOLTIP_BORDER_TOP = 0x505000FF;
    public static final int TOOLTIP_BORDER_BOTTOM = 0x5028007F;
    public static final int INSET = 0xFF373737;
    public static final int GRASS = 0xFF5C8A3A;
    public static final int DIRT = 0xFF6B4A2B;

    /** drawGradientRect у Gui защищённый: открываем его через подкласс. */
    private static final class Painter extends Gui {
        void gradient(int l, int t, int r, int b, int c1, int c2) {
            drawGradientRect(l, t, r, b, c1, c2);
        }
    }

    private static final Painter PAINTER = new Painter();

    public static void fill(int x0, int y0, int x1, int y1, int color) {
        Gui.drawRect(x0, y0, x1, y1, color);
    }

    public static void fillGradient(int x0, int y0, int x1, int y1, int top, int bottom) {
        PAINTER.gradient(x0, y0, x1, y1, top, bottom);
    }

    public static int withAlpha(int argb, float alpha) {
        int a = Math.max(0, Math.min(255, (int) (((argb >>> 24) & 0xFF) * alpha)));
        return (a << 24) | (argb & 0xFFFFFF);
    }

    /** Панель как у тултипа: тёмный фон, фиолетовая рамка. */
    public static void panel(int x, int y, int w, int h) {
        fill(x + 1, y, x + w - 1, y + h, TOOLTIP_BG);
        fill(x, y + 1, x + w, y + h - 1, TOOLTIP_BG);
        fill(x + 1, y + 1, x + w - 1, y + 2, TOOLTIP_BORDER_TOP);
        fill(x + 1, y + h - 2, x + w - 1, y + h - 1, TOOLTIP_BORDER_BOTTOM);
        fillGradient(x + 1, y + 2, x + 2, y + h - 2, TOOLTIP_BORDER_TOP, TOOLTIP_BORDER_BOTTOM);
        fillGradient(x + w - 2, y + 2, x + w - 1, y + h - 2, TOOLTIP_BORDER_TOP, TOOLTIP_BORDER_BOTTOM);
    }

    /** Утопленное поле (как слот инвентаря): тёмная рамка сверху-слева, светлая снизу-справа. */
    public static void inset(int x, int y, int w, int h, int fill) {
        fill(x - 1, y - 1, x + w + 1, y + h + 1, BLACK);
        fill(x, y, x + w, y + h, fill);
        fill(x, y, x + w, y + 1, INSET);
        fill(x, y, x + 1, y + h, INSET);
        fill(x, y + h - 1, x + w, y + h, 0x66FFFFFF);
    }

    /** Квадратная рамка вокруг (cx, cy) с полуразмером {@code half} и толщиной {@code t}. */
    public static void frame(int cx, int cy, int half, int t, int color) {
        fill(cx - half, cy - half, cx + half, cy - half + t, color);
        fill(cx - half, cy + half - t, cx + half, cy + half, color);
        fill(cx - half, cy - half + t, cx - half + t, cy + half - t, color);
        fill(cx + half - t, cy - half + t, cx + half, cy + half - t, color);
    }

    /** Рамка с чёрным контуром для читаемости на любом фоне. */
    public static void outlinedFrame(int cx, int cy, int half, int t, int color) {
        frame(cx, cy, half + 1, t + 2, BLACK);
        frame(cx, cy, half, t, color);
    }

    public static int zoneColor(Rating r) {
        switch (r) {
            case PERFECT:
                return 0xFF55FF55;
            case GOOD:
                return 0xFFFFFF55;
            case OK:
                return 0xFFFFAA00;
            default:
                return 0xFFE8E8E8;
        }
    }

    /** Горизонтальная шкала с цветными зонами и бегущим маркером. */
    public static void bar(int x, int y, int w, int h, QteSetup st, double marker, boolean frozen) {
        inset(x, y, w, h, 0xFF2B2B2B);
        zone(x, y, w, h, st.center(), st.okHalf(), 0xFFC77800);
        zone(x, y, w, h, st.center(), st.goodHalf(), 0xFFD9D93E);
        zone(x, y, w, h, st.center(), st.perfectHalf(), 0xFF55FF55);

        int mx = x + (int) Math.round(Math.max(0, Math.min(1, marker)) * (w - 1));
        int color = frozen ? zoneColor(st.rate(marker)) : WHITE;
        fill(mx - 2, y - 3, mx + 2, y + h + 3, BLACK);
        fill(mx - 1, y - 2, mx + 1, y + h + 2, color);
        // стрелки-«треугольники» сверху и снизу из пикселей
        fill(mx - 3, y - 6, mx + 3, y - 4, BLACK);
        fill(mx - 2, y - 6, mx + 2, y - 5, color);
        fill(mx - 3, y + h + 4, mx + 3, y + h + 6, BLACK);
        fill(mx - 2, y + h + 5, mx + 2, y + h + 6, color);
    }

    private static void zone(int x, int y, int w, int h, double center, double half, int color) {
        int x0 = x + (int) Math.round(Math.max(0, center - half) * (w - 1));
        int x1 = x + (int) Math.round(Math.min(1, center + half) * (w - 1)) + 1;
        if (x1 > x0) fill(x0, y + 1, x1, y + h - 1, color);
    }

    /** Сжимающееся квадратное кольцо: жми, когда внешняя рамка совпала с целевой. */
    public static void ring(int cx, int cy, double progress, QteSetup st, boolean frozen) {
        int target = 16;
        double shrink = progress <= 1.0 ? (1.0 - progress) * 70.0 : -(progress - 1.0) * 16.0;
        int outer = (int) Math.max(target - 8, Math.round(target + shrink));
        Rating live = st.rate(progress);
        int color = frozen || progress > 0.5 ? zoneColor(live) : 0xFFE8E8E8;
        outlinedFrame(cx, cy, target, 2, 0xFFFFFFFF);
        outlinedFrame(cx, cy, outer, 2, color);
        fill(cx - 1, cy - 1, cx + 1, cy + 1, color);
    }

    /** Боковой вид траектории: земля, стоящие, точки дуги. Красные — если заденет спину. */
    public static void preview(int x, int y, int w, int h, LeapPlan plan, double angle, double power) {
        inset(x, y, w, h, 0xFF14141C);
        double sx = (w - 12) / 9.0;
        double sy = (h - 14) / 2.8;
        int ground = y + h - 7;
        fill(x, ground, x + w, ground + 2, GRASS);
        fill(x, ground + 2, x + w, y + h, DIRT);

        int ox = x + 6;
        // прыгающий
        fill(ox - 1, ground - 9, ox + 2, ground - 3, 0xFF2F63C9);
        fill(ox - 1, ground - 12, ox + 2, ground - 9, 0xFFC99A6E);
        fill(ox - 1, ground - 3, ox + 2, ground, 0xFF3B3B7A);

        drawStander(ox, ground, sx, sy, plan.distance(), plan.base().backHeight, x + w - 2);
        if (!Double.isInfinite(plan.gapToNext()) && !Double.isNaN(plan.gapToNext())) {
            drawStander(ox, ground, sx, sy, plan.distance() + plan.gapToNext(), plan.base().backHeight, x + w - 2);
        }

        LeapOutcome o = LeapOutcome.compute(plan, angle, power, Rating.GOOD);
        int color = o.clipped() ? 0xFFFF5555 : 0xFFFFFFFF;
        for (int i = 0; i <= 22; i++) {
            double t = i / 22.0;
            int px = ox + (int) Math.round(o.horizontalAt(t) * sx);
            int py = ground - 3 - (int) Math.round(o.heightAt(t) * sy);
            if (px >= x + 2 && px < x + w - 2 && py >= y + 2) {
                fill(px, py, px + 2, py + 2, color);
            }
        }
    }

    private static void drawStander(int ox, int ground, double sx, double sy, double dist, double backHeight, int maxX) {
        int cx = ox + (int) Math.round(dist * sx);
        int half = (int) Math.max(3, Math.round(0.45 * sx));
        int top = ground - (int) Math.round(backHeight * sy);
        if (cx - half >= maxX) return;
        int x1 = Math.min(maxX, cx + half);
        fill(cx - half, top, x1, ground, 0xFF3F8F6B);
        fill(cx - half, top, x1, top + 2, 0xFF55C28F);
        fill(cx - half, top - 5, Math.min(maxX, cx - half + 5), top, 0xFFC99A6E);
    }
}
