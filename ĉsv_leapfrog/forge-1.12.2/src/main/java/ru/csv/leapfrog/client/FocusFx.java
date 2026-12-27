package ru.csv.leapfrog.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.PositionedSoundRecord;
import net.minecraft.init.SoundEvents;
import net.minecraft.util.SoundEvent;
import net.minecraft.util.Timer;
import net.minecraft.util.math.MathHelper;
import net.minecraftforge.fml.relauncher.ReflectionHelper;
import ru.csv.leapfrog.config.ClientConfig;
import ru.csv.leapfrog.core.LeapRules;

import java.lang.reflect.Field;

/**
 * Режим фокуса (чехарда с разбегом): замедляется только клиент прыгающего, у остальных время идёт как обычно.
 * Замедление — это скорость тиков нашего клиентского Timer (в 1.12.2 нет /tick rate, поэтому правим его напрямую).
 * Включается за ~0.25 с, при срыве или конце плавно возвращается за ~0.4 с, а не рывком.
 */
public final class FocusFx {
    private static final double IN_SECONDS = 0.25;
    private static final double OUT_SECONDS = 0.40;
    private static final float NORMAL_TPS = 20.0f;

    private static float raw;
    private static double last = -1;
    private static boolean applied;
    private static float appliedTps = NORMAL_TPS;
    private static double nextBeat;
    private static double dubAt = -1;

    private static Field timerField;
    private static Field tickLengthField;
    private static boolean reflectFailed;

    private FocusFx() {
    }

    /** 0..1, со сглаживанием. Нужен интерфейсу и камере. */
    public static float amount() {
        float x = MathHelper.clamp(raw, 0f, 1f);
        return x * x * (3f - 2f * x);
    }

    /** Вызывается каждый кадр. */
    public static void frame() {
        Minecraft mc = Minecraft.getMinecraft();
        double now = ClientState.nowSec();
        double dt = last < 0 ? 0.0 : Math.max(0.0, Math.min(0.1, now - last));
        last = now;

        ClientState.Session s = ClientState.session;
        boolean want = s != null && s.focus && mc.world != null;
        float before = raw;
        raw = (float) Math.max(0.0, Math.min(1.0, raw + (want ? dt / IN_SECONDS : -dt / OUT_SECONDS)));

        if (before <= 0f && raw > 0f) sound(SoundEvents.ENTITY_ENDERMEN_TELEPORT, 0.7f, 0.6f);
        if (before > 0f && raw <= 0f) sound(SoundEvents.ENTITY_ENDERMEN_TELEPORT, 0.5f, 1.4f);
        if (raw > 0.9f && ClientConfig.ui.uiSounds) {
            // Сердцебиение. Звука вардена в 1.12.2 нет, поэтому «тук-тук» собран из низкого барабана.
            if (now >= nextBeat) {
                sound(SoundEvents.BLOCK_NOTE_BASEDRUM, 0.5f, 1.0f);
                dubAt = now + 0.2;
                nextBeat = now + 0.7;
            }
            if (dubAt > 0 && now >= dubAt) {
                sound(SoundEvents.BLOCK_NOTE_BASEDRUM, 0.5f, 0.6f);
                dubAt = -1;
            }
        }
        applyTickRate(mc);
    }

    private static void applyTickRate(Minecraft mc) {
        if (mc.world == null) {
            raw = 0f;
            applied = false;
            return;
        }
        float a = amount();
        if (a > 0f && ClientConfig.focus.focusSlowmo) {
            float target = NORMAL_TPS * (float) (1.0 + (LeapRules.FOCUS_FACTOR - 1.0) * a);
            setTps(mc, target);
            applied = true;
        } else if (applied) {
            setTps(mc, NORMAL_TPS);
            applied = false;
        }
    }

    /** Меняем длину тика у существующего Timer (без пересоздания, чтобы не сбивать интерполяцию кадров). */
    private static void setTps(Minecraft mc, float tps) {
        if (reflectFailed || Math.abs(tps - appliedTps) < 0.005f) return;
        try {
            if (timerField == null) {
                timerField = ReflectionHelper.findField(Minecraft.class, "field_71428_T", "timer");
                timerField.setAccessible(true);
            }
            Timer timer = (Timer) timerField.get(mc);
            if (tickLengthField == null) {
                tickLengthField = ReflectionHelper.findField(Timer.class, "field_194149_e", "tickLength");
                tickLengthField.setAccessible(true);
            }
            tickLengthField.setFloat(timer, 1000.0f / tps);
            appliedTps = tps;
        } catch (Throwable t) {
            // Не получилось подобраться к таймеру: слоу-мо отключается, остальное работает.
            reflectFailed = true;
        }
    }

    /** Аварийный возврат нормального времени (выход с сервера, смена мира, срыв). */
    public static void reset() {
        raw = 0f;
        Minecraft mc = Minecraft.getMinecraft();
        if (applied) setTps(mc, NORMAL_TPS);
        applied = false;
        appliedTps = NORMAL_TPS;
        last = -1;
    }

    /** Во сколько раз сейчас идёт медленнее обычного (для расчёта времени полёта на клиенте). */
    public static double sessionTimeFactor(ClientState.Session s) {
        return s.focus && ClientConfig.focus.focusSlowmo ? LeapRules.FOCUS_FACTOR : 1.0;
    }

    private static void sound(SoundEvent ev, float pitch, float volume) {
        if (ClientConfig.ui.uiSounds) {
            Minecraft.getMinecraft().getSoundHandler().playSound(PositionedSoundRecord.getRecord(ev, pitch, volume));
        }
    }
}
