package ru.chsv.leapfrog.core;

/** Математика шкал: положение маркера во времени и ограничение значений. */
public final class Qte {
    private Qte() {
    }

    /** Треугольная волна 0..1..0 с периодом {@code period} секунд (туда и обратно за один период). */
    public static double triangle(double t, double period) {
        if (period <= 0) return 0;
        double p = (t / period) % 1.0;
        if (p < 0) p += 1.0;
        return p < 0.5 ? p * 2.0 : (1.0 - p) * 2.0;
    }

    /** Положение маркера для стадии в момент {@code t} секунд после её начала. */
    public static double markerAt(QteSetup s, double t) {
        if (s.kind().isRing()) {
            // кольцо: прогресс 0..1.25, 1.0 = ровно совпало
            return clampValue(t / s.seconds(), s.kind());
        }
        return triangle(t, s.seconds());
    }

    public static double clampValue(double v, QteSetup.Kind kind) {
        if (Double.isNaN(v)) return 0;
        double max = kind.isRing() ? 1.25 : 1.0;
        return Math.max(0.0, Math.min(max, v));
    }

    public static double lerp(double a, double b, double t) {
        return a + (b - a) * t;
    }

    public static double clamp(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
