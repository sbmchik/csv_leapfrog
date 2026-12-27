package ru.csv.leapfrog.server;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.fml.common.FMLCommonHandler;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.PlayerEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import ru.csv.leapfrog.config.LeapConfig;
import ru.csv.leapfrog.net.Messages.ConfigSyncS2C;
import ru.csv.leapfrog.net.Net;

/** Подписки на игровые события на стороне сервера. */
public final class ServerEvents {

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        net.minecraft.server.MinecraftServer server = FMLCommonHandler.instance().getMinecraftServerInstance();
        if (server == null) return;
        PoseManager.tick(server);
        LeapService.tick(server);
    }

    @SubscribeEvent
    public void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.player instanceof EntityPlayerMP) {
            Net.sendTo((EntityPlayerMP) event.player, new ConfigSyncS2C(LeapConfig.leap.reachMin,
                    LeapConfig.leap.reachMax, LeapConfig.leap.reachMaxRun));
        }
    }

    @SubscribeEvent
    public void onStartTracking(net.minecraftforge.event.entity.player.PlayerEvent.StartTracking event) {
        if (event.getEntityPlayer() instanceof EntityPlayerMP && event.getTarget() instanceof EntityPlayerMP) {
            PoseManager.sendTo((EntityPlayerMP) event.getEntityPlayer(), (EntityPlayerMP) event.getTarget());
        }
    }

    @SubscribeEvent
    public void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.player instanceof EntityPlayerMP) {
            EntityPlayerMP p = (EntityPlayerMP) event.player;
            PoseManager.clear(p);
            LeapService.forget(p);
        }
    }

    @SubscribeEvent
    public void onDimensionChange(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.player instanceof EntityPlayerMP) {
            EntityPlayerMP p = (EntityPlayerMP) event.player;
            LeapService.abort(p);
            PoseManager.clear(p);
        }
    }

    @SubscribeEvent
    public void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.player instanceof EntityPlayerMP) {
            EntityPlayerMP p = (EntityPlayerMP) event.player;
            LeapService.forget(p);
            PoseManager.clear(p);
        }
    }

    @SubscribeEvent
    public void onDamage(LivingDamageEvent event) {
        if (event.getEntityLiving() instanceof EntityPlayerMP) {
            EntityPlayerMP p = (EntityPlayerMP) event.getEntityLiving();
            LeapService.onHurt(p, event.getAmount());
            if (LeapConfig.pose.exitOnHurt) {
                PoseManager.clear(p);
            }
        }
    }
}
