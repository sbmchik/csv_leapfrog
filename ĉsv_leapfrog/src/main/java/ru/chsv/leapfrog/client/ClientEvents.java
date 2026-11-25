package ru.chsv.leapfrog.client;

import com.mojang.math.Axis;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.Input;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import ru.chsv.leapfrog.config.ClientConfig;
import ru.chsv.leapfrog.core.PoseType;
import ru.chsv.leapfrog.net.Payloads.LeapRequestC2S;
import ru.chsv.leapfrog.net.Payloads.PoseRequestC2S;

/** Клиентские события игровой шины: ввод, тики, камера, отрисовка поз. */
public final class ClientEvents {
    private static final double TARGET_RANGE = 8.0;
    private static final double TARGET_LATERAL = 1.4;
    private static final int REQUEST_COOLDOWN_TICKS = 15;

    private static boolean renderPushed;

    // ------------------------------------------------------------------ тик и клавиши

    @SubscribeEvent
    public void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        ClientState.ticks++;
        ClientState.ANIMS.values().removeIf(a -> ClientState.ticks - a.startTick() > a.durationTicks() + 2);
        ClientState.CHANGES.values().removeIf(c -> ClientState.ticks - c.tick() > 12);
        QteController.tick();

        boolean inSession = ClientState.session != null;
        while (Keys.LEAP.consumeClick()) {
            if (inSession) QteController.onPress();
            else requestLeap(mc);
        }
        while (mc.options.keyJump.consumeClick()) {
            if (inSession) QteController.onPress();
        }
        while (Keys.POSE.consumeClick()) {
            if (!inSession) togglePose(mc);
        }
    }

    private static void togglePose(Minecraft mc) {
        PoseType mine = ClientState.poseOf(mc.player.getId());
        int request;
        if (!mine.active()) {
            request = switch (ClientConfig.POSE_PREFERENCE.get()) {
                case O -> PoseType.O.id;
                case V -> PoseType.V.id;
                case SERVER_DEFAULT -> -1;
            };
        } else if (mc.player.isShiftKeyDown()) {
            request = mine.next().id;
        } else {
            request = PoseType.NONE.id;
        }
        PacketDistributor.sendToServer(new PoseRequestC2S(request));
    }

    private static void requestLeap(Minecraft mc) {
        LocalPlayer p = mc.player;
        if (ClientState.poseOf(p.getId()).active()) return;
        if (ClientState.ticks - ClientState.lastLeapRequestTick < REQUEST_COOLDOWN_TICKS) return;
        if (!hasTarget(mc)) {
            p.displayClientMessage(Component.translatable("message.chsv_leapfrog.no_target"), true);
            return;
        }
        ClientState.lastLeapRequestTick = ClientState.ticks;
        ClientState.pendingLeapUntil = ClientState.ticks + 10;
        PacketDistributor.sendToServer(new LeapRequestC2S());
    }

    /** Есть ли перед игроком стоящий в позе, через которого можно прыгнуть. */
    public static boolean hasTarget(Minecraft mc) {
        LocalPlayer me = mc.player;
        if (me == null || mc.level == null) return false;
        Vec3 look = me.getLookAngle();
        Vec3 dir = new Vec3(look.x, 0, look.z);
        if (dir.lengthSqr() < 1.0E-4) return false;
        dir = dir.normalize();
        for (AbstractClientPlayer o : mc.level.players()) {
            if (o == me || !ClientState.poseOf(o.getId()).active()) continue;
            double rx = o.getX() - me.getX();
            double rz = o.getZ() - me.getZ();
            double along = rx * dir.x + rz * dir.z;
            double lateral = Math.abs(rx * dir.z - rz * dir.x);
            if (along > 0.5 && along < TARGET_RANGE && lateral <= TARGET_LATERAL
                    && Math.abs(o.getY() - me.getY()) <= 1.5) {
                return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------ ввод движения

    @SubscribeEvent
    public void onMovementInput(MovementInputUpdateEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || event.getEntity() != mc.player) return;
        Input in = event.getInput();

        boolean frozen = ClientState.session != null
                || ClientState.ticks < ClientState.pendingLeapUntil
                || ClientState.poseOf(mc.player.getId()).active();
        if (frozen) {
            in.forwardImpulse = 0f;
            in.leftImpulse = 0f;
            in.up = in.down = in.left = in.right = false;
            in.jumping = false;
            return;
        }
        // Пробел рядом со стоящим в позе запускает чехарду вместо обычного прыжка.
        if (in.jumping && ClientConfig.JUMP_STARTS_LEAP.get() && mc.player.onGround() && hasTarget(mc)) {
            in.jumping = false;
            requestLeap(mc);
        }
    }

    /** Во время QTE левая кнопка мыши — тоже «нажать», а не бить и не ломать блоки. */
    @SubscribeEvent
    public void onInteraction(InputEvent.InteractionKeyMappingTriggered event) {
        if (ClientState.session == null) return;
        if (event.isAttack()) QteController.onPress();
        event.setCanceled(true);
        event.setSwingHand(false);
    }

    @SubscribeEvent
    public void onPlayerTickPre(PlayerTickEvent.Pre event) {
        if (event.getEntity() instanceof LocalPlayer lp) {
            QteController.steerPlayer(lp);
        }
    }

    // ------------------------------------------------------------------ камера

    @SubscribeEvent
    public void onCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        CameraFx.Angles a = CameraFx.angles();
        if (a == CameraFx.Angles.ZERO) return;
        event.setYaw(event.getYaw() + a.yaw());
        event.setPitch(event.getPitch() + a.pitch());
        event.setRoll(event.getRoll() + a.roll());
    }

    @SubscribeEvent
    public void onFov(ViewportEvent.ComputeFov event) {
        double d = CameraFx.fovDelta();
        if (d != 0.0) event.setFOV(Mth.clamp(event.getFOV() + d, 30.0, 110.0));
    }

    // ------------------------------------------------------------------ поза модели

    @SubscribeEvent
    public void onRenderPlayerPre(RenderPlayerEvent.Pre event) {
        Player pl = event.getEntity();
        float partial = event.getPartialTick();
        PoseAnim.View v = PoseAnim.of(pl.getId(), partial);
        if (!v.active()) {
            renderPushed = false;
            return;
        }
        PoseAnim.current = v;
        PoseAnim.currentId = pl.getId();

        PoseStack ps = event.getPoseStack();
        ps.pushPose();
        renderPushed = true;
        // Наклон нужен в системе координат корпуса (после ванильного поворота на 180 − yaw), поэтому оборачиваем в него.
        float yaw = Mth.rotLerp(partial, pl.yBodyRotO, pl.yBodyRot);
        ps.mulPose(Axis.YP.rotationDegrees(180f - yaw));
        ps.translate(0f, PoseAnim.HIP, 0f);
        ps.mulPose(Axis.XP.rotationDegrees(-v.tilt()));
        if (v.roll() != 0f) ps.mulPose(Axis.ZP.rotationDegrees(v.roll()));
        ps.translate(0f, -PoseAnim.HIP, 0f);
        ps.mulPose(Axis.YP.rotationDegrees(-(180f - yaw)));
    }

    @SubscribeEvent
    public void onRenderPlayerPost(RenderPlayerEvent.Post event) {
        PoseAnim.currentId = -1;
        PoseAnim.current = PoseAnim.View.NONE;
        if (renderPushed) {
            event.getPoseStack().popPose();
            renderPushed = false;
        }
    }

    // ------------------------------------------------------------------ сброс

    @SubscribeEvent
    public void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        QteController.abortLocal();
        ClientState.reset();
    }
}
