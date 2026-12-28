package ru.csv.leapfrog.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraftforge.client.event.EntityViewRenderEvent;
import net.minecraftforge.client.event.InputUpdateEvent;
import net.minecraftforge.client.event.MouseEvent;
import net.minecraftforge.client.event.RenderPlayerEvent;
import net.minecraftforge.fml.client.event.ConfigChangedEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.InputEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import net.minecraftforge.fml.common.network.FMLNetworkEvent;
import net.minecraftforge.common.config.ConfigManager;
import org.lwjgl.input.Keyboard;
import ru.csv.leapfrog.CsvLeapfrog;
import ru.csv.leapfrog.config.ClientConfig;
import ru.csv.leapfrog.config.LeapConfig;
import ru.csv.leapfrog.core.LeapRules;
import ru.csv.leapfrog.core.PoseType;
import ru.csv.leapfrog.net.Messages.LeapRequestC2S;
import ru.csv.leapfrog.net.Messages.PoseRequestC2S;
import ru.csv.leapfrog.net.Net;

import java.util.Iterator;

/** Клиентские события игровой шины: ввод, тики, камера, отрисовка поз. */
public final class ClientEvents {
    private static final int REQUEST_COOLDOWN_TICKS = 15;

    private static boolean renderPushed;

    // ------------------------------------------------------------------ клавиши

    /**
     * Нажатия ловим «сырыми» (код клавиши из очереди LWJGL): в фокусе клиентские тики идут в разы реже,
     * и опрос в тике испортил бы тайминг QTE.
     */
    @SubscribeEvent
    public void onKey(InputEvent.KeyInputEvent event) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.player == null || mc.world == null || mc.currentScreen != null) return;
        if (!Keyboard.getEventKeyState() || Keyboard.isRepeatEvent()) return;
        int key = Keyboard.getEventKey();

        if (Keys.is(Keys.REPLAY, key)) {
            Replay.trigger();
            return;
        }
        if (Replay.playing()) return; // во время показа реплея остальные клавиши мода молчат
        if (Keys.is(Keys.POSE, key)) {
            if (ClientState.session == null) togglePose(mc);
            return;
        }
        // Отдельные назначения: «перепрыгнуть» и «нажатие в QTE». По умолчанию обе — пробел.
        if (ClientState.session != null) {
            if (Keys.is(Keys.QTE, key)) QteController.onPress();
            return;
        }
        if (Keys.is(Keys.LEAP, key)) requestLeap(mc);
    }

    /** Во время QTE левая кнопка мыши тоже «нажать», а не бить и не ломать блоки; в реплее мышь молчит. */
    @SubscribeEvent
    public void onMouse(MouseEvent event) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.currentScreen != null || mc.player == null || event.getButton() < 0) return;
        if (ClientState.session == null && !Replay.playing()) return;
        // Отпускание кнопки пропускаем, чтобы состояние кнопок не «залипло»; нажатия поглощаем.
        if (!event.isButtonstate()) return;
        if (ClientState.session != null && ClientConfig.controls.qteMouse && event.getButton() == 0) {
            QteController.onPress();
        }
        event.setCanceled(true);
    }

    public static PoseType defaultPose() {
        return ClientConfig.pose.defaultPose == ClientConfig.DefaultPose.V ? PoseType.V : PoseType.O;
    }

    /**
     * G — поза по умолчанию (настройка defaultPose), Ctrl+G — вторая поза. Та же комбинация для своей позы её снимает.
     * Shift тут ни при чём: это обычное приседание, и в позе оно даёт новые силуэты.
     */
    private static void togglePose(Minecraft mc) {
        PoseType mine = ClientState.poseOf(mc.player.getEntityId());
        PoseType def = defaultPose();
        PoseType want = net.minecraft.client.gui.GuiScreen.isCtrlKeyDown() ? def.next() : def;
        Net.sendToServer(new PoseRequestC2S(mine == want ? PoseType.NONE.id : want.id));
    }

    private static void requestLeap(Minecraft mc) {
        EntityPlayerSP p = mc.player;
        if (ClientState.ticks - ClientState.lastLeapRequestTick < REQUEST_COOLDOWN_TICKS) return;
        if (!hasTarget(mc)) {
            // Если клавиша чехарды совпадает с пробелом, «никого впереди» при каждом обычном прыжке — это спам.
            if (Keys.LEAP.getKeyCode() != mc.gameSettings.keyBindJump.getKeyCode()) {
                p.sendStatusMessage(new TextComponentTranslation("message.csv_leapfrog.no_target"), true);
            }
            return;
        }
        ClientState.lastLeapRequestTick = ClientState.ticks;
        // При разбеге не тормозим: сервер запомнит спринт, а клиент добежит до точки отрыва сам.
        if (!p.isSprinting()) ClientState.pendingLeapUntil = ClientState.ticks + 10;
        // Обычный прыжок при этом не нужен ни разу: настоящий прыжок сделает сам мод в точке отрыва.
        ClientState.noJumpUntil = ClientState.ticks + 10;
        Net.sendToServer(new LeapRequestC2S());
    }

    /** Есть ли перед игроком стоящий в позе, через которого можно прыгнуть (те же правила, что на сервере). */
    public static boolean hasTarget(Minecraft mc) {
        EntityPlayerSP me = mc.player;
        if (me == null || mc.world == null) return false;
        Vec3d look = me.getLookVec();
        Vec3d dir = new Vec3d(look.x, 0, look.z);
        if (dir.lengthSquared() < 1.0E-4) return false;
        dir = dir.normalize();
        double min = LeapConfig.reachMinSafe();
        // С разбегом (спринт) не из позы действует отдельная, обычно большая дальность.
        boolean running = me.isSprinting() && !ClientState.poseOf(me.getEntityId()).active();
        double max = LeapConfig.reachMaxFor(running);
        for (EntityPlayer o : mc.world.playerEntities) {
            if (o == me || !ClientState.poseOf(o.getEntityId()).active() || Replay.isGhost(o.getEntityId())) continue;
            double rx = o.posX - me.posX;
            double rz = o.posZ - me.posZ;
            double along = rx * dir.x + rz * dir.z;
            double lateral = Math.abs(rx * dir.z - rz * dir.x);
            if (along >= min && along <= max && lateral <= LeapRules.LATERAL_LIMIT
                    && Math.abs(o.posY - me.posY) <= LeapRules.VERTICAL_LIMIT) {
                return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------ тики

    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.player == null || mc.world == null) return;
        ClientState.ticks++;
        Iterator<ClientState.Anim> ai = ClientState.ANIMS.values().iterator();
        while (ai.hasNext()) {
            ClientState.Anim a = ai.next();
            if (ClientState.ticks - a.startTick > a.durationTicks + 2) ai.remove();
        }
        Iterator<ClientState.PoseChange> ci = ClientState.CHANGES.values().iterator();
        while (ci.hasNext()) {
            if (ClientState.ticks - ci.next().tick > 12) ci.remove();
        }
        QteController.tick();
        Replay.tick();

        // Нажатия уже обработаны в onKey: здесь только выкидываем накопленные «клики», чтобы не копились.
        while (Keys.POSE.isPressed()) {
            // пусто
        }
        while (Keys.LEAP.isPressed()) {
            // пусто
        }
        while (Keys.QTE.isPressed()) {
            // пусто
        }
        while (Keys.REPLAY.isPressed()) {
            // пусто
        }
        if (ClientState.session != null) {
            while (mc.gameSettings.keyBindJump.isPressed()) {
                // пусто
            }
        }
    }

    @SubscribeEvent
    public void onRenderTick(TickEvent.RenderTickEvent event) {
        if (event.phase != TickEvent.Phase.START) return;
        Replay.frame();
        FocusFx.frame();
    }

    // ------------------------------------------------------------------ движение

    @SubscribeEvent
    public void onMovementInput(InputUpdateEvent event) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.player == null || event.getEntityPlayer() != mc.player) return;
        net.minecraft.util.MovementInput in = event.getMovementInput();

        ClientState.Anim anim = ClientState.ANIMS.get(mc.player.getEntityId());
        boolean falling = anim != null && anim.kind == 4 && ClientState.ticks - anim.startTick < anim.durationTicks;
        boolean frozen = ClientState.session != null
                || ClientState.ticks < ClientState.pendingLeapUntil
                || ClientState.poseOf(mc.player.getEntityId()).active()
                || falling
                || Replay.playing();
        if (frozen) {
            in.moveForward = 0f;
            in.moveStrafe = 0f;
            in.forwardKeyDown = in.backKeyDown = in.leftKeyDown = in.rightKeyDown = false;
            in.jump = false;
            return;
        }
        // Если клавиша чехарды зажата рядом со стоящим в позе, обычный прыжок не нужен.
        // Если на пробел повешены и прыжок, и чехарда, Forge отмечает нажатой только одну из двух привязок,
        // поэтому клавишу чехарды проверяем «сырым» кодом, а не через KeyBinding.isKeyDown().
        if (in.jump && (ClientState.ticks < ClientState.noJumpUntil
                || (Keyboard.isKeyDown(Keys.LEAP.getKeyCode()) && hasTarget(mc)))) {
            in.jump = false;
        }
    }

    @SubscribeEvent
    public void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.START || !event.side.isClient()) return;
        if (!(event.player instanceof EntityPlayerSP)) return;
        EntityPlayerSP lp = (EntityPlayerSP) event.player;
        QteController.steerPlayer(lp);
        // В позе стоим как вкопанные: толчки от других игроков не должны сбивать позу.
        if (ClientState.session == null && ClientState.poseOf(lp.getEntityId()).active()) {
            lp.motionX = 0.0;
            lp.motionZ = 0.0;
        }
    }

    // ------------------------------------------------------------------ камера

    @SubscribeEvent
    public void onCameraAngles(EntityViewRenderEvent.CameraSetup event) {
        CameraFx.Angles a = CameraFx.angles();
        if (a == CameraFx.Angles.ZERO) return;
        event.setYaw(event.getYaw() + a.yaw);
        event.setPitch(event.getPitch() + a.pitch);
        event.setRoll(event.getRoll() + a.roll);
    }

    @SubscribeEvent
    public void onFov(EntityViewRenderEvent.FOVModifier event) {
        double d = CameraFx.fovDelta();
        if (d != 0.0) event.setFOV(MathHelper.clamp(event.getFOV() + (float) d, 30f, 110f));
    }

    // ------------------------------------------------------------------ поза модели

    @SubscribeEvent
    public void onRenderPlayerPre(RenderPlayerEvent.Pre event) {
        EntityPlayer pl = event.getEntityPlayer();
        float partial = event.getPartialRenderTick();
        int id = pl.getEntityId();
        // Реплей: настоящих участников не рисуем, вместо них играют призраки со своим видом позы.
        if (Replay.hides(id)) {
            renderPushed = false;
            event.setCanceled(true);
            return;
        }
        PoseAnim.View v = Replay.isGhost(id) ? Replay.viewOf(id) : PoseAnim.of(id, partial);
        if (v.active) {
            // Руки и ноги модели ставят угол позы сами перед отрисовкой (один раз подменяем их в модели).
            PoseRenderer.prepare(event.getRenderer().getMainModel());
        }
        if (!v.active) {
            renderPushed = false;
            return;
        }
        PoseAnim.current = v;
        PoseAnim.currentId = id;

        // Голова: ваниль ставит её угол по pitch сущности. На время отрисовки подменяем pitch, чтобы голова смотрела
        // туда же, куда игрок, несмотря на наклон корпуса (в V опущена к груди). Вернём в Post и в конце кадра.
        restorePitch();
        float curPitch = pl.prevRotationPitch + (pl.rotationPitch - pl.prevRotationPitch) * partial;
        float headPitch = v.headLock
                ? (float) Math.toDegrees(v.headBias)
                : MathHelper.clamp(curPitch - MathHelper.wrapDegrees(v.tilt), -71.6f, 57.3f);
        pitchOwner = pl;
        savedPitch = pl.rotationPitch;
        savedPrevPitch = pl.prevRotationPitch;
        pl.rotationPitch = headPitch;
        pl.prevRotationPitch = headPitch;

        GlStateManager.pushMatrix();
        renderPushed = true;
        // Событие приходит до того, как ванильный рендер перенёс матрицу к игроку: переносим сами,
        // наклоняем в системе координат корпуса (после поворота на 180 − yaw) и возвращаем обратно.
        double x = event.getX(), y = event.getY(), z = event.getZ();
        float yaw = pl.prevRenderYawOffset + MathHelper.wrapDegrees(pl.renderYawOffset - pl.prevRenderYawOffset) * partial;
        GlStateManager.translate(x, y, z);
        GlStateManager.rotate(180f - yaw, 0f, 1f, 0f);
        if (v.lift != 0f) GlStateManager.translate(0f, v.lift, 0f);
        GlStateManager.translate(0f, v.pivot, 0f);
        GlStateManager.rotate(-v.tilt, 1f, 0f, 0f);
        if (v.roll != 0f) GlStateManager.rotate(v.roll, 0f, 0f, 1f);
        GlStateManager.translate(0f, -v.pivot, 0f);
        GlStateManager.rotate(-(180f - yaw), 0f, 1f, 0f);
        GlStateManager.translate(-x, -y, -z);
    }

    private static EntityPlayer pitchOwner;
    private static float savedPitch, savedPrevPitch;

    private static void restorePitch() {
        if (pitchOwner != null) {
            pitchOwner.rotationPitch = savedPitch;
            pitchOwner.prevRotationPitch = savedPrevPitch;
            pitchOwner = null;
        }
    }

    /** Страховка: если рисование игрока прервал другой мод, pitch всё равно возвращается к концу кадра. */
    @SubscribeEvent
    public void onRenderTickEnd(TickEvent.RenderTickEvent event) {
        if (event.phase == TickEvent.Phase.END) {
            restorePitch();
            PoseAnim.currentId = -1;
            PoseAnim.current = PoseAnim.View.NONE;
        }
    }

    @SubscribeEvent
    public void onRenderPlayerPost(RenderPlayerEvent.Post event) {
        restorePitch();
        PoseAnim.currentId = -1;
        PoseAnim.current = PoseAnim.View.NONE;
        if (renderPushed) {
            GlStateManager.popMatrix();
            renderPushed = false;
        }
    }

    // ------------------------------------------------------------------ сброс и настройки

    @SubscribeEvent
    public void onDisconnect(FMLNetworkEvent.ClientDisconnectionFromServerEvent event) {
        // Событие приходит из сетевого потока: работу с клиентским состоянием отдаём главному потоку.
        Minecraft.getMinecraft().addScheduledTask(new Runnable() {
            public void run() {
                resetAll();
            }
        });
        LeapConfig.clearSync();
    }

    /** Новый мир/игрок (вход на сервер, респавн после смерти, смена измерения): никаких остатков прошлого захода. */
    @SubscribeEvent
    public void onJoinWorld(net.minecraftforge.event.entity.EntityJoinWorldEvent event) {
        if (!event.getWorld().isRemote) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (event.getEntity() != mc.player && !(event.getEntity() instanceof EntityPlayerSP)) return;
        resetAll();
    }

    @SubscribeEvent
    public void onConnect(FMLNetworkEvent.ClientConnectedToServerEvent event) {
        Minecraft.getMinecraft().addScheduledTask(new Runnable() {
            public void run() {
                resetAll();
            }
        });
    }

    private static void resetAll() {
        try {
            QteController.abortLocal();
            Replay.reset();
            FocusFx.reset();
            ClientState.reset();
        } catch (Throwable t) {
            ClientState.session = null;
        }
    }

    @SubscribeEvent
    public void onConfigChanged(ConfigChangedEvent.OnConfigChangedEvent event) {
        if (CsvLeapfrog.MOD_ID.equals(event.getModID())) {
            ConfigManager.sync(CsvLeapfrog.MOD_ID, net.minecraftforge.common.config.Config.Type.INSTANCE);
        }
    }
}
