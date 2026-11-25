package ru.chsv.leapfrog.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.neoforged.neoforge.client.settings.KeyConflictContext;

/** Клавиши мода. Прыжок через стоящего можно запускать и пробелом (см. настройку jumpStartsLeap). */
public final class Keys {
    public static final String CATEGORY = "key.categories.chsv_leapfrog";

    /** Встать в позу / выйти из неё. Shift + клавиша — сменить O ↔ V. */
    public static final KeyMapping POSE = new KeyMapping("key.chsv_leapfrog.pose",
            KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, InputConstants.KEY_G, CATEGORY);

    /** Начать чехарду (и нажимать кнопку в QTE). */
    public static final KeyMapping LEAP = new KeyMapping("key.chsv_leapfrog.leap",
            KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, InputConstants.KEY_R, CATEGORY);

    private Keys() {
    }
}
