package ru.csv.leapfrog.server;

import net.minecraft.entity.player.EntityPlayerMP;
import ru.csv.leapfrog.core.PoseType;
import ru.csv.leapfrog.net.Messages.LeapLandC2S;
import ru.csv.leapfrog.net.Messages.LeapResultC2S;
import ru.csv.leapfrog.net.Messages.PoseRequestC2S;

/** Обработчики пакетов от клиентов. Вызываются в главном потоке сервера. */
public final class ServerHandlers {
    private ServerHandlers() {
    }

    public static void onPoseRequest(EntityPlayerMP p, PoseRequestC2S msg) {
        PoseManager.set(p, PoseType.byId(msg.poseId));
    }

    public static void onLeapRequest(EntityPlayerMP p) {
        LeapService.start(p);
    }

    public static void onLeapResult(EntityPlayerMP p, LeapResultC2S msg) {
        LeapService.onResult(p, msg);
    }

    public static void onLeapLand(EntityPlayerMP p, LeapLandC2S msg) {
        LeapService.onLand(p, msg);
    }
}
