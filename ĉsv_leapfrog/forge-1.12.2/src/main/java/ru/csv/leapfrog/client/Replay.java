package ru.csv.leapfrog.client;

import com.mojang.authlib.GameProfile;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.AbstractClientPlayer;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.entity.item.EntityArmorStand;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.fml.common.FMLLog;
import ru.csv.leapfrog.config.ClientConfig;
import ru.csv.leapfrog.core.ReplayMath;
import ru.csv.leapfrog.net.Messages.LeapBeginS2C;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Инстант-реплей чехарды (и с разбегом, и без).
 *
 * <p>Запись: каждый клиентский тик, пока идёт заход (и ещё ~1.4 с после), сохраняем положение, повороты и вид позы
 * прыгающего и всех, кто в позе или анимации рядом. Время кадров в игровых тиках, поэтому слоу-мо разбега
 * не растягивает реплей.
 *
 * <p>Показ: настоящие участники скрываются, вместо них играют «призраки» ({@link GhostPlayer}), а камеру ведёт
 * невидимая сущность-оператор, которая облетает прыгающего. Всё это только на клиенте, сервер ничего не знает.
 * Если что-то пошло не так, камера и сущности возвращаются на место.
 */
public final class Replay {
    /** Большие id, чтобы не пересечься с id сущностей сервера. */
    private static final int GHOST_ID_BASE = 0x7E000000;
    private static final double VIEW_RANGE_SQR = 64.0 * 64.0;

    private Replay() {
    }

    private static final class Snap {
        final double x, y, z;
        final float body, head, pitch;
        final PoseAnim.View view;

        Snap(double x, double y, double z, float body, float head, float pitch, PoseAnim.View view) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.body = body;
            this.head = head;
            this.pitch = pitch;
            this.view = view;
        }
    }

    private static final class Frame {
        final double tick;
        final int[] ids;
        final Snap[] snaps;

        Frame(double tick, int[] ids, Snap[] snaps) {
            this.tick = tick;
            this.ids = ids;
            this.snaps = snaps;
        }

        Snap find(int id) {
            for (int i = 0; i < ids.length; i++) if (ids[i] == id) return snaps[i];
            return null;
        }
    }

    private static final class Actor {
        final int id;
        final String name;
        final ResourceLocation skin;
        final String skinType;
        final byte layers;

        Actor(int id, String name, ResourceLocation skin, String skinType, byte layers) {
            this.id = id;
            this.name = name;
            this.skin = skin;
            this.skinType = skinType;
            this.layers = layers;
        }
    }

    private static final class Recording {
        final Frame[] frames;
        final double[] times;
        final double start, end;
        final boolean hasRun;
        final double dirYaw;
        final int leaperId;
        final Map<Integer, Actor> actors;

        Recording(Frame[] frames, double[] times, double start, double end, boolean hasRun, double dirYaw,
                  int leaperId, Map<Integer, Actor> actors) {
            this.frames = frames;
            this.times = times;
            this.start = start;
            this.end = end;
            this.hasRun = hasRun;
            this.dirYaw = dirYaw;
            this.leaperId = leaperId;
            this.actors = actors;
        }
    }

    // ------------------------------------------------------------------ запись

    private static boolean recording;
    private static final List<Frame> FRAMES = new ArrayList<Frame>();
    private static final Map<Integer, Actor> ACTORS = new HashMap<Integer, Actor>();
    private static final Set<Integer> TRACKED = new HashSet<Integer>();
    private static double sessionStartTick;
    private static double firstFlightTick;
    private static double endTick;
    private static boolean hasRun;
    private static double dirYaw;
    private static int leaperId;

    private static Recording last;
    private static double lastReadyAt = -100;

    /** Новый заход: старая запись, если она ещё дописывалась, закрывается, показ прерывается. */
    public static void onSessionBegin(LeapBeginS2C m) {
        Minecraft mc = Minecraft.getMinecraft();
        stopPlayback();
        if (recording) finish(false);
        if (mc.player == null) return;
        recording = true;
        FRAMES.clear();
        ACTORS.clear();
        TRACKED.clear();
        sessionStartTick = ClientState.ticks;
        firstFlightTick = -1;
        endTick = -1;
        hasRun = m.runLen > 0.05;
        dirYaw = ReplayMath.dirYaw(m.dirX, m.dirZ);
        leaperId = mc.player.getEntityId();
    }

    /** Первый отрыв от земли: от него считается начало реплея без разбега. */
    public static void onFlight() {
        if (recording && firstFlightTick < 0) firstFlightTick = ClientState.ticks;
    }

    /** Заход закончился (любой причиной): запись допишется ещё несколько тиков, чтобы было видно итог. */
    public static void onEnd() {
        if (recording && endTick < 0) endTick = ClientState.ticks;
    }

    /** Заход оборван локально (зависший, выход с сервера): запись не сохраняем. */
    public static void cancelRecording() {
        recording = false;
        FRAMES.clear();
    }

    /** Каждый клиентский тик (после увеличения счётчика тиков). */
    public static void tick() {
        Minecraft mc = Minecraft.getMinecraft();
        if (!recording) return;
        if (mc.player == null || mc.world == null) {
            cancelRecording();
            return;
        }
        if (FRAMES.size() < ReplayMath.MAX_FRAMES) capture(mc);
        boolean tailOver = endTick >= 0 && ClientState.ticks >= endTick + ReplayMath.TAIL_TICKS;
        if (tailOver) finish(true);
    }

    private static void capture(Minecraft mc) {
        AbstractClientPlayer me = mc.player;
        List<AbstractClientPlayer> list = new ArrayList<AbstractClientPlayer>();
        list.add(me);
        TRACKED.add(me.getEntityId());
        for (EntityPlayer e : mc.world.playerEntities) {
            if (e == me || !(e instanceof AbstractClientPlayer) || e instanceof GhostPlayer) continue;
            AbstractClientPlayer o = (AbstractClientPlayer) e;
            int id = o.getEntityId();
            boolean relevant = ClientState.POSES.containsKey(id) || ClientState.ANIMS.containsKey(id);
            if (relevant && o.getDistanceSq(me) < VIEW_RANGE_SQR) TRACKED.add(id);
            if (TRACKED.contains(id)) list.add(o);
        }
        int n = list.size();
        int[] ids = new int[n];
        Snap[] snaps = new Snap[n];
        for (int i = 0; i < n; i++) {
            AbstractClientPlayer p = list.get(i);
            ids[i] = p.getEntityId();
            snaps[i] = new Snap(p.posX, p.posY, p.posZ, p.renderYawOffset, p.rotationYawHead, p.rotationPitch,
                    PoseAnim.of(ids[i], 0f));
            if (!ACTORS.containsKey(ids[i])) {
                ACTORS.put(ids[i], new Actor(ids[i], p.getGameProfile().getName(), p.getLocationSkin(),
                        p.getSkinType(), GhostPlayer.layersOf(p)));
            }
        }
        FRAMES.add(new Frame(ClientState.ticks, ids, snaps));
    }

    private static void finish(boolean allowAuto) {
        recording = false;
        boolean ok = firstFlightTick >= 0 && FRAMES.size() >= 4;
        if (ok) {
            Frame[] arr = FRAMES.toArray(new Frame[0]);
            double[] times = new double[arr.length];
            for (int i = 0; i < arr.length; i++) times[i] = arr[i].tick;
            double start = Math.max(times[0], ReplayMath.startTick(hasRun, sessionStartTick, firstFlightTick));
            double end = times[times.length - 1];
            if (end - start >= 4.0) {
                last = new Recording(arr, times, start, end, hasRun, dirYaw, leaperId,
                        new HashMap<Integer, Actor>(ACTORS));
                lastReadyAt = ClientState.nowSec();
            } else {
                ok = false;
            }
        }
        FRAMES.clear();
        ACTORS.clear();
        TRACKED.clear();
        if (ok && allowAuto && ClientConfig.replay.replayMode == ClientConfig.ReplayMode.AUTO) startPlayback();
    }

    // ------------------------------------------------------------------ показ

    private static boolean playing;
    private static Recording rec;
    private static double playStartSec;
    private static double side = 1.0;
    private static int replayCounter;
    private static int lastTickIdx;
    private static double progress;
    private static final Map<Integer, GhostPlayer> GHOSTS = new HashMap<Integer, GhostPlayer>();
    private static final Map<Integer, PoseAnim.View> VIEWS = new HashMap<Integer, PoseAnim.View>();
    private static Set<Integer> hidden = Collections.emptySet();
    private static EntityArmorStand operator;
    private static int savedCamera;
    private static boolean cameraSaved;

    public static boolean playing() {
        return playing;
    }

    public static boolean hasLast() {
        return last != null;
    }

    public static double lastReadyAt() {
        return lastReadyAt;
    }

    /** Прогресс показа 0..1 для полоски в интерфейсе. */
    public static double progress() {
        return progress;
    }

    /** Эта сущность — призрак реплея? */
    public static boolean isGhost(int entityId) {
        return playing && VIEWS.containsKey(entityId);
    }

    /** Вид позы призрака в текущем кадре. */
    public static PoseAnim.View viewOf(int entityId) {
        PoseAnim.View v = VIEWS.get(entityId);
        return v == null ? PoseAnim.View.NONE : v;
    }

    /** Настоящего игрока на время показа не рисуем: вместо него играет призрак. */
    public static boolean hides(int entityId) {
        return playing && hidden.contains(entityId);
    }

    /** Клавиша повтора: во время показа пропускает, в остальное время запускает последний реплей. */
    public static void trigger() {
        if (playing) {
            stopPlayback();
        } else if (last != null && ClientState.session == null
                && ClientConfig.replay.replayMode != ClientConfig.ReplayMode.OFF) {
            startPlayback();
        }
    }

    private static void startPlayback() {
        Minecraft mc = Minecraft.getMinecraft();
        if (last == null || playing || mc.world == null || mc.player == null || ClientState.session != null) return;
        try {
            rec = last;
            WorldClient level = mc.world;
            int k = 0;
            Set<Integer> hide = new HashSet<Integer>();
            for (Actor a : rec.actors.values()) {
                GhostPlayer g = new GhostPlayer(level, new GameProfile(UUID.randomUUID(), a.name), a.skin, a.skinType, a.layers);
                int gid = GHOST_ID_BASE + k++;
                level.addEntityToWorld(gid, g);
                GHOSTS.put(a.id, g);
                VIEWS.put(gid, PoseAnim.View.NONE);
                hide.add(a.id);
            }
            hidden = hide;
            EntityArmorStand m = new EntityArmorStand(level);
            m.setInvisible(true);
            m.setNoGravity(true);
            level.addEntityToWorld(GHOST_ID_BASE + 0x1000, m);
            operator = m;
            savedCamera = mc.gameSettings.thirdPersonView;
            cameraSaved = true;
            mc.gameSettings.thirdPersonView = 1;
            mc.setRenderViewEntity(operator);

            playing = true;
            playStartSec = ClientState.nowSec();
            side = (replayCounter++ % 2 == 0) ? 1.0 : -1.0;
            lastTickIdx = (int) Math.floor(rec.start);
            progress = 0.0;
            ClientState.cinemaBegan = playStartSec;
            ClientState.cinemaEnded = -100;
            frame();
        } catch (RuntimeException e) {
            FMLLog.log.error("Не удалось запустить реплей чехарды", e);
            stopPlayback();
        }
    }

    /** Каждый кадр отрисовки: двигаем призраков и камеру по записи. */
    public static void frame() {
        if (!playing) return;
        Minecraft mc = Minecraft.getMinecraft();
        try {
            if (mc.world == null || mc.player == null || rec == null) {
                stopPlayback();
                return;
            }
            double speed = ClientConfig.replay.replaySpeed;
            double elapsed = ClientState.nowSec() - playStartSec;
            double rt = rec.start + elapsed * 20.0 * speed;
            if (rt >= rec.end) {
                stopPlayback();
                return;
            }
            int i = ReplayMath.segment(rec.times, rec.times.length, rt);
            double f = ReplayMath.fraction(rec.times[i], rec.times[i + 1], rt);
            progress = Math.max(0.0, Math.min(1.0, (rt - rec.start) / Math.max(1.0, rec.end - rec.start)));

            boolean tickCrossed = false;
            int tickIdx = (int) Math.floor(rt);
            if (tickIdx > lastTickIdx) {
                tickCrossed = true;
                lastTickIdx = tickIdx;
            }

            Snap leaper = null;
            for (Actor a : rec.actors.values()) {
                GhostPlayer g = GHOSTS.get(a.id);
                if (g == null) continue;
                Snap s = sample(rec.frames[i], rec.frames[i + 1], f, a.id);
                if (s == null) continue;
                apply(g, s);
                g.ticksExisted = tickIdx;
                VIEWS.put(g.getEntityId(), s.view);
                if (tickCrossed) {
                    // Ноги ведём сами: скорость шага по смещению за тик записи, как делает ваниль.
                    Snap p0 = rec.frames[i].find(a.id);
                    Snap p1 = rec.frames[i + 1].find(a.id);
                    float sp = 0f;
                    if (p0 != null && p1 != null) {
                        sp = (float) Math.min(1.0, Math.hypot(p1.x - p0.x, p1.z - p0.z) * 4.0);
                    }
                    g.prevLimbSwingAmount = g.limbSwingAmount;
                    g.limbSwingAmount += (sp - g.limbSwingAmount) * 0.4f;
                    g.limbSwing += g.limbSwingAmount;
                }
                if (a.id == rec.leaperId) leaper = s;
            }

            if (leaper != null && operator != null) {
                ReplayMath.Cam c = ReplayMath.camera(rec.dirYaw, progress, side, rec.hasRun);
                double[] op = ReplayMath.operatorPos(leaper.x, leaper.y + 0.9, leaper.z, c);
                // Камера 3-го лица стоит от глаз сущности: опускаем оператора на высоту глаз.
                double oy = op[1] - operator.getEyeHeight();
                operator.setPosition(op[0], oy, op[2]);
                operator.prevPosX = operator.lastTickPosX = op[0];
                operator.prevPosY = operator.lastTickPosY = oy;
                operator.prevPosZ = operator.lastTickPosZ = op[2];
                operator.rotationYaw = operator.prevRotationYaw = (float) c.yaw();
                operator.rotationPitch = operator.prevRotationPitch = (float) c.pitch();
                operator.rotationYawHead = operator.prevRotationYawHead = (float) c.yaw();
                operator.renderYawOffset = operator.prevRenderYawOffset = (float) c.yaw();
            }
        } catch (RuntimeException e) {
            FMLLog.log.error("Ошибка в реплее чехарды, останавливаю", e);
            stopPlayback();
        }
    }

    private static Snap sample(Frame a, Frame b, double f, int id) {
        Snap x = a.find(id);
        Snap y = b.find(id);
        if (x == null) return y;
        if (y == null) return x;
        float t = (float) f;
        return new Snap(x.x + (y.x - x.x) * f, x.y + (y.y - x.y) * f, x.z + (y.z - x.z) * f,
                (float) ReplayMath.lerpAngle(x.body, y.body, f),
                (float) ReplayMath.lerpAngle(x.head, y.head, f),
                x.pitch + (y.pitch - x.pitch) * t, PoseAnim.lerp(x.view, y.view, t));
    }

    private static void apply(GhostPlayer g, Snap s) {
        g.setPosition(s.x, s.y, s.z);
        g.prevPosX = g.lastTickPosX = s.x;
        g.prevPosY = g.lastTickPosY = s.y;
        g.prevPosZ = g.lastTickPosZ = s.z;
        g.rotationYaw = g.prevRotationYaw = s.head;
        g.rotationPitch = g.prevRotationPitch = s.pitch;
        g.renderYawOffset = g.prevRenderYawOffset = s.body;
        g.rotationYawHead = g.prevRotationYawHead = s.head;
    }

    /** Остановить показ и вернуть всё как было. Безопасно вызывать в любой момент. */
    public static void stopPlayback() {
        if (!playing && GHOSTS.isEmpty() && operator == null) return;
        Minecraft mc = Minecraft.getMinecraft();
        try {
            if (mc.world != null) {
                for (GhostPlayer g : GHOSTS.values()) mc.world.removeEntityFromWorld(g.getEntityId());
                if (operator != null) mc.world.removeEntityFromWorld(operator.getEntityId());
            }
            if (mc.player != null) mc.setRenderViewEntity(mc.player);
            if (cameraSaved) mc.gameSettings.thirdPersonView = savedCamera;
        } catch (RuntimeException e) {
            FMLLog.log.error("Не удалось полностью убрать реплей", e);
        }
        GHOSTS.clear();
        VIEWS.clear();
        hidden = Collections.emptySet();
        operator = null;
        cameraSaved = false;
        rec = null;
        if (playing) ClientState.cinemaEnded = ClientState.nowSec();
        playing = false;
        progress = 0.0;
    }

    /** Выход с сервера или смена мира: всё забываем, мир уже мог исчезнуть. */
    public static void reset() {
        stopPlayback();
        recording = false;
        FRAMES.clear();
        ACTORS.clear();
        TRACKED.clear();
        last = null;
        lastReadyAt = -100;
    }
}
