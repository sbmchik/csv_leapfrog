package ru.csv.leapfrog;

import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.SidedProxy;
import net.minecraftforge.fml.common.event.FMLInitializationEvent;
import net.minecraftforge.fml.common.event.FMLPreInitializationEvent;
import ru.csv.leapfrog.net.Net;
import ru.csv.leapfrog.server.ServerEvents;

/** Общая точка входа: сеть, настройки, серверные события. */
@Mod(modid = CsvLeapfrog.MOD_ID, name = "\u0427\u0421\u0412 \u0427\u0435\u0445\u0430\u0440\u0434\u0430", version = CsvLeapfrog.VERSION,
        acceptedMinecraftVersions = "[1.12.2]", guiFactory = "ru.csv.leapfrog.client.CsvGuiFactory")
public class CsvLeapfrog {
    public static final String MOD_ID = "csv_leapfrog";
    public static final String VERSION = "0.5.1";

    @SidedProxy(clientSide = "ru.csv.leapfrog.client.ClientProxy", serverSide = "ru.csv.leapfrog.CommonProxy")
    public static CommonProxy proxy;

    @Mod.EventHandler
    public void preInit(FMLPreInitializationEvent e) {
        Net.init();
        MinecraftForge.EVENT_BUS.register(new ServerEvents());
        proxy.preInit();
    }

    @Mod.EventHandler
    public void init(FMLInitializationEvent e) {
        proxy.init();
    }
}
