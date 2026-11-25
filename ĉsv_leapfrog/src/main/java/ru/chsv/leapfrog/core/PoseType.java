package ru.chsv.leapfrog.core;

/**
 * Поза «стоящего под прыжок».
 * O — на четвереньках (детская классика), V — согнувшись в полный рост (интернет-версия).
 * Без зависимостей от Minecraft: этот пакет переносится на любую версию игры как есть.
 */
public enum PoseType {
    NONE(0.0, 0),
    O(0.90, 1),
    V(1.10, 2);

    /** Высота «спины», через которую надо перелететь, в блоках. */
    public final double backHeight;
    /** Стабильный id для сетевых пакетов. */
    public final int id;

    PoseType(double backHeight, int id) {
        this.backHeight = backHeight;
        this.id = id;
    }

    public boolean active() {
        return this != NONE;
    }

    public PoseType next() {
        return switch (this) {
            case NONE, V -> O;
            case O -> V;
        };
    }

    public static PoseType byId(int id) {
        for (PoseType t : values()) {
            if (t.id == id) return t;
        }
        return NONE;
    }
}
