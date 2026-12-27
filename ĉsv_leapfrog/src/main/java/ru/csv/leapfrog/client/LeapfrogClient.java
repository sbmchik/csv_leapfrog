package ru.csv.leapfrog.client;

import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.common.NeoForge;
import ru.csv.leapfrog.LeapfrogMod;
import ru.csv.leapfrog.config.ClientConfig;

/** Клиентская точка входа (грузится только на клиенте). */
@Mod(value = LeapfrogMod.MOD_ID, dist = Dist.CLIENT)
public class LeapfrogClient {

    public LeapfrogClient(IEventBus modBus, ModContainer container) {
        container.registerConfig(ModConfig.Type.CLIENT, ClientConfig.SPEC);
        container.registerExtensionPoint(IConfigScreenFactory.class, ConfigurationScreen::new);

        modBus.addListener((RegisterKeyMappingsEvent e) -> {
            e.register(Keys.POSE);
            e.register(Keys.LEAP);
            e.register(Keys.QTE);
            e.register(Keys.REPLAY);
        });
        modBus.addListener((RegisterGuiLayersEvent e) ->
                e.registerAboveAll(ResourceLocation.fromNamespaceAndPath(LeapfrogMod.MOD_ID, "hud"), new LeapHud()));

        NeoForge.EVENT_BUS.register(new ClientEvents());
    }
}
