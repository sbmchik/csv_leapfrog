package ru.csv.leapfrog.core;

/**
 * Математика инстант-реплея: какой кусок записи показывать, как интерполировать кадры и куда ставить камеру.
 * Время везде в игровых тиках (а не в секундах стены): при слоу-мо у прыгающего тики идут редко, но каждый тик
 * это те же 1/20 игровой секунды, поэтому реплей выходит одинаковым и с разбегом, и без.
 * Без зависимостей от Minecraft.
 */
public final class ReplayMath {
    private ReplayMath() {
    }

    /** Сколько тиков после конца захода ещё пишем: чтобы было видно приземление, падение и вставание. */
    public static final int TAIL_TICKS = 28;
    /** Без разбега реплей начинается за столько тиков до первого полёта (ожидание QTE неинтересно). */
    public static final double LEAD_TICKS = 16.0;
    /** Предел длины записи (кадров, по одному на тик): защита памяти. */
    public static final int MAX_FRAMES = 2400;
    /** Расстояние, на которое ванильная камера третьего лица отодвигается от своей сущности. */
    public static final double VANILLA_DETACH = 4.0;

    /** Индекс i, для которого {@code times[i] <= t < times[i+1]}, зажатый в [0, count-2]. */
    public static int segment(double[] times, int count, double t) {
        if (count < 2) return 0;
        int lo = 0;
        int hi = count - 2;
        while (lo < hi) {
            int mid = (lo + hi + 1) >>> 1;
            if (times[mid] <= t) lo = mid;
            else hi = mid - 1;
        }
        return lo;
    }

    /** Доля t между a и b, зажатая в 0..1 (если a == b, то 1). */
    public static double fraction(double a, double b, double t) {
        if (b <= a) return 1.0;
        return Qte.clamp((t - a) / (b - a), 0.0, 1.0);
    }

    /** Интерполяция углов в градусах по кратчайшей дуге. */
    public static double lerpAngle(double a, double b, double t) {
        double d = ((b - a) % 360.0 + 540.0) % 360.0 - 180.0;
        return a + d * t;
    }

    /**
     * С какого тика показывать реплей.
     *
     * @param hasRun          был разбег: тогда показываем его целиком, с самого начала захода
     * @param sessionStart    тик начала захода
     * @param firstFlightTick тик первого отрыва от земли
     */
    public static double startTick(boolean hasRun, double sessionStart, double firstFlightTick) {
        if (hasRun) return sessionStart;
        return Math.max(sessionStart, firstFlightTick - LEAD_TICKS);
    }

    /** Сколько реальных секунд длится реплей при скорости {@code speed} (1.0 — обычная игровая скорость). */
    public static double durationSeconds(double startTick, double endTick, double speed) {
        return Math.max(0.0, endTick - startTick) / (20.0 * Math.max(0.05, speed));
    }

    /** Направление (dx, dz) в yaw Майнкрафта, градусы: (0, 1) → 0, (-1, 0) → 90. */
    public static double dirYaw(double dx, double dz) {
        return Math.toDegrees(Math.atan2(-dx, dz));
    }

    /** Единичный вектор взгляда Майнкрафта по yaw и pitch (градусы): {x, y, z}. */
    public static double[] look(double yawDeg, double pitchDeg) {
        double yaw = Math.toRadians(yawDeg);
        double pitch = Math.toRadians(pitchDeg);
        double c = Math.cos(pitch);
        return new double[]{-Math.sin(yaw) * c, -Math.sin(pitch), Math.cos(yaw) * c};
    }

    private static double smooth(double x) {
        double u = Qte.clamp(x, 0.0, 1.0);
        return u * u * (3.0 - 2.0 * u);
    }

    /** Кадр камеры: куда она смотрит и как далеко от цели стоит. */
    public static final class Cam {
        private final double yaw;
        private final double pitch;
        private final double dist;

        public Cam(double yaw, double pitch, double dist) {
            this.yaw = yaw;
            this.pitch = pitch;
            this.dist = dist;
        }

        public double yaw() { return yaw; }
        public double pitch() { return pitch; }
        public double dist() { return dist; }
    }

    /**
     * Облёт камеры вокруг прыгающего: стартует сзади-сбоку и плавно уходит в профиль и вперёд, подъезжая ближе.
     *
     * @param dirYaw yaw направления прыжка
     * @param u      прогресс реплея 0..1
     * @param side   +1 или -1: с какой стороны облёт
     * @param run    с разбегом: начало шире и дальше, чтобы было видно разбег
     */
    public static Cam camera(double dirYaw, double u, double side, boolean run) {
        double e = smooth(u);
        double off = Qte.lerp(run ? 18.0 : 28.0, run ? 108.0 : 118.0, e);
        double pitch = Qte.lerp(run ? 6.0 : 9.0, run ? 18.0 : 20.0, e);
        double dist = Qte.lerp(run ? 6.2 : 5.0, run ? 3.6 : 3.4, e);
        return new Cam(dirYaw + (side < 0 ? -off : off), pitch, Math.max(2.2, dist));
    }

    /**
     * Куда поставить «оператора» (камерную сущность). Ванильная камера третьего лица стоит на 4 блока позади неё,
     * значит, чтобы камера оказалась в {@code dist} блоках позади цели, оператор стоит на (4 − dist) впереди цели.
     *
     * @return {x, y, z} оператора
     */
    public static double[] operatorPos(double tx, double ty, double tz, Cam c) {
        double[] l = look(c.yaw(), c.pitch());
        double k = VANILLA_DETACH - c.dist();
        return new double[]{tx + l[0] * k, ty + l[1] * k, tz + l[2] * k};
    }
}
