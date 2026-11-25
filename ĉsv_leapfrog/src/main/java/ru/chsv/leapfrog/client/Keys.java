package ru.chsv.leapfrog.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.neoforged.neoforge.client.settings.IKeyConflictContext;
import net.neoforged.neoforge.client.settings.KeyConflictContext;

/** Клавиши мода. Обе переназначаются в «Управление → ЧСВ Чехарда». */
public final class Keys {
    public static final String CATEGORY = "key.categories.chsv_leapfrog";

    /**
     * Контекст без конфликтов: по умолчанию клавиша чехарды совпадает с пробелом (прыжок), и меню управления
     * не должно подсвечивать это красным. Рядом со стоящим в позе пробел запускает чехарду, а не обычный прыжок.
     */
    private static final IKeyConflictContext NO_CONFLICT = new IKeyConflictContext() {
        @Override
        public boolean isActive() {
            return Minecraft.getInstance().screen == null;
        }

        @Override
        public boolean conflicts(IKeyConflictContext other) {
            return false;
        }
    };

    /**
     * Поза. {@code G} — на четвереньках (O), {@code Ctrl+G} — согнувшись (V), {@code Shift+G} — снять позу.
     * Та же клавиша для своей позы тоже её снимает.
     */
    public static final KeyMapping POSE = new KeyMapping("key.chsv_leapfrog.pose",
            KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, InputConstants.KEY_G, CATEGORY);

    /** Прыжок через стоящего в позе и нажатие в QTE. По умолчанию пробел. */
    public static final KeyMapping LEAP = new KeyMapping("key.chsv_leapfrog.leap",
            NO_CONFLICT, InputConstants.Type.KEYSYM, InputConstants.KEY_SPACE, CATEGORY);

    private Keys() {
    }
}
