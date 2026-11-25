package ru.chsv.leapfrog.core;

/**
 * Стиль прыжка выбирается в момент прыжка, а не в настройках:
 * бежишь на стоящего — это V (с разбегу), подошёл шагом — это O (с места, по-детски).
 */
public enum LeapStyle {
    O(1.00, 1.00, 1.00, 0.00),
    V(1.12, 0.82, 0.80, 0.18);

    /** Множитель длины прыжка. */
    public final double reachScale;
    /** Множитель длительности полёта (V быстрее). */
    public final double durationScale;
    /** Множитель времени на QTE (V даёт меньше времени). */
    public final double windowScale;
    /** Добавка высоты от идеального «толчка руками». */
    public final double handsApexBonus;

    LeapStyle(double reachScale, double durationScale, double windowScale, double handsApexBonus) {
        this.reachScale = reachScale;
        this.durationScale = durationScale;
        this.windowScale = windowScale;
        this.handsApexBonus = handsApexBonus;
    }

    /** @param running бежит ли прыгающий (спринт) в момент начала: бег = V, шаг/стоя = O. */
    public static LeapStyle fromRunUp(boolean running) {
        return running ? V : O;
    }
}
