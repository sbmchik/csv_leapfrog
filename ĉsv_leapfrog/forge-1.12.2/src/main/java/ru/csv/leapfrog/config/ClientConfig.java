package ru.csv.leapfrog.config;

import net.minecraftforge.common.config.Config;
import ru.csv.leapfrog.CsvLeapfrog;

/** Клиентские настройки: поза, реплей, камера, интерфейс, фокус. Файл config/csv_leapfrog-client.cfg. */
@Config(modid = CsvLeapfrog.MOD_ID, name = "csv_leapfrog-client")
public final class ClientConfig {
    private static final String P = "csv_leapfrog.configuration.";

    public enum CameraMode {
        /** Третье лицо (по умолчанию). */
        THIRD,
        /** Первое лицо. */
        FIRST,
        /** Не трогать камеру игрока. */
        KEEP
    }

    public enum ReplayMode {
        /** Реплей включается сам после каждой чехарды. */
        AUTO,
        /** Реплей по клавише, после чехарды появляется подсказка (по умолчанию). */
        MANUAL,
        /** Реплея нет. */
        OFF
    }

    /** Поза по умолчанию (клавиша позы без Ctrl). */
    public enum DefaultPose {
        O,
        V
    }

    @Config.LangKey(P + "pose")
    public static final Pose pose = new Pose();
    @Config.LangKey(P + "replay")
    public static final Replay replay = new Replay();
    @Config.LangKey(P + "controls")
    public static final Controls controls = new Controls();
    @Config.LangKey(P + "camera")
    public static final Camera camera = new Camera();
    @Config.LangKey(P + "focus")
    public static final Focus focus = new Focus();
    @Config.LangKey(P + "interface")
    public static final Interface ui = new Interface();

    public static final class Pose {
        @Config.Comment("Какую позу ставит клавиша позы (G): O (на четвереньках) или V (согнувшись). Ctrl+клавиша ставит вторую.")
        @Config.LangKey(P + "defaultPose")
        public DefaultPose defaultPose = DefaultPose.O;

        @Config.Comment("Вставать из позы, когда через тебя перепрыгнули (если спину задели, остаёшься в позе).")
        @Config.LangKey(P + "standUpAfterJumped")
        public boolean standUpAfterJumped = false;
    }

    public static final class Replay {
        @Config.Comment("Инстант-реплей чехарды: AUTO - сам после каждого захода, MANUAL - по клавише, OFF - выключен.")
        @Config.LangKey(P + "replayMode")
        public ReplayMode replayMode = ReplayMode.MANUAL;

        @Config.Comment("Скорость реплея (1.0 - обычная, меньше - замедленный повтор).")
        @Config.LangKey(P + "replaySpeed")
        @Config.RangeDouble(min = 0.2, max = 1.5)
        public double replaySpeed = 0.5;
    }

    public static final class Controls {
        @Config.Comment("Левая кнопка мыши тоже нажимает в QTE (кроме назначенной клавиши).")
        @Config.LangKey(P + "qteMouse")
        public boolean qteMouse = true;
    }

    public static final class Camera {
        @Config.Comment("Камера во время чехарды: третье лицо, первое лицо или не трогать.")
        @Config.LangKey(P + "cameraMode")
        public CameraMode cameraMode = CameraMode.THIRD;

        @Config.Comment("Кинематографичная камера: наклон, сдвиг и смена поля зрения в прыжке.")
        @Config.LangKey(P + "cinematic")
        public boolean cinematic = true;

        @Config.Comment("Сила покачиваний камеры (0 - выключить).")
        @Config.LangKey(P + "cinematicIntensity")
        @Config.RangeDouble(min = 0.0, max = 2.0)
        public double cinematicIntensity = 1.0;

        @Config.Comment("Сила изменения поля зрения в полёте (0 - выключить).")
        @Config.LangKey(P + "fovKick")
        @Config.RangeDouble(min = 0.0, max = 2.0)
        public double fovKick = 1.0;

        @Config.Comment("Чёрные кинематографичные полосы сверху и снизу во время прыжка.")
        @Config.LangKey(P + "letterbox")
        public boolean letterbox = true;
    }

    public static final class Focus {
        @Config.Comment("Слоу-мо в чехарде с разбегом: замедляется только ваш клиент, у остальных всё идёт как обычно.")
        @Config.LangKey(P + "focusSlowmo")
        public boolean focusSlowmo = true;

        @Config.Comment("Сила визуального эффекта фокуса: оттенок, виньетка, линии скорости (0 - выключить).")
        @Config.LangKey(P + "focusFx")
        @Config.RangeDouble(min = 0.0, max = 1.5)
        public double focusFx = 1.0;
    }

    public static final class Interface {
        @Config.Comment("Размер интерфейса QTE.")
        @Config.LangKey(P + "hudScale")
        @Config.RangeDouble(min = 0.5, max = 2.0)
        public double hudScale = 1.0;

        @Config.Comment("Показывать подсказки по клавишам рядом с позой.")
        @Config.LangKey(P + "showHints")
        public boolean showHints = true;

        @Config.Comment("Звуки интерфейса QTE (щелчки, оценки).")
        @Config.LangKey(P + "uiSounds")
        public boolean uiSounds = true;
    }

    private ClientConfig() {
    }
}
