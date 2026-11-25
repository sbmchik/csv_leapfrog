package ru.chsv.leapfrog.config;

import net.neoforged.neoforge.common.ModConfigSpec;

/** Клиентские настройки: камера, интерфейс, предпочтения. */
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

    public enum PosePreference {
        /** Брать позу из серверного конфига. */
        SERVER_DEFAULT,
        O,
        V
    }

    public static final ModConfigSpec.EnumValue<CameraMode> CAMERA_MODE;
    public static final ModConfigSpec.BooleanValue CINEMATIC;
    public static final ModConfigSpec.DoubleValue CINEMATIC_INTENSITY;
    public static final ModConfigSpec.DoubleValue FOV_KICK;
    public static final ModConfigSpec.BooleanValue LETTERBOX;
    public static final ModConfigSpec.DoubleValue HUD_SCALE;
    public static final ModConfigSpec.BooleanValue SHOW_HINTS;
    public static final ModConfigSpec.BooleanValue JUMP_STARTS_LEAP;
    public static final ModConfigSpec.EnumValue<PosePreference> POSE_PREFERENCE;
    public static final ModConfigSpec.BooleanValue UI_SOUNDS;

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        String p = "chsv_leapfrog.configuration.";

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

        b.push("controls");
        JUMP_STARTS_LEAP = b.comment("Прыжок (пробел) рядом со стоящим в позе запускает чехарду.")
                .translation(p + "jumpStartsLeap")
                .define("jumpStartsLeap", true);
        POSE_PREFERENCE = b.comment("Какую позу принимать по клавише: из серверного конфига, всегда O или всегда V.")
                .translation(p + "posePreference")
                .defineEnum("posePreference", PosePreference.SERVER_DEFAULT);
        b.pop();

        SPEC = b.build();
    }

    private ClientConfig() {
    }
}
