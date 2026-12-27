package ru.csv.leapfrog.config;

import net.minecraftforge.common.config.Config;
import ru.csv.leapfrog.CsvLeapfrog;

/** Серверные (игровые) настройки. Файл config/csv_leapfrog-server.cfg. */
@Config(modid = CsvLeapfrog.MOD_ID, name = "csv_leapfrog-server")
public final class LeapConfig {
    private static final String P = "csv_leapfrog.configuration.";

    @Config.LangKey(P + "pose")
    public static final Pose pose = new Pose();
    @Config.LangKey(P + "leap")
    public static final Leap leap = new Leap();
    @Config.LangKey(P + "qte")
    public static final Qte qte = new Qte();

    public static final class Pose {
        @Config.Comment("Выходить из позы, если по игроку попали.")
        @Config.LangKey(P + "exitOnHurt")
        public boolean exitOnHurt = false;
    }

    public static final class Leap {
        @Config.Comment("Ближе этого расстояния (блоки) прыгать нельзя.")
        @Config.LangKey(P + "reachMin")
        @Config.RangeDouble(min = 0.3, max = 4.0)
        public double reachMin = 0.8;

        @Config.Comment("Дальше этого расстояния (блоки) первого стоящего прыгать нельзя.")
        @Config.LangKey(P + "reachMax")
        @Config.RangeDouble(min = 2.0, max = 16.0)
        public double reachMax = 7.0;

        @Config.Comment({"Максимальное расстояние (блоки) до первого стоящего, когда прыгаешь с разбегом (спринтом).",
                "Обычно больше reachMax: можно разбежаться издалека. Если меньше reachMax, действует reachMax."})
        @Config.LangKey(P + "reachMaxRun")
        @Config.RangeDouble(min = 2.0, max = 32.0)
        public double reachMaxRun = 12.0;

        @Config.Comment("Максимальный зазор между соседними стоящими, чтобы считаться одной цепочкой.")
        @Config.LangKey(P + "linkGap")
        @Config.RangeDouble(min = 1.7, max = 8.0)
        public double linkGap = 3.2;

        @Config.Comment("Максимум стоящих, через которых можно перепрыгнуть за один заход.")
        @Config.LangKey(P + "maxChain")
        @Config.RangeInt(min = 1, max = 32)
        public int maxChain = 8;

        @Config.Comment("Пауза между заходами в тиках (20 тиков = 1 секунда).")
        @Config.LangKey(P + "cooldownTicks")
        @Config.RangeInt(min = 0, max = 400)
        public int cooldownTicks = 20;

        @Config.Comment("После удачной чехарды прыгающий сам встаёт в позу перед последним.")
        @Config.LangKey(P + "finishInPose")
        public boolean finishInPose = true;
    }

    public static final class Qte {
        @Config.Comment("Сложность QTE: 0.4 - очень мягко, 1.0 - обычно, 2.5 - жёстко.")
        @Config.LangKey(P + "difficulty")
        @Config.RangeDouble(min = 0.4, max = 2.5)
        public double difficulty = 1.0;

        @Config.Comment("Сколько тиков спотыкается после промаха (замедление).")
        @Config.LangKey(P + "stumbleTicks")
        @Config.RangeInt(min = 0, max = 200)
        public int stumbleTicks = 24;

        @Config.Comment("Запас времени сервера на ответ клиента в тиках (защита от лагов).")
        @Config.LangKey(P + "qteGraceTicks")
        @Config.RangeInt(min = 10, max = 400)
        public int qteGraceTicks = 40;

        @Config.Comment("Падения при неудачном прыжке (кувырок, на спину, на бок и т. д.). Если выключить, будет только спотыкание.")
        @Config.LangKey(P + "ragdoll")
        public boolean ragdoll = true;

        @Config.Comment({"Опыт за каждый чистый прыжок в долях текущего уровня (0.25 - четверть шкалы опыта, 0 - выключить).",
                "Идеальный прыжок даёт столько целиком, чем хуже прыжок, тем меньше (самый слабый чистый около 40%)."})
        @Config.LangKey(P + "xpPerHop")
        @Config.RangeDouble(min = 0.0, max = 1.0)
        public double xpPerHop = 0.25;

        @Config.Comment("Множитель опыта за прыжок (0 - опыта нет). Умножается на xpPerHop и на качество прыжка.")
        @Config.LangKey(P + "xpMultiplier")
        @Config.RangeDouble(min = 0.0, max = 10.0)
        public double xpMultiplier = 1.0;

        @Config.Comment("Звуки и частицы чехарды.")
        @Config.LangKey(P + "playEffects")
        public boolean playEffects = true;
    }

    // ------------------------------------------------------------------ дальность на клиенте

    private static volatile boolean synced;
    private static volatile double syncMin, syncMax, syncMaxRun;

    /** Клиент получил серверные дальности при входе: подсказки должны считать по ним, а не по локальному файлу. */
    public static void applySync(double min, double max, double maxRun) {
        syncMin = min;
        syncMax = max;
        syncMaxRun = maxRun;
        synced = true;
    }

    public static void clearSync() {
        synced = false;
    }

    public static double reachMinSafe() {
        return synced ? syncMin : leap.reachMin;
    }

    public static double reachMaxSafe() {
        return synced ? syncMax : leap.reachMax;
    }

    /** Максимальная дальность до первого стоящего: с разбегом своя, но не меньше обычной. Общая для сервера и подсказки. */
    public static double reachMaxFor(boolean running) {
        double normal = reachMaxSafe();
        if (!running) return normal;
        return Math.max(normal, synced ? syncMaxRun : leap.reachMaxRun);
    }

    private LeapConfig() {
    }
}
