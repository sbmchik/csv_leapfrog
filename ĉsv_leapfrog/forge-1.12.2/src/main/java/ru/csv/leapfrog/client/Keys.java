package ru.csv.leapfrog.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.settings.KeyBinding;
import net.minecraftforge.client.settings.IKeyConflictContext;
import net.minecraftforge.client.settings.KeyConflictContext;
import org.lwjgl.input.Keyboard;

/** Клавиши мода. Все переназначаются в «Настройки → Управление → ЧСВ Чехарда». */
public final class Keys {
    public static final String CATEGORY = "key.categories.csv_leapfrog";

    /**
     * Контекст без конфликтов: по умолчанию «перепрыгнуть» и «QTE» совпадают с пробелом (прыжок), и меню управления
     * не должно подсвечивать это красным. Рядом со стоящим в позе пробел запускает чехарду, а не обычный прыжок.
     */
    private static final IKeyConflictContext NO_CONFLICT = new IKeyConflictContext() {
        @Override
        public boolean isActive() {
            return Minecraft.getMinecraft().currentScreen == null;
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
    public static final KeyBinding POSE = new KeyBinding("key.csv_leapfrog.pose",
            KeyConflictContext.IN_GAME, Keyboard.KEY_G, CATEGORY);

    /** Перепрыгнуть через стоящего в позе (в том числе из своей позы). По умолчанию пробел. */
    public static final KeyBinding LEAP = new KeyBinding("key.csv_leapfrog.leap",
            NO_CONFLICT, Keyboard.KEY_SPACE, CATEGORY);

    /** Нажатие в QTE во время чехарды. По умолчанию пробел, назначается отдельно от прыжка. */
    public static final KeyBinding QTE = new KeyBinding("key.csv_leapfrog.qte",
            NO_CONFLICT, Keyboard.KEY_SPACE, CATEGORY);

    /** Инстант-реплей последней чехарды (во время показа пропускает его). По умолчанию R. */
    public static final KeyBinding REPLAY = new KeyBinding("key.csv_leapfrog.replay",
            KeyConflictContext.IN_GAME, Keyboard.KEY_R, CATEGORY);

    private Keys() {
    }

    /** Нажата ли именно эта клавиша (по коду события клавиатуры), с учётом контекста. */
    public static boolean is(KeyBinding kb, int keyCode) {
        return keyCode != Keyboard.KEY_NONE && keyCode == kb.getKeyCode() && kb.getKeyConflictContext().isActive();
    }

    public static String name(KeyBinding kb) {
        return kb.getDisplayName();
    }
}
