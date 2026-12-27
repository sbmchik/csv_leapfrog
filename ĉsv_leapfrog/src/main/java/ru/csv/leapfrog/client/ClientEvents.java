package ru.csv.leapfrog.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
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
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import ru.csv.leapfrog.config.ClientConfig;
import ru.csv.leapfrog.config.LeapConfig;
import ru.csv.leapfrog.core.LeapRules;
import ru.csv.leapfrog.core.PoseType;
import ru.csv.leapfrog.net.Payloads.LeapRequestC2S;
import ru.csv.leapfrog.net.Payloads.PoseRequestC2S;

/** Клиентские события игровой шины: ввод, тики, камера, отрисовка поз. */
public final class ClientEvents {
    private static final int REQUEST_COOLDOWN_TICKS = 15;

    private static boolean renderPushed;

    // ------------------------------------------------------------------ клавиши

    /**
     * Нажатия ловим «сырыми»: в фокусе клиентские тики идут в разы реже, и опрос в тике испортил бы тайминг QTE.
     */
    @SubscribeEvent
    public void onKey(InputEvent.Key event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.screen != null) return;
        if (event.getAction() != InputConstants.PRESS) return;
        int key = event.getKey();
        int scan = event.getScanCode();

        if (Keys.REPLAY.matches(key, scan)) {
            Replay.trigger();
            return;
        }
        if (Replay.playing()) return; // во время показа реплея остальные клавиши мода молчат
        if (Keys.POSE.matches(key, scan)) {
            if (ClientState.session == null) togglePose(mc);
            return;
        }
        // Отдельные назначения: «перепрыгнуть» и «нажатие в QTE». По умолчанию обе — пробел.
        if (ClientState.session != null) {
            if (Keys.QTE.matches(key, scan)) QteController.onPress();
            return;
        }
        if (Keys.LEAP.matches(key, scan)) requestLeap(mc);
    }

    /** Во время QTE левая кнопка мыши тоже «нажать», а не бить и не ломать блоки. */
    @SubscribeEvent
    public void onMouse(InputEvent.MouseButton.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        if (ClientState.session == null || mc.screen != null || mc.player == null) return;
        if (ClientConfig.QTE_MOUSE.get() && event.getButton() == 0 && event.getAction() == InputConstants.PRESS) {
            QteController.onPress();
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public void onInteraction(InputEvent.InteractionKeyMappingTriggered event) {
        if (ClientState.session == null && !Replay.playing()) return;
        event.setCanceled(true);
        event.setSwingHand(false);
    }

    /**
     * G — поза по умолчанию (настройка defaultPose), Ctrl+G — вторая поза. Та же комбинация для своей позы её снимает.
     * Shift тут ни при чём: это обычное приседание, и в позе оно даёт новые силуэты.
     */
    private static void togglePose(Minecraft mc) {
        PoseType mine = ClientState.poseOf(mc.player.getId());
        PoseType def = ClientConfig.DEFAULT_POSE.get();
        if (!def.active()) def = PoseType.O;
        PoseType want = Screen.hasControlDown() ? def.next() : def;
        PacketDistributor.sendToServer(new PoseRequestC2S(mine == want ? PoseType.NONE.id : want.id));
    }

    private static void requestLeap(Minecraft mc) {
        LocalPlayer p = mc.player;
        if (ClientState.ticks - ClientState.lastLeapRequestTick < REQUEST_COOLDOWN_TICKS) return;
        if (!hasTarget(mc)) {
            // Если клавиша чехарды совпадает с пробелом, «никого впереди» при каждом обычном прыжке — это спам.
            if (!Keys.LEAP.same(mc.options.keyJump)) {
                p.displayClientMessage(Component.translatable("message.csv_leapfrog.no_target"), true);
            }
            return;
        }
        ClientState.lastLeapRequestTick = ClientState.ticks;
        // При разбеге не тормозим: сервер запомнит спринт, а клиент добежит до точки отрыва сам.
        if (!p.isSprinting()) ClientState.pendingLeapUntil = ClientState.ticks + 10;
        PacketDistributor.sendToServer(new LeapRequestC2S());
    }

    /** Есть ли перед игроком стоящий в позе, через которого можно прыгнуть (те же правила, что на сервере). */
    public static boolean hasTarget(Minecraft mc) {
        LocalPlayer me = mc.player;
        if (me == null || mc.level == null) return false;
        Vec3 look = me.getLookAngle();
        Vec3 dir = new Vec3(look.x, 0, look.z);
        if (dir.lengthSqr() < 1.0E-4) return false;
        dir = dir.normalize();
        double min = LeapConfig.reachMinSafe();
        // С разбегом (спринт) не из позы действует отдельная, обычно большая дальность.
        boolean running = me.isSprinting() && !ClientState.poseOf(me.getId()).active();
        double max = LeapConfig.reachMaxFor(running);
        for (AbstractClientPlayer o : mc.level.players()) {
            if (o == me || !ClientState.poseOf(o.getId()).active()) continue;
            double rx = o.getX() - me.getX();
            double rz = o.getZ() - me.getZ();
            double along = rx * dir.x + rz * dir.z;
            double lateral = Math.abs(rx * dir.z - rz * dir.x);
            if (along >= min && along <= max && lateral <= LeapRules.LATERAL_LIMIT
                    && Math.abs(o.getY() - me.getY()) <= LeapRules.VERTICAL_LIMIT) {
                return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------ тики

    @SubscribeEvent
    public void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        ClientState.ticks++;
        ClientState.ANIMS.values().removeIf(a -> ClientState.ticks - a.startTick() > a.durationTicks() + 2);
        ClientState.CHANGES.values().removeIf(c -> ClientState.ticks - c.tick() > 12);
        QteController.tick();
        Replay.tick();

        // Нажатия уже обработаны в onKey: здесь только выкидываем накопленные «клики», чтобы не копились.
        while (Keys.POSE.consumeClick()) {
            // пусто
        }
        while (Keys.LEAP.consumeClick()) {
            // пусто
        }
        while (Keys.QTE.consumeClick()) {
            // пусто
        }
        while (Keys.REPLAY.consumeClick()) {
            // пусто
        }
        if (ClientState.session != null) {
            while (mc.options.keyJump.consumeClick()) {
                // пусто
            }
        }
    }

    @SubscribeEvent
    public void onRenderFrame(RenderFrameEvent.Pre event) {
        Replay.frame();
        FocusFx.frame();
    }

    // ------------------------------------------------------------------ движение

    @SubscribeEvent
    public void onMovementInput(MovementInputUpdateEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || event.getEntity() != mc.player) return;
        Input in = event.getInput();

        ClientState.Anim anim = ClientState.ANIMS.get(mc.player.getId());
        boolean falling = anim != null && anim.kind() == 4 && ClientState.ticks - anim.startTick() < anim.durationTicks();
        boolean frozen = ClientState.session != null
                || ClientState.ticks < ClientState.pendingLeapUntil
                || ClientState.poseOf(mc.player.getId()).active()
                || falling
                || Replay.playing();
        if (frozen) {
            in.forwardImpulse = 0f;
            in.leftImpulse = 0f;
            in.up = in.down = in.left = in.right = false;
            in.jumping = false;
            return;
        }
        // Если клавиша чехарды зажата рядом со стоящим в позе, обычный прыжок не нужен.
        if (in.jumping && Keys.LEAP.isDown() && hasTarget(mc)) {
            in.jumping = false;
        }
    }

    @SubscribeEvent
    public void onPlayerTickPre(PlayerTickEvent.Pre event) {
        if (!(event.getEntity() instanceof LocalPlayer lp)) return;
        QteController.steerPlayer(lp);
        // В позе стоим как вкопанные: толчки от других игроков не должны сбивать позу.
        if (ClientState.session == null && ClientState.poseOf(lp.getId()).active()) {
            Vec3 d = lp.getDeltaMovement();
            lp.setDeltaMovement(0.0, d.y, 0.0);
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
        // Реплей: настоящих участников не рисуем, вместо них играют призраки со своим видом позы.
        if (Replay.hides(pl.getId())) {
            renderPushed = false;
            event.setCanceled(true);
            return;
        }
        PoseAnim.View v = Replay.isGhost(pl.getId()) ? Replay.viewOf(pl.getId()) : PoseAnim.of(pl.getId(), partial);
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
        if (v.lift() != 0f) ps.translate(0f, v.lift(), 0f);
        ps.translate(0f, v.pivot(), 0f);
        ps.mulPose(Axis.XP.rotationDegrees(-v.tilt()));
        if (v.roll() != 0f) ps.mulPose(Axis.ZP.rotationDegrees(v.roll()));
        ps.translate(0f, -v.pivot(), 0f);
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
        Replay.reset();
        FocusFx.reset();
        ClientState.reset();
    }
}
