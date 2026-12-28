package ru.csv.leapfrog.client;

import net.minecraft.client.Minecraft;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.client.registry.ClientRegistry;
import ru.csv.leapfrog.CommonProxy;


/** Клиентская сторона: клавиши, события, интерфейс. */
public class ClientProxy extends CommonProxy {
    @Override
    public void preInit() {
        ClientRegistry.registerKeyBinding(Keys.POSE);
        ClientRegistry.registerKeyBinding(Keys.LEAP);
        ClientRegistry.registerKeyBinding(Keys.QTE);
        ClientRegistry.registerKeyBinding(Keys.REPLAY);
        MinecraftForge.EVENT_BUS.register(new ClientEvents());
        MinecraftForge.EVENT_BUS.register(new LeapHud());
    }

    @Override
    public void runOnClient(Runnable r) {
        Minecraft.getMinecraft().addScheduledTask(r);
    }
}
