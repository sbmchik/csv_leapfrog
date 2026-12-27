package ru.csv.leapfrog.client;

import net.minecraft.client.Minecraft;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import ru.csv.leapfrog.config.ClientConfig;
import ru.csv.leapfrog.core.PoseType;
import ru.csv.leapfrog.net.Payloads.JumpedOverS2C;
import ru.csv.leapfrog.net.Payloads.LeapAnimS2C;
import ru.csv.leapfrog.net.Payloads.LeapBeginS2C;
import ru.csv.leapfrog.net.Payloads.LeapEndS2C;
import ru.csv.leapfrog.net.Payloads.LeapFlightS2C;
import ru.csv.leapfrog.net.Payloads.PoseRequestC2S;
import ru.csv.leapfrog.net.Payloads.PoseSyncS2C;

/** Обработчики пакетов от сервера (клиентская сторона). */
public final class ClientHandlers {
    private ClientHandlers() {
    }

    public static void onPoseSync(PoseSyncS2C msg, IPayloadContext ctx) {
        PoseType t = PoseType.byId(msg.poseId());
        PoseType old = ClientState.poseOf(msg.entityId());
        if (old != t) {
            ClientState.CHANGES.put(msg.entityId(), new ClientState.PoseChange(old, t, ClientState.ticks));
        }
        if (t.active()) {
            ClientState.POSES.put(msg.entityId(), t);
        } else {
            ClientState.POSES.remove(msg.entityId());
        }
    }

    public static void onLeapBegin(LeapBeginS2C msg, IPayloadContext ctx) {
        QteController.begin(msg);
    }

    public static void onLeapFlight(LeapFlightS2C msg, IPayloadContext ctx) {
        QteController.flight(msg);
    }

    public static void onLeapAnim(LeapAnimS2C msg, IPayloadContext ctx) {
        ClientState.ANIMS.put(msg.entityId(),
                new ClientState.Anim(msg.kind(), ClientState.ticks, msg.ticks(), msg.variant()));
    }

    public static void onLeapEnd(LeapEndS2C msg, IPayloadContext ctx) {
        QteController.end(msg);
    }

    /** Через нас перепрыгнули: если в настройках включено, встаём из позы. */
    public static void onJumpedOver(JumpedOverS2C msg, IPayloadContext ctx) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !ClientConfig.STAND_UP_AFTER_JUMPED.get()) return;
        if (ClientState.poseOf(mc.player.getId()).active()) {
            PacketDistributor.sendToServer(new PoseRequestC2S(PoseType.NONE.id));
        }
    }
}
