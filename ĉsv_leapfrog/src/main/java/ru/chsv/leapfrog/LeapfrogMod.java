package ru.chsv.leapfrog;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import ru.chsv.leapfrog.config.LeapConfig;
import ru.chsv.leapfrog.net.Payloads;
import ru.chsv.leapfrog.server.ServerEvents;

/** Общая точка входа: сеть, серверные настройки, серверные события. */
@Mod(LeapfrogMod.MOD_ID)
public class LeapfrogMod {
    public static final String MOD_ID = "chsv_leapfrog";

    public LeapfrogMod(IEventBus modBus, ModContainer container) {
        modBus.addListener(Payloads::register);
        container.registerConfig(ModConfig.Type.SERVER, LeapConfig.SPEC);
        NeoForge.EVENT_BUS.register(new ServerEvents());
    }
}
