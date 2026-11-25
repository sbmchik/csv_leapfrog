package ru.chsv.leapfrog.core;

/** Оценка одного нажатия в QTE. */
public enum Rating {
    PERFECT(1.0, 3),
    GOOD(0.7, 2),
    OK(0.4, 1),
    MISS(0.0, 0);

    /** Множитель бонусов (высота от рук, плавность приземления). */
    public final double multiplier;
    /** Очки для счёта комбо. */
    public final int points;

    Rating(double multiplier, int points) {
        this.multiplier = multiplier;
        this.points = points;
    }

    public static Rating byOrdinal(int ordinal) {
        Rating[] v = values();
        return ordinal < 0 || ordinal >= v.length ? MISS : v[ordinal];
    }
}
