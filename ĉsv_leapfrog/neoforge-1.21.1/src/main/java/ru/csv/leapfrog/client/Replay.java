package ru.csv.leapfrog.client;

import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Marker;
import org.slf4j.Logger;
import ru.csv.leapfrog.config.ClientConfig;
import ru.csv.leapfrog.core.ReplayMath;
import ru.csv.leapfrog.net.Payloads.LeapBeginS2C;

import java.util.ArrayList;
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
    private static final Logger LOGGER = LogUtils.getLogger();
    /** Большие id, чтобы не пересечься с id сущностей сервера. */
    private static final int GHOST_ID_BASE = 0x7E000000;
    private static final double VIEW_RANGE_SQR = 64.0 * 64.0;

    private Replay() {
    }

    private record Snap(double x, double y, double z, float body, float head, float pitch, PoseAnim.View view) {
    }

    private record Frame(double tick, int[] ids, Snap[] snaps) {
        Snap find(int id) {
            for (int i = 0; i < ids.length; i++) if (ids[i] == id) return snaps[i];
            return null;
        }
    }

    private record Actor(int id, String name, PlayerSkin skin, byte layers) {
    }

    private record Recording(Frame[] frames, double[] times, double start, double end, boolean hasRun,
                             double dirYaw, int leaperId, Map<Integer, Actor> actors) {
    }

    // ------------------------------------------------------------------ запись

    private static boolean recording;
    private static final List<Frame> FRAMES = new ArrayList<>();
    private static final Map<Integer, Actor> ACTORS = new HashMap<>();
    private static final Set<Integer> TRACKED = new HashSet<>();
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
        Minecraft mc = Minecraft.getInstance();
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
        hasRun = m.runLen() > 0.05;
        dirYaw = ReplayMath.dirYaw(m.dirX(), m.dirZ());
        leaperId = mc.player.getId();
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
        Minecraft mc = Minecraft.getInstance();
        if (!recording) return;
        if (mc.player == null || mc.level == null) {
            cancelRecording();
            return;
        }
        if (FRAMES.size() < ReplayMath.MAX_FRAMES) capture(mc);
        boolean tailOver = endTick >= 0 && ClientState.ticks >= endTick + ReplayMath.TAIL_TICKS;
        if (tailOver) finish(true);
    }

    private static void capture(Minecraft mc) {
        AbstractClientPlayer me = mc.player;
        List<AbstractClientPlayer> list = new ArrayList<>();
        list.add(me);
        TRACKED.add(me.getId());
        for (AbstractClientPlayer o : mc.level.players()) {
            if (o == me) continue;
            int id = o.getId();
            boolean relevant = ClientState.POSES.containsKey(id) || ClientState.ANIMS.containsKey(id);
            if (relevant && o.distanceToSqr(me) < VIEW_RANGE_SQR) TRACKED.add(id);
            if (TRACKED.contains(id)) list.add(o);
        }
        int n = list.size();
        int[] ids = new int[n];
        Snap[] snaps = new Snap[n];
        for (int i = 0; i < n; i++) {
            AbstractClientPlayer p = list.get(i);
            ids[i] = p.getId();
            snaps[i] = new Snap(p.getX(), p.getY(), p.getZ(), p.yBodyRot, p.getYHeadRot(), p.getXRot(),
                    PoseAnim.of(p.getId(), 0f));
            if (!ACTORS.containsKey(ids[i])) {
                ACTORS.put(ids[i], new Actor(ids[i], p.getGameProfile().getName(), p.getSkin(), GhostPlayer.layersOf(p)));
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
            for (int i = 0; i < arr.length; i++) times[i] = arr[i].tick();
            double start = Math.max(times[0], ReplayMath.startTick(hasRun, sessionStartTick, firstFlightTick));
            double end = times[times.length - 1];
            if (end - start >= 4.0) {
                last = new Recording(arr, times, start, end, hasRun, dirYaw, leaperId, new HashMap<>(ACTORS));
                lastReadyAt = ClientState.nowSec();
            } else {
                ok = false;
            }
        }
        FRAMES.clear();
        ACTORS.clear();
        TRACKED.clear();
        if (ok && allowAuto && ClientConfig.REPLAY_MODE.get() == ClientConfig.ReplayMode.AUTO) startPlayback();
    }

    // ------------------------------------------------------------------ показ

    private static boolean playing;
    private static Recording rec;
    private static double playStartSec;
    private static double side = 1.0;
    private static int replayCounter;
    private static int lastTickIdx;
    private static double progress;
    private static final Map<Integer, GhostPlayer> GHOSTS = new HashMap<>();
    private static final Map<Integer, PoseAnim.View> VIEWS = new HashMap<>();
    private static Set<Integer> hidden = Set.of();
    private static Marker operator;
    private static CameraType savedCamera;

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
                && ClientConfig.REPLAY_MODE.get() != ClientConfig.ReplayMode.OFF) {
            startPlayback();
        }
    }

    private static void startPlayback() {
        Minecraft mc = Minecraft.getInstance();
        if (last == null || playing || mc.level == null || mc.player == null || ClientState.session != null) return;
        try {
            rec = last;
            ClientLevel level = mc.level;
            int k = 0;
            Set<Integer> hide = new HashSet<>();
            for (Actor a : rec.actors().values()) {
                GhostPlayer g = new GhostPlayer(level, new GameProfile(UUID.randomUUID(), a.name()), a.skin(), a.layers());
                int gid = GHOST_ID_BASE + k++;
                g.setId(gid);
                level.addEntity(g);
                GHOSTS.put(a.id(), g);
                VIEWS.put(gid, PoseAnim.View.NONE);
                hide.add(a.id());
            }
            hidden = hide;
            Marker m = EntityType.MARKER.create(level);
            if (m == null) throw new IllegalStateException("не удалось создать камеру-оператора");
            operator = m;
            savedCamera = mc.options.getCameraType();
            mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
            mc.setCameraEntity(operator);

            playing = true;
            playStartSec = ClientState.nowSec();
            side = (replayCounter++ % 2 == 0) ? 1.0 : -1.0;
            lastTickIdx = (int) Math.floor(rec.start());
            progress = 0.0;
            ClientState.cinemaBegan = playStartSec;
            ClientState.cinemaEnded = -100;
            frame();
        } catch (RuntimeException e) {
            LOGGER.error("Не удалось запустить реплей чехарды", e);
            stopPlayback();
        }
    }

    /** Каждый кадр отрисовки: двигаем призраков и камеру по записи. */
    public static void frame() {
        if (!playing) return;
        Minecraft mc = Minecraft.getInstance();
        try {
            if (mc.level == null || mc.player == null || rec == null) {
                stopPlayback();
                return;
            }
            double speed = ClientConfig.REPLAY_SPEED.get();
            double elapsed = ClientState.nowSec() - playStartSec;
            double rt = rec.start() + elapsed * 20.0 * speed;
            if (rt >= rec.end()) {
                stopPlayback();
                return;
            }
            int i = ReplayMath.segment(rec.times(), rec.times().length, rt);
            double f = ReplayMath.fraction(rec.times()[i], rec.times()[i + 1], rt);
            progress = Mth.clamp((rt - rec.start()) / Math.max(1.0, rec.end() - rec.start()), 0.0, 1.0);

            boolean tickCrossed = false;
            int tickIdx = (int) Math.floor(rt);
            if (tickIdx > lastTickIdx) {
                tickCrossed = true;
                lastTickIdx = tickIdx;
            }

            Snap leaper = null;
            for (Actor a : rec.actors().values()) {
                GhostPlayer g = GHOSTS.get(a.id());
                if (g == null) continue;
                Snap s = sample(rec.frames()[i], rec.frames()[i + 1], f, a.id());
                if (s == null) continue;
                apply(g, s);
                g.tickCount = tickIdx;
                VIEWS.put(g.getId(), s.view());
                if (tickCrossed) {
                    // Ноги ведём сами: скорость шага по смещению за тик записи, как делает ваниль.
                    Snap p0 = rec.frames()[i].find(a.id());
                    Snap p1 = rec.frames()[i + 1].find(a.id());
                    float sp = 0f;
                    if (p0 != null && p1 != null) {
                        sp = (float) Math.min(1.0, Math.hypot(p1.x() - p0.x(), p1.z() - p0.z()) * 4.0);
                    }
                    g.walkAnimation.update(sp, 0.4F);
                }
                if (a.id() == rec.leaperId()) leaper = s;
            }

            if (leaper != null && operator != null) {
                ReplayMath.Cam c = ReplayMath.camera(rec.dirYaw(), progress, side, rec.hasRun());
                double[] op = ReplayMath.operatorPos(leaper.x(), leaper.y() + 0.9, leaper.z(), c);
                operator.setPos(op[0], op[1], op[2]);
                operator.xo = operator.xOld = op[0];
                operator.yo = operator.yOld = op[1];
                operator.zo = operator.zOld = op[2];
                operator.setYRot((float) c.yaw());
                operator.setXRot((float) c.pitch());
                operator.yRotO = (float) c.yaw();
                operator.xRotO = (float) c.pitch();
            }
        } catch (RuntimeException e) {
            LOGGER.error("Ошибка в реплее чехарды, останавливаю", e);
            stopPlayback();
        }
    }

    private static Snap sample(Frame a, Frame b, double f, int id) {
        Snap x = a.find(id);
        Snap y = b.find(id);
        if (x == null) return y;
        if (y == null) return x;
        float t = (float) f;
        return new Snap(Mth.lerp(f, x.x(), y.x()), Mth.lerp(f, x.y(), y.y()), Mth.lerp(f, x.z(), y.z()),
                (float) ReplayMath.lerpAngle(x.body(), y.body(), f),
                (float) ReplayMath.lerpAngle(x.head(), y.head(), f),
                Mth.lerp(t, x.pitch(), y.pitch()), PoseAnim.lerp(x.view(), y.view(), t));
    }

    private static void apply(GhostPlayer g, Snap s) {
        g.setPos(s.x(), s.y(), s.z());
        g.xo = g.xOld = s.x();
        g.yo = g.yOld = s.y();
        g.zo = g.zOld = s.z();
        g.setYRot(s.head());
        g.yRotO = s.head();
        g.setXRot(s.pitch());
        g.xRotO = s.pitch();
        g.yBodyRot = g.yBodyRotO = s.body();
        g.yHeadRot = g.yHeadRotO = s.head();
    }

    /** Остановить показ и вернуть всё как было. Безопасно вызывать в любой момент. */
    public static void stopPlayback() {
        if (!playing && GHOSTS.isEmpty() && operator == null) return;
        Minecraft mc = Minecraft.getInstance();
        try {
            if (mc.level != null) {
                for (GhostPlayer g : GHOSTS.values()) mc.level.removeEntity(g.getId(), Entity.RemovalReason.DISCARDED);
            }
            if (mc.player != null) mc.setCameraEntity(mc.player);
            if (savedCamera != null) mc.options.setCameraType(savedCamera);
        } catch (RuntimeException e) {
            LOGGER.error("Не удалось полностью убрать реплей", e);
        }
        GHOSTS.clear();
        VIEWS.clear();
        hidden = Set.of();
        operator = null;
        savedCamera = null;
        rec = null;
        if (playing) ClientState.cinemaEnded = ClientState.nowSec();
        playing = false;
        progress = 0.0;
    }

    /** Выход с сервера или смена мира: всё забываем, уровень уже мог исчезнуть. */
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
