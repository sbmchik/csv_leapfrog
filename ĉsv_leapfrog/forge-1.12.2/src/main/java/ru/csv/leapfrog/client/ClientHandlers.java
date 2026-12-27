package ru.csv.leapfrog.client;

import net.minecraft.client.Minecraft;
import ru.csv.leapfrog.config.ClientConfig;
import ru.csv.leapfrog.config.LeapConfig;
import ru.csv.leapfrog.core.PoseType;
import ru.csv.leapfrog.net.Messages.ConfigSyncS2C;
import ru.csv.leapfrog.net.Messages.LeapAnimS2C;
import ru.csv.leapfrog.net.Messages.LeapBeginS2C;
import ru.csv.leapfrog.net.Messages.LeapEndS2C;
import ru.csv.leapfrog.net.Messages.LeapFlightS2C;
import ru.csv.leapfrog.net.Messages.PoseRequestC2S;
import ru.csv.leapfrog.net.Messages.PoseSyncS2C;
import ru.csv.leapfrog.net.Net;

/** Обработчики пакетов от сервера (клиентская сторона, главный поток клиента). */
public final class ClientHandlers {
    private ClientHandlers() {
    }

    public static void onPoseSync(PoseSyncS2C msg) {
        PoseType t = PoseType.byId(msg.poseId);
        PoseType old = ClientState.poseOf(msg.entityId);
        if (old != t) {
            ClientState.CHANGES.put(msg.entityId, new ClientState.PoseChange(old, t, ClientState.ticks));
        }
        if (t.active()) {
            ClientState.POSES.put(msg.entityId, t);
        } else {
            ClientState.POSES.remove(msg.entityId);
        }
    }

    public static void onLeapBegin(LeapBeginS2C msg) {
        QteController.begin(msg);
    }

    public static void onLeapFlight(LeapFlightS2C msg) {
        QteController.flight(msg);
    }

    public static void onLeapAnim(LeapAnimS2C msg) {
        ClientState.ANIMS.put(msg.entityId, new ClientState.Anim(msg.kind, ClientState.ticks, msg.ticks, msg.variant));
    }

    public static void onLeapEnd(LeapEndS2C msg) {
        QteController.end(msg);
    }

    /** Через нас перепрыгнули: если в настройках включено, встаём из позы. */
    public static void onJumpedOver() {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.player == null || !ClientConfig.pose.standUpAfterJumped) return;
        if (ClientState.poseOf(mc.player.getEntityId()).active()) {
            Net.sendToServer(new PoseRequestC2S(PoseType.NONE.id));
        }
    }

    public static void onConfigSync(ConfigSyncS2C msg) {
        LeapConfig.applySync(msg.reachMin, msg.reachMax, msg.reachMaxRun);
    }
}
