package ru.chsv.leapfrog.core;

/**
 * Настройка одной QTE-стадии. Все значения нормированы в 0..1 (для кольца допускается до 1.25 — «опоздал»).
 *
 * @param kind        тип стадии
 * @param center      идеальное значение нажатия
 * @param perfectHalf полуширина зоны PERFECT
 * @param goodHalf    полуширина зоны GOOD
 * @param okHalf      полуширина зоны OK
 * @param seconds     длительность одного прохода маркера (для кольца — всей стадии)
 */
public record QteSetup(Kind kind, double center, double perfectHalf, double goodHalf, double okHalf, double seconds) {

    public enum Kind {
        /** Шкала угла: маркер ходит туда-обратно, нажатие фиксирует угол. */
        ANGLE(0),
        /** Шкала силы: то же, но задаёт длину прыжка. */
        POWER(1),
        /** Кольцо «руки на спину»: сжимается до круга, жми, когда совпало. */
        HANDS(2),
        /** Кольцо приземления после полёта. */
        LAND(3);

        public final int id;

        Kind(int id) {
            this.id = id;
        }

        public boolean isRing() {
            return this == HANDS || this == LAND;
        }

        public static Kind byId(int id) {
            for (Kind k : values()) if (k.id == id) return k;
            return ANGLE;
        }
    }

    public Rating rate(double value) {
        double v = Qte.clampValue(value, kind);
        double err = Math.abs(v - center);
        if (err <= perfectHalf) return Rating.PERFECT;
        if (err <= goodHalf) return Rating.GOOD;
        if (err <= okHalf) return Rating.OK;
        return Rating.MISS;
    }
}
