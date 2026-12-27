package ru.csv.leapfrog.client;

import net.minecraft.util.Mth;
import ru.csv.leapfrog.core.PoseType;

/**
 * Что делать с моделью игрока: наклон корпуса вокруг оси (через PoseStack) и углы конечностей (через миксин).
 * Углы конечностей по умолчанию «вертикально к земле»: O выглядит как стол на четырёх опорах,
 * V как человек, согнувшийся в бёдрах с опущенной головой и руками на коленях.
 */
public final class PoseAnim {
    private PoseAnim() {
    }

    /** Высота бёдер над землёй, блоки (ноги 12/16). */
    public static final float HIP = 0.75f;
    /** Ось падения на землю: чуть выше пяток. */
    private static final float GROUND = 0.12f;
    public static final float TILT_O = 90f;
    /** V менее сгорблена, чем O: корпус наклонён на 45°, а не лежит горизонтально. */
    public static final float TILT_V = 45f;
    private static final float HEAD_TUCK_V = 0.85f;
    private static final float EASE_TICKS = 6f;

    /**
     * @param tilt     наклон вперёд вокруг оси, градусы (отрицательный — назад)
     * @param roll     крен вбок, градусы
     * @param pivot    высота оси наклона над землёй
     * @param lift     подъём всей модели (для кувырка)
     * @param armR     xRot правой руки (рад), armL — левой
     * @param legR     xRot правой ноги (рад), legL — левой
     * @param armZ     развод рук в стороны (рад, положительное — наружу)
     * @param legZ     развод ног в стороны (рад, положительное — наружу)
     * @param headBias опущенная голова (рад), если {@code headLock}, голова не следит за взглядом
     */
    public record View(float tilt, float roll, float pivot, float lift, float armR, float armL,
                       float legR, float legL, float armZ, float legZ, float headBias, boolean headLock,
                       boolean active) {
        public static final View NONE = new View(0, 0, HIP, 0, 0, 0, 0, 0, 0, 0, 0, false, false);
    }

    /** Смешивает два вида позы (для реплея, где кадры записаны по тикам). Если один из них не в позе, берём ближайший. */
    public static View lerp(View a, View b, float t) {
        if (a == null) return b == null ? View.NONE : b;
        if (b == null) return a;
        if (a.active() != b.active()) return t < 0.5f ? a : b;
        if (!a.active()) return View.NONE;
        return new View(Mth.lerp(t, a.tilt(), b.tilt()), Mth.lerp(t, a.roll(), b.roll()),
                Mth.lerp(t, a.pivot(), b.pivot()), Mth.lerp(t, a.lift(), b.lift()),
                Mth.lerp(t, a.armR(), b.armR()), Mth.lerp(t, a.armL(), b.armL()),
                Mth.lerp(t, a.legR(), b.legR()), Mth.lerp(t, a.legL(), b.legL()),
                Mth.lerp(t, a.armZ(), b.armZ()), Mth.lerp(t, a.legZ(), b.legZ()),
                Mth.lerp(t, a.headBias(), b.headBias()), a.headLock() || b.headLock(), true);
    }

    // Состояние «сейчас рисуем этого игрока»: ставится в RenderPlayerEvent.Pre, читается миксином модели.
    public static volatile int currentId = -1;
    public static volatile View current = View.NONE;

    /** Изменяемый набросок позы. */
    private static final class B {
        float tilt, roll, pivot = HIP, lift, armR, armL, legR, legL, armZ, legZ, headBias;
        boolean headLock;

        View build() {
            return new View(tilt, roll, pivot, lift, armR, armL, legR, legL, armZ, legZ, headBias, headLock, true);
        }
    }

    private static float tiltOf(PoseType t) {
        return switch (t) {
            case O -> TILT_O;
            case V -> TILT_V;
            case NONE -> 0f;
        };
    }

    private static float headOf(PoseType t) {
        return t == PoseType.V ? HEAD_TUCK_V : 0f;
    }

    private static float ease(float x) {
        x = Mth.clamp(x, 0f, 1f);
        return x * x * (3f - 2f * x);
    }

    public static View of(int id, float partial) {
        PoseType cur = ClientState.poseOf(id);
        float tilt = tiltOf(cur);
        float head = headOf(cur);
        ClientState.PoseChange c = ClientState.CHANGES.get(id);
        if (c != null) {
            float k = ease((ClientState.ticks + partial - c.tick()) / EASE_TICKS);
            tilt = Mth.lerp(k, tiltOf(c.from()), tiltOf(c.to()));
            head = Mth.lerp(k, headOf(c.from()), headOf(c.to()));
        }

        B b = new B();
        float rad = tilt * Mth.DEG_TO_RAD;
        b.tilt = tilt;
        b.armR = b.armL = b.legR = b.legL = -rad;
        // V: руки на коленях, чуть вперёд от вертикали.
        float hands = head > 0.05f ? -0.28f * (head / HEAD_TUCK_V) : 0f;
        b.armR += hands;
        b.armL += hands;
        b.headBias = head;
        b.headLock = head > 0.05f;
        boolean active = tilt > 0.5f;

        ClientState.Anim a = ClientState.ANIMS.get(id);
        if (a != null) {
            float t = a.progress(partial);
            if (t >= 0f && t < 1f) {
                float age = (ClientState.ticks + partial) * 0.9f;
                B anim = switch (a.kind()) {
                    case 1 -> flight(t);
                    case 2 -> stumble(t, age);
                    case 3 -> victory(t);
                    case 4 -> fall(a.variant(), t, age);
                    default -> null;
                };
                if (anim != null) {
                    b = anim;
                    active = true;
                }
            }
        }
        return active ? b.build() : View.NONE;
    }

    // ------------------------------------------------------------------ полёт и спотыкание

    /** Полёт: руки вверх, ноги врозь, корпус из наклона вперёд в откидывание назад. */
    private static B flight(float t) {
        B b = new B();
        float spread = Mth.sin(Mth.clamp(t * 1.15f, 0f, 1f) * Mth.PI);
        b.tilt = Mth.lerp(t, 32f, -22f);
        b.armR = b.armL = -2.75f + 0.35f * t;
        b.armZ = 0.35f;
        b.legR = b.legL = -0.45f * spread;
        b.legZ = 0.62f * spread;
        return b;
    }

    /** Спотыкание: качается и машет руками. */
    private static B stumble(float t, float age) {
        B b = new B();
        float decay = 1f - t;
        float sw = Mth.sin(age * 1.6f) * decay;
        b.tilt = 24f * decay;
        b.roll = 15f * Mth.sin(t * Mth.PI * 5f) * decay;
        b.armR = -1.1f + 0.9f * sw;
        b.armL = -1.1f - 0.9f * sw;
        b.armZ = 0.5f * decay;
        b.legR = 0.5f * sw;
        b.legL = -0.5f * sw;
        return b;
    }

    /** Идеальное приземление: руки вверх. */
    private static B victory(float t) {
        B b = new B();
        float up = Mth.sin(Mth.clamp(t, 0f, 1f) * Mth.PI);
        b.armR = b.armL = -3.0f * up;
        b.armZ = 0.3f * up;
        return b;
    }

    // ------------------------------------------------------------------ падения (рэгдолл-подобные, шесть вариантов)

    /**
     * Падение. Все варианты: упал, полежал, встал. Вариант выбирает сервер случайно:
     * 0 лицом вниз, 1 на спину, 2 и 3 на левый и правый бок, 4 кувырок, 5 «звезда» лёжа на спине.
     */
    private static B fall(int variant, float t, float age) {
        B b = new B();
        switch (variant) {
            case 0 -> { // лицом вниз, руки вперёд
                float k = lying(t, 0.20f, 0.72f);
                b.pivot = GROUND;
                b.tilt = 90f * k;
                b.armR = b.armL = -2.9f * k;
                b.armZ = 0.25f * k;
                b.legR = b.legL = 0.12f * k;
                b.legZ = 0.2f * k;
            }
            case 1 -> { // на спину, руки в стороны
                float k = lying(t, 0.20f, 0.72f);
                b.pivot = GROUND;
                b.tilt = -90f * k;
                b.armR = b.armL = -0.2f * k;
                b.armZ = 1.25f * k;
                b.legZ = 0.3f * k;
            }
            case 2, 3 -> { // на бок, рука вверх, ноги согнуты
                float k = lying(t, 0.22f, 0.72f);
                float side = variant == 2 ? 1f : -1f;
                b.pivot = GROUND;
                b.roll = 90f * side * k;
                b.tilt = 14f * k;
                b.armR = -2.4f * k;
                b.armL = 0.4f * k;
                b.armZ = 0.3f * k;
                b.legR = -0.55f * k;
                b.legL = 0.3f * k;
            }
            case 4 -> { // кувырок вперёд с группировкой
                float u = Mth.clamp(t / 0.72f, 0f, 1f);
                float tuck = Mth.sin(Mth.PI * u);
                b.pivot = 0.9f;
                b.tilt = 360f * ease(u);
                b.lift = 0.55f * Mth.sin(Mth.PI * u);
                b.armR = b.armL = -1.4f * tuck;
                b.legR = b.legL = -1.5f * tuck;
                if (t > 0.72f) { // после приземления слегка качается
                    float w = (t - 0.72f) / 0.28f;
                    b.roll = 6f * Mth.sin(w * Mth.PI * 3f) * (1f - w);
                }
            }
            default -> { // «звезда»: на спине, руки и ноги врозь, чуть подпрыгивает
                float k = lying(t, 0.28f, 0.78f);
                b.pivot = GROUND;
                b.tilt = -90f * k + 3f * Mth.sin(age * 0.9f) * k;
                b.armR = b.armL = -0.15f * k;
                b.armZ = 1.45f * k;
                b.legZ = 0.75f * k;
            }
        }
        return b;
    }

    /** Кривая «упал, лежит, встал»: 0 → 1 за долю {@code fallEnd}, держится до {@code getUpStart}, затем 1 → 0. */
    private static float lying(float t, float fallEnd, float getUpStart) {
        float down = ease(t / fallEnd);
        float up = ease((t - getUpStart) / (1f - getUpStart));
        return down * (1f - up);
    }
}
