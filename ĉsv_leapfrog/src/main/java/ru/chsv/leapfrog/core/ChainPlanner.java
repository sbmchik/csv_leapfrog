package ru.chsv.leapfrog.core;

import java.util.ArrayList;
import java.util.List;

/**
 * Поиск цепочки стоящих перед прыгающим. Дистанции — вдоль направления прыжка, по возрастанию.
 * Между стоящими обязан быть зазор, иначе перепрыгивающему негде приземлиться.
 */
public final class ChainPlanner {
    private ChainPlanner() {
    }

    /**
     * @param sorted      дистанции до стоящих вдоль взгляда (по возрастанию)
     * @param reachMin    ближе — слишком близко, прыгать нельзя
     * @param reachMax    дальше — слишком далеко
     * @param maxLinkGap  макс. расстояние между соседними стоящими, чтобы считаться одной цепочкой
     * @return индексы стоящих в цепочке (пустой список, если прыгать не через кого)
     */
    public static List<Integer> chain(double[] sorted, double reachMin, double reachMax, double maxLinkGap) {
        List<Integer> out = new ArrayList<>();
        int first = -1;
        for (int i = 0; i < sorted.length; i++) {
            if (sorted[i] >= reachMin && sorted[i] <= reachMax) {
                first = i;
                break;
            }
        }
        if (first < 0) return out;
        out.add(first);
        for (int i = first + 1; i < sorted.length; i++) {
            if (sorted[i] - sorted[i - 1] > maxLinkGap) break;
            out.add(i);
        }
        return out;
    }

    /** Зазор после стоящего с индексом i (центр–центр), или +∞ если он последний. */
    public static double gapAfter(double[] sorted, int i) {
        return i + 1 < sorted.length ? sorted[i + 1] - sorted[i] : Double.POSITIVE_INFINITY;
    }
}
