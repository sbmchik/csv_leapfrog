package ru.chsv.leapfrog.client;

import net.minecraft.util.Mth;
import ru.chsv.leapfrog.core.PoseType;

/**
 * Что делать с моделью игрока: наклон корпуса вокруг бёдер (через PoseStack) и углы конечностей (через миксин).
 * Углы конечностей по умолчанию «вертикально к земле» — тогда поза O выглядит как стол на четырёх опорах,
 * а V — как согнутый в поясе человек с опущенными руками.
 */
public final class PoseAnim {
    private PoseAnim() {
    }

    /** Высота бёдер над землёй, блоки (ноги 12/16). */
    public static final float HIP = 0.75f;
    public static final float TILT_O = 90f;
    public static final float TILT_V = 60f;
    private static final float EASE_TICKS = 6f;

    /**
     * @param tilt   наклон вперёд вокруг бёдер, градусы
     * @param roll   крен вбок, градусы
     * @param armR   xRot правой руки (рад), armL — левой
     * @param legR   xRot правой ноги (рад), legL — левой
     * @param armZ   развод рук в стороны (рад, положительное — наружу)
     * @param legZ   развод ног в стороны (рад, положительное — наружу)
     */
    public record View(float tilt, float roll, float armR, float armL, float legR, float legL,
                       float armZ, float legZ, boolean active) {
        public static final View NONE = new View(0, 0, 0, 0, 0, 0, 0, 0, false);
    }

    // Состояние «сейчас рисуем этого игрока»: ставится в RenderPlayerEvent.Pre, читается миксином модели.
    public static volatile int currentId = -1;
    public static volatile View current = View.NONE;

    private static float tiltOf(PoseType t) {
        return switch (t) {
            case O -> TILT_O;
            case V -> TILT_V;
            case NONE -> 0f;
        };
    }

    private static float ease(float x) {
        x = Mth.clamp(x, 0f, 1f);
        return x * x * (3f - 2f * x);
    }

    public static View of(int id, float partial) {
        float tilt = tiltOf(ClientState.poseOf(id));
        ClientState.PoseChange c = ClientState.CHANGES.get(id);
        if (c != null) {
            float k = ease((ClientState.ticks + partial - c.tick()) / EASE_TICKS);
            tilt = Mth.lerp(k, tiltOf(c.from()), tiltOf(c.to()));
        }

        float roll = 0f;
        float rad = tilt * Mth.DEG_TO_RAD;
        float armR = -rad, armL = -rad, legR = -rad, legL = -rad;
        float armZ = 0f, legZ = 0f;
        boolean active = tilt > 0.5f;

        ClientState.Anim a = ClientState.ANIMS.get(id);
        if (a != null) {
            float t = a.progress(partial);
            if (t >= 0f && t < 1f) {
                active = true;
                float age = (ClientState.ticks + partial) * 0.9f;
                switch (a.kind()) {
                    case 1 -> { // полёт: руки вверх, ноги врозь, корпус из наклона вперёд в откидывание назад
                        tilt = Mth.lerp(t, 32f, -22f);
                        float spread = Mth.sin(Mth.clamp(t * 1.15f, 0f, 1f) * Mth.PI);
                        armR = armL = -2.75f + 0.35f * t;
                        armZ = 0.35f;
                        legR = legL = -0.45f * spread;
                        legZ = 0.62f * spread;
                    }
                    case 2 -> { // спотыкание: качается и машет руками
                        float decay = 1f - t;
                        tilt = 24f * decay;
                        roll = 15f * Mth.sin(t * Mth.PI * 5f) * decay;
                        armR = -1.1f + 0.9f * Mth.sin(age * 1.6f) * decay;
                        armL = -1.1f - 0.9f * Mth.sin(age * 1.6f) * decay;
                        armZ = 0.5f * decay;
                        legR = 0.5f * Mth.sin(age * 1.6f) * decay;
                        legL = -0.5f * Mth.sin(age * 1.6f) * decay;
                    }
                    case 3 -> { // идеальное приземление: руки вверх
                        float up = Mth.sin(Mth.clamp(t, 0f, 1f) * Mth.PI);
                        tilt = 0f;
                        armR = armL = -3.0f * up;
                        armZ = 0.3f * up;
                        legR = legL = 0f;
                    }
                    default -> active = tilt > 0.5f;
                }
            }
        }
        if (!active) return View.NONE;
        return new View(tilt, roll, armR, armL, legR, legL, armZ, legZ, true);
    }
}
