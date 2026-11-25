package ru.chsv.leapfrog.server;

import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import ru.chsv.leapfrog.core.PoseType;
import ru.chsv.leapfrog.net.Payloads.LeapLandC2S;
import ru.chsv.leapfrog.net.Payloads.LeapRequestC2S;
import ru.chsv.leapfrog.net.Payloads.LeapResultC2S;
import ru.chsv.leapfrog.net.Payloads.PoseRequestC2S;

/** Обработчики пакетов от клиентов. Вызываются в главном потоке сервера. */
public final class ServerHandlers {
    private ServerHandlers() {
    }

    private static ServerPlayer player(IPayloadContext ctx) {
        return ctx.player() instanceof ServerPlayer sp ? sp : null;
    }

    public static void onPoseRequest(PoseRequestC2S msg, IPayloadContext ctx) {
        ServerPlayer p = player(ctx);
        if (p == null) return;
        // -1 — «поза по умолчанию» из серверного конфига (клиент её не знает).
        PoseType wanted = msg.poseId() == -1 ? ru.chsv.leapfrog.config.LeapConfig.defaultPose()
                : PoseType.byId(msg.poseId());
        PoseManager.set(p, wanted);
    }

    public static void onLeapRequest(LeapRequestC2S msg, IPayloadContext ctx) {
        ServerPlayer p = player(ctx);
        if (p != null) LeapService.start(p);
    }

    public static void onLeapResult(LeapResultC2S msg, IPayloadContext ctx) {
        ServerPlayer p = player(ctx);
        if (p != null) LeapService.onResult(p, msg);
    }

    public static void onLeapLand(LeapLandC2S msg, IPayloadContext ctx) {
        ServerPlayer p = player(ctx);
        if (p != null) LeapService.onLand(p, msg);
    }
}
