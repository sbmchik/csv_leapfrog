package ru.csv.leapfrog.server;

import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import ru.csv.leapfrog.core.PoseType;
import ru.csv.leapfrog.net.Payloads.LeapLandC2S;
import ru.csv.leapfrog.net.Payloads.LeapRequestC2S;
import ru.csv.leapfrog.net.Payloads.LeapResultC2S;
import ru.csv.leapfrog.net.Payloads.PoseRequestC2S;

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
        PoseManager.set(p, PoseType.byId(msg.poseId()));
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
