package ru.csv.leapfrog.client;

import net.minecraft.util.math.MathHelper;
import ru.csv.leapfrog.core.PoseType;

/**
 * Что делать с моделью игрока: наклон корпуса вокруг оси (через GL-матрицу) и углы конечностей (через PoseRenderer).
 * Углы конечностей по умолчанию «вертикально к земле»: O выглядит как стол на четырёх опорах,
 * V как человек, согнувшийся в бёдрах с опущенной головой и руками на коленях.
 */
public final class PoseAnim {
    private PoseAnim() {
    }

    private static final float PI = (float) Math.PI;
    private static final float DEG_TO_RAD = (float) (Math.PI / 180.0);

    /** Высота бёдер над землёй, блоки (ноги 12/16). */
    public static final float HIP = 0.75f;
    /** Ось падения на землю: чуть выше пяток. */
    private static final float GROUND = 0.12f;
    public static final float TILT_O = 90f;
    /** V менее сгорблена, чем O: корпус наклонён на 45°, а не лежит горизонтально. */
    public static final float TILT_V = 45f;
    private static final float HEAD_TUCK_V = 0.85f;
    private static final float EASE_TICKS = 6f;

    static float lerp(float t, float a, float b) {
        return a + (b - a) * t;
    }

    /**
     * tilt — наклон вперёд вокруг оси, градусы (отрицательный — назад); roll — крен вбок; pivot — высота оси над землёй;
     * lift — подъём всей модели (кувырок); armR/armL, legR/legL — rotateAngleX конечностей (рад); armZ/legZ — развод
     * в стороны (рад); headBias — опущенная голова (рад), если headLock, голова не следит за взглядом.
     */
    public static final class View {
        public final float tilt, roll, pivot, lift, armR, armL, legR, legL, armZ, legZ, headBias;
        public final boolean headLock, active;

        public View(float tilt, float roll, float pivot, float lift, float armR, float armL, float legR, float legL,
                    float armZ, float legZ, float headBias, boolean headLock, boolean active) {
            this.tilt = tilt;
            this.roll = roll;
            this.pivot = pivot;
            this.lift = lift;
            this.armR = armR;
            this.armL = armL;
            this.legR = legR;
            this.legL = legL;
            this.armZ = armZ;
            this.legZ = legZ;
            this.headBias = headBias;
            this.headLock = headLock;
            this.active = active;
        }

        public static final View NONE = new View(0, 0, HIP, 0, 0, 0, 0, 0, 0, 0, 0, false, false);
    }

    /** Смешивает два вида позы (для реплея, где кадры записаны по тикам). Если один из них не в позе, берём ближайший. */
    public static View lerp(View a, View b, float t) {
        if (a == null) return b == null ? View.NONE : b;
        if (b == null) return a;
        if (a.active != b.active) return t < 0.5f ? a : b;
        if (!a.active) return View.NONE;
        return new View(lerp(t, a.tilt, b.tilt), lerp(t, a.roll, b.roll), lerp(t, a.pivot, b.pivot),
                lerp(t, a.lift, b.lift), lerp(t, a.armR, b.armR), lerp(t, a.armL, b.armL),
                lerp(t, a.legR, b.legR), lerp(t, a.legL, b.legL), lerp(t, a.armZ, b.armZ),
                lerp(t, a.legZ, b.legZ), lerp(t, a.headBias, b.headBias), a.headLock || b.headLock, true);
    }

    // Состояние «сейчас рисуем этого игрока»: ставится в RenderPlayerEvent.Pre, читается частями модели PoseRenderer.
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
        switch (t) {
            case O:
                return TILT_O;
            case V:
                return TILT_V;
            default:
                return 0f;
        }
    }

    private static float headOf(PoseType t) {
        return t == PoseType.V ? HEAD_TUCK_V : 0f;
    }

    private static float ease(float x) {
        x = MathHelper.clamp(x, 0f, 1f);
        return x * x * (3f - 2f * x);
    }

    public static View of(int id, float partial) {
        PoseType cur = ClientState.poseOf(id);
        float tilt = tiltOf(cur);
        float head = headOf(cur);
        ClientState.PoseChange c = ClientState.CHANGES.get(id);
        if (c != null) {
            float k = ease((ClientState.ticks + partial - c.tick) / EASE_TICKS);
            tilt = lerp(k, tiltOf(c.from), tiltOf(c.to));
            head = lerp(k, headOf(c.from), headOf(c.to));
        }

        B b = new B();
        float rad = tilt * DEG_TO_RAD;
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
                B anim;
                switch (a.kind) {
                    case 1:
                        anim = flight(t);
                        break;
                    case 2:
                        anim = stumble(t, age);
                        break;
                    case 3:
                        anim = victory(t);
                        break;
                    case 4:
                        anim = fall(a.variant, t, age);
                        break;
                    default:
                        anim = null;
                }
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
        float spread = MathHelper.sin(MathHelper.clamp(t * 1.15f, 0f, 1f) * PI);
        b.tilt = lerp(t, 32f, -22f);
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
        float sw = MathHelper.sin(age * 1.6f) * decay;
        b.tilt = 24f * decay;
        b.roll = 15f * MathHelper.sin(t * PI * 5f) * decay;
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
        float up = MathHelper.sin(MathHelper.clamp(t, 0f, 1f) * PI);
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
            case 0: { // лицом вниз, руки вперёд
                float k = lying(t, 0.20f, 0.72f);
                b.pivot = GROUND;
                b.tilt = 90f * k;
                b.armR = b.armL = -2.9f * k;
                b.armZ = 0.25f * k;
                b.legR = b.legL = 0.12f * k;
                b.legZ = 0.2f * k;
                break;
            }
            case 1: { // на спину, руки в стороны
                float k = lying(t, 0.20f, 0.72f);
                b.pivot = GROUND;
                b.tilt = -90f * k;
                b.armR = b.armL = -0.2f * k;
                b.armZ = 1.25f * k;
                b.legZ = 0.3f * k;
                break;
            }
            case 2:
            case 3: { // на бок, рука вверх, ноги согнуты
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
                break;
            }
            case 4: { // кувырок вперёд с группировкой
                float u = MathHelper.clamp(t / 0.72f, 0f, 1f);
                float tuck = MathHelper.sin(PI * u);
                b.pivot = 0.9f;
                b.tilt = 360f * ease(u);
                b.lift = 0.55f * MathHelper.sin(PI * u);
                b.armR = b.armL = -1.4f * tuck;
                b.legR = b.legL = -1.5f * tuck;
                if (t > 0.72f) { // после приземления слегка качается
                    float w = (t - 0.72f) / 0.28f;
                    b.roll = 6f * MathHelper.sin(w * PI * 3f) * (1f - w);
                }
                break;
            }
            default: { // «звезда»: на спине, руки и ноги врозь, чуть подпрыгивает
                float k = lying(t, 0.28f, 0.78f);
                b.pivot = GROUND;
                b.tilt = -90f * k + 3f * MathHelper.sin(age * 0.9f) * k;
                b.armR = b.armL = -0.15f * k;
                b.armZ = 1.45f * k;
                b.legZ = 0.75f * k;
                break;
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
