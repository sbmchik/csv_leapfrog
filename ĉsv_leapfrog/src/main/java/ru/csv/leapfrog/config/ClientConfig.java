package ru.csv.leapfrog.config;

import net.neoforged.neoforge.common.ModConfigSpec;
import ru.csv.leapfrog.core.PoseType;

/** Клиентские настройки: камера, интерфейс, фокус. */
public final class ClientConfig {
    public static final ModConfigSpec SPEC;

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

    public static final ModConfigSpec.EnumValue<ReplayMode> REPLAY_MODE;
    public static final ModConfigSpec.DoubleValue REPLAY_SPEED;
    public static final ModConfigSpec.EnumValue<CameraMode> CAMERA_MODE;
    public static final ModConfigSpec.BooleanValue CINEMATIC;
    public static final ModConfigSpec.DoubleValue CINEMATIC_INTENSITY;
    public static final ModConfigSpec.DoubleValue FOV_KICK;
    public static final ModConfigSpec.BooleanValue LETTERBOX;
    public static final ModConfigSpec.BooleanValue FOCUS_SLOWMO;
    public static final ModConfigSpec.DoubleValue FOCUS_FX;
    public static final ModConfigSpec.DoubleValue HUD_SCALE;
    public static final ModConfigSpec.BooleanValue SHOW_HINTS;
    public static final ModConfigSpec.BooleanValue UI_SOUNDS;
    public static final ModConfigSpec.EnumValue<PoseType> DEFAULT_POSE;
    public static final ModConfigSpec.BooleanValue STAND_UP_AFTER_JUMPED;
    public static final ModConfigSpec.BooleanValue QTE_MOUSE;

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        String p = "csv_leapfrog.configuration.";

        b.push("pose");
        DEFAULT_POSE = b.comment("Какую позу ставит клавиша позы (G): O (на четвереньках) или V (согнувшись). Ctrl+клавиша ставит вторую.")
                .translation(p + "defaultPose")
                .defineEnum("defaultPose", PoseType.O, PoseType.O, PoseType.V);
        STAND_UP_AFTER_JUMPED = b.comment("Вставать из позы, когда через тебя перепрыгнули (если спину задели, остаёшься в позе).")
                .translation(p + "standUpAfterJumped")
                .define("standUpAfterJumped", false);
        b.pop();

        b.push("replay");
        REPLAY_MODE = b.comment("Инстант-реплей чехарды: AUTO — сам после каждого захода, MANUAL — по клавише, OFF — выключен.")
                .translation(p + "replayMode")
                .defineEnum("replayMode", ReplayMode.MANUAL);
        REPLAY_SPEED = b.comment("Скорость реплея (1.0 — обычная, меньше — замедленный повтор).")
                .translation(p + "replaySpeed")
                .defineInRange("replaySpeed", 0.5, 0.2, 1.5);
        b.pop();

        b.push("controls");
        QTE_MOUSE = b.comment("Левая кнопка мыши тоже нажимает в QTE (кроме назначенной клавиши).")
                .translation(p + "qteMouse")
                .define("qteMouse", true);
        b.pop();

        b.push("camera");
        CAMERA_MODE = b.comment("Камера во время чехарды: третье лицо, первое лицо или не трогать.")
                .translation(p + "cameraMode")
                .defineEnum("cameraMode", CameraMode.THIRD);
        CINEMATIC = b.comment("Кинематографичная камера: наклон, сдвиг и смена поля зрения в прыжке.")
                .translation(p + "cinematic")
                .define("cinematic", true);
        CINEMATIC_INTENSITY = b.comment("Сила покачиваний камеры (0 — выключить).")
                .translation(p + "cinematicIntensity")
                .defineInRange("cinematicIntensity", 1.0, 0.0, 2.0);
        FOV_KICK = b.comment("Сила изменения поля зрения в полёте (0 — выключить).")
                .translation(p + "fovKick")
                .defineInRange("fovKick", 1.0, 0.0, 2.0);
        LETTERBOX = b.comment("Чёрные кинематографичные полосы сверху и снизу во время прыжка.")
                .translation(p + "letterbox")
                .define("letterbox", true);
        b.pop();

        b.push("focus");
        FOCUS_SLOWMO = b.comment("Слоу-мо в чехарде с разбегом: замедляется только ваш клиент, у остальных всё идёт как обычно.")
                .translation(p + "focusSlowmo")
                .define("focusSlowmo", true);
        FOCUS_FX = b.comment("Сила визуального эффекта фокуса: оттенок, виньетка, линии скорости (0 — выключить).")
                .translation(p + "focusFx")
                .defineInRange("focusFx", 1.0, 0.0, 1.5);
        b.pop();

        b.push("interface");
        HUD_SCALE = b.comment("Размер интерфейса QTE.")
                .translation(p + "hudScale")
                .defineInRange("hudScale", 1.0, 0.5, 2.0);
        SHOW_HINTS = b.comment("Показывать подсказки по клавишам рядом с позой.")
                .translation(p + "showHints")
                .define("showHints", true);
        UI_SOUNDS = b.comment("Звуки интерфейса QTE (щелчки, оценки).")
                .translation(p + "uiSounds")
                .define("uiSounds", true);
        b.pop();

        SPEC = b.build();
    }

    private ClientConfig() {
    }
}
