package ru.csv.leapfrog.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.neoforged.neoforge.client.settings.IKeyConflictContext;
import net.neoforged.neoforge.client.settings.KeyConflictContext;

/** Клавиши мода. Все переназначаются в «Управление → ЧСВ Чехарда». */
public final class Keys {
    public static final String CATEGORY = "key.categories.csv_leapfrog";

    /**
     * Контекст без конфликтов: по умолчанию «перепрыгнуть» и «QTE» совпадают с пробелом (прыжок), и меню управления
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
     * Поза. {@code G} — поза по умолчанию (настройка defaultPose: O или V), {@code Ctrl+G} — вторая поза.
     * Та же комбинация для своей позы её снимает. Shift ни на что не влияет: обычное приседание.
     */
    public static final KeyMapping POSE = new KeyMapping("key.csv_leapfrog.pose",
            KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, InputConstants.KEY_G, CATEGORY);

    /** Перепрыгнуть через стоящего в позе (в том числе из своей позы). По умолчанию пробел. */
    public static final KeyMapping LEAP = new KeyMapping("key.csv_leapfrog.leap",
            NO_CONFLICT, InputConstants.Type.KEYSYM, InputConstants.KEY_SPACE, CATEGORY);

    /** Нажатие в QTE во время чехарды. По умолчанию пробел, назначается отдельно от прыжка. */
    public static final KeyMapping QTE = new KeyMapping("key.csv_leapfrog.qte",
            NO_CONFLICT, InputConstants.Type.KEYSYM, InputConstants.KEY_SPACE, CATEGORY);

    /** Инстант-реплей последней чехарды (во время показа пропускает его). По умолчанию R. */
    public static final KeyMapping REPLAY = new KeyMapping("key.csv_leapfrog.replay",
            KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, InputConstants.KEY_R, CATEGORY);

    private Keys() {
    }
}
