package ru.chsv.leapfrog.config;

import net.neoforged.neoforge.common.ModConfigSpec;
import ru.chsv.leapfrog.core.PoseType;

/** Серверные (игровые) настройки. Синхронизируются с клиентами автоматически. */
public final class LeapConfig {
    public static final ModConfigSpec SPEC;

    public static final ModConfigSpec.EnumValue<PoseType> DEFAULT_POSE;
    public static final ModConfigSpec.DoubleValue REACH_MIN;
    public static final ModConfigSpec.DoubleValue REACH_MAX;
    public static final ModConfigSpec.DoubleValue LINK_GAP;
    public static final ModConfigSpec.DoubleValue DIFFICULTY;
    public static final ModConfigSpec.IntValue STUMBLE_TICKS;
    public static final ModConfigSpec.IntValue MAX_CHAIN;
    public static final ModConfigSpec.IntValue COOLDOWN_TICKS;
    public static final ModConfigSpec.IntValue QTE_GRACE_TICKS;
    public static final ModConfigSpec.BooleanValue FINISH_IN_POSE;
    public static final ModConfigSpec.BooleanValue EXIT_ON_HURT;
    public static final ModConfigSpec.BooleanValue PLAY_EFFECTS;
    public static final ModConfigSpec.BooleanValue RAGDOLL;

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        String p = "chsv_leapfrog.configuration.";

        b.push("pose");
        DEFAULT_POSE = b.comment("Поза по умолчанию при нажатии клавиши позы: O (на четвереньках) или V (согнувшись).")
                .translation(p + "defaultPose")
                .defineEnum("defaultPose", PoseType.O, PoseType.O, PoseType.V);
        EXIT_ON_HURT = b.comment("Выходить из позы, если по игроку попали.")
                .translation(p + "exitOnHurt")
                .define("exitOnHurt", false);
        b.pop();

        b.push("leap");
        REACH_MIN = b.comment("Ближе этого расстояния (блоки) прыгать нельзя.")
                .translation(p + "reachMin")
                .defineInRange("reachMin", 0.8, 0.3, 4.0);
        REACH_MAX = b.comment("Дальше этого расстояния (блоки) первого стоящего прыгать нельзя.")
                .translation(p + "reachMax")
                .defineInRange("reachMax", 7.0, 2.0, 16.0);
        LINK_GAP = b.comment("Максимальный зазор между соседними стоящими, чтобы считаться одной цепочкой.")
                .translation(p + "linkGap")
                .defineInRange("linkGap", 3.2, 1.7, 8.0);
        MAX_CHAIN = b.comment("Максимум стоящих, через которых можно перепрыгнуть за один заход.")
                .translation(p + "maxChain")
                .defineInRange("maxChain", 8, 1, 32);
        COOLDOWN_TICKS = b.comment("Пауза между заходами в тиках (20 тиков = 1 секунда).")
                .translation(p + "cooldownTicks")
                .defineInRange("cooldownTicks", 20, 0, 400);
        FINISH_IN_POSE = b.comment("После удачной чехарды прыгающий сам встаёт в позу перед последним.")
                .translation(p + "finishInPose")
                .define("finishInPose", true);
        b.pop();

        b.push("qte");
        DIFFICULTY = b.comment("Сложность QTE: 0.4 — очень мягко, 1.0 — обычно, 2.5 — жёстко.")
                .translation(p + "difficulty")
                .defineInRange("difficulty", 1.0, 0.4, 2.5);
        STUMBLE_TICKS = b.comment("Сколько тиков спотыкается после промаха (замедление).")
                .translation(p + "stumbleTicks")
                .defineInRange("stumbleTicks", 24, 0, 200);
        QTE_GRACE_TICKS = b.comment("Запас времени сервера на ответ клиента в тиках (защита от лагов).")
                .translation(p + "qteGraceTicks")
                .defineInRange("qteGraceTicks", 40, 10, 400);
        RAGDOLL = b.comment("Падения при неудачном прыжке (кувырок, на спину, на бок и т. д.). Если выключить, будет только спотыкание.")
                .translation(p + "ragdoll")
                .define("ragdoll", true);
        PLAY_EFFECTS = b.comment("Звуки и частицы чехарды.")
                .translation(p + "playEffects")
                .define("playEffects", true);
        b.pop();

        SPEC = b.build();
    }

    private LeapConfig() {
    }

    /**
     * Дальность прыжка для клиента: серверный конфиг приходит с сервера при входе, а до этого читать его нельзя.
     * Поэтому с запасным значением, чтобы подсказки не падали.
     */
    public static double reachMaxSafe() {
        try {
            return REACH_MAX.get();
        } catch (IllegalStateException e) {
            return REACH_MAX.getDefault();
        }
    }

    public static double reachMinSafe() {
        try {
            return REACH_MIN.get();
        } catch (IllegalStateException e) {
            return REACH_MIN.getDefault();
        }
    }

    /** Поза по умолчанию с защитой от NONE. */
    public static PoseType defaultPose() {
        PoseType t = DEFAULT_POSE.get();
        return t == PoseType.NONE ? PoseType.O : t;
    }
}
