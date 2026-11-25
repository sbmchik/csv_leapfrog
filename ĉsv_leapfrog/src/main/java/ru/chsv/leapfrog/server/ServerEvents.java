package ru.chsv.leapfrog.server;

import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import ru.chsv.leapfrog.config.LeapConfig;

/** Подписки на игровые события на стороне сервера. */
public final class ServerEvents {

    @SubscribeEvent
    public void onServerTick(ServerTickEvent.Post event) {
        PoseManager.tick(event.getServer());
        LeapService.tick(event.getServer());
    }

    @SubscribeEvent
    public void onStartTracking(PlayerEvent.StartTracking event) {
        if (event.getEntity() instanceof ServerPlayer viewer && event.getTarget() instanceof ServerPlayer target) {
            PoseManager.sendTo(viewer, target);
        }
    }

    @SubscribeEvent
    public void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) {
            PoseManager.clear(p);
            LeapService.forget(p);
        }
    }

    @SubscribeEvent
    public void onDimensionChange(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) {
            LeapService.abort(p);
            PoseManager.clear(p);
        }
    }

    @SubscribeEvent
    public void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) {
            LeapService.forget(p);
            PoseManager.clear(p);
        }
    }

    @SubscribeEvent
    public void onDamage(LivingDamageEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer p) {
            LeapService.onHurt(p, event.getNewDamage());
            if (LeapConfig.EXIT_ON_HURT.get()) {
                PoseManager.clear(p);
            }
        }
    }
}
