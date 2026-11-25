package ru.chsv.leapfrog.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.TickRateManager;
import ru.chsv.leapfrog.config.ClientConfig;
import ru.chsv.leapfrog.core.LeapRules;

/**
 * Режим фокуса (чехарда с разбегом): замедляется только клиент прыгающего, у остальных время идёт как обычно.
 * Замедление — это локальная скорость тиков клиента (то же, что делает /tick rate, но только у нас).
 * Включается за ~0.25 с, при срыве или конце плавно возвращается за ~0.4 с, а не рывком.
 */
public final class FocusFx {
    private static final double IN_SECONDS = 0.25;
    private static final double OUT_SECONDS = 0.40;

    private static float raw;
    private static double last = -1;
    private static float originalTps = -1;
    private static boolean applied;
    private static double nextBeat;

    private FocusFx() {
    }

    /** 0..1, со сглаживанием. Нужен интерфейсу и камере. */
    public static float amount() {
        float x = Mth.clamp(raw, 0f, 1f);
        return x * x * (3f - 2f * x);
    }

    /** Вызывается каждый кадр. */
    public static void frame() {
        Minecraft mc = Minecraft.getInstance();
        double now = ClientState.nowSec();
        double dt = last < 0 ? 0.0 : Mth.clamp(now - last, 0.0, 0.1);
        last = now;

        ClientState.Session s = ClientState.session;
        boolean want = s != null && s.focus && mc.level != null;
        float before = raw;
        raw = (float) Mth.clamp(raw + (want ? dt / IN_SECONDS : -dt / OUT_SECONDS), 0.0, 1.0);

        if (before <= 0f && raw > 0f) sound(mc, SoundEvents.ENDERMAN_TELEPORT, 0.6f, 0.7f);
        if (before > 0f && raw <= 0f) sound(mc, SoundEvents.ENDERMAN_TELEPORT, 1.4f, 0.5f);
        if (raw > 0.9f && now >= nextBeat && ClientConfig.UI_SOUNDS.get()) {
            sound(mc, SoundEvents.WARDEN_HEARTBEAT, 1.0f, 0.8f);
            nextBeat = now + 0.7;
        }
        applyTickRate(mc);
    }

    private static void applyTickRate(Minecraft mc) {
        if (mc.level == null) {
            raw = 0f;
            applied = false;
            originalTps = -1;
            return;
        }
        TickRateManager tm = mc.level.tickRateManager();
        float a = amount();
        if (a > 0f && ClientConfig.FOCUS_SLOWMO.get()) {
            if (originalTps < 0) originalTps = tm.tickrate();
            float target = originalTps * (float) Mth.lerp(a, 1.0, LeapRules.FOCUS_FACTOR);
            tm.setTickRate(target);
            applied = true;
        } else if (applied) {
            tm.setTickRate(originalTps > 0 ? originalTps : 20.0f);
            applied = false;
            originalTps = -1;
        }
    }

    /** Аварийный возврат нормального времени (выход с сервера, смена мира, срыв). */
    public static void reset() {
        raw = 0f;
        Minecraft mc = Minecraft.getInstance();
        if (applied && mc.level != null) {
            mc.level.tickRateManager().setTickRate(originalTps > 0 ? originalTps : 20.0f);
        }
        applied = false;
        originalTps = -1;
        last = -1;
    }

    /** Во сколько раз сейчас идёт медленнее обычного (для расчёта времени полёта на клиенте). */
    public static double sessionTimeFactor(ClientState.Session s) {
        return s.focus && ClientConfig.FOCUS_SLOWMO.get() ? LeapRules.FOCUS_FACTOR : 1.0;
    }

    private static void sound(Minecraft mc, SoundEvent ev, float pitch, float volume) {
        if (ClientConfig.UI_SOUNDS.get()) {
            mc.getSoundManager().play(SimpleSoundInstance.forUI(ev, pitch, volume));
        }
    }
}
