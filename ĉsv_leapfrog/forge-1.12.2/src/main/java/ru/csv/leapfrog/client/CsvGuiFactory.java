package ru.csv.leapfrog.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraftforge.fml.client.IModGuiFactory;
import net.minecraftforge.fml.client.config.GuiConfig;
import ru.csv.leapfrog.CsvLeapfrog;

import java.util.Set;

/** Кнопка «Настроить» в списке модов: экран настроек клиента и сервера из файлов @Config. */
public class CsvGuiFactory implements IModGuiFactory {
    @Override
    public void initialize(Minecraft minecraftInstance) {
    }

    @Override
    public boolean hasConfigGui() {
        return true;
    }

    @Override
    public GuiScreen createConfigGui(GuiScreen parentScreen) {
        return new GuiConfig(parentScreen, CsvLeapfrog.MOD_ID, "\u0427\u0421\u0412 \u0427\u0435\u0445\u0430\u0440\u0434\u0430");
    }

    @Override
    public Set<RuntimeOptionCategoryElement> runtimeGuiCategories() {
        return null;
    }
}
