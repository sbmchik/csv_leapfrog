package ru.csv.leapfrog.net;

import io.netty.buffer.ByteBuf;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;

/** Все сетевые пакеты мода (данные без логики). Поля публичные, кодирование ручное: так же, как в версии 1.21.1. */
public final class Messages {
    private Messages() {
    }

    /** Клиент просит сменить позу: poseId = PoseType.id (0 - встать обратно). */
    public static final class PoseRequestC2S implements IMessage {
        public int poseId;

        public PoseRequestC2S() {
        }

        public PoseRequestC2S(int poseId) {
            this.poseId = poseId;
        }

        @Override
        public void toBytes(ByteBuf b) {
            b.writeInt(poseId);
        }

        @Override
        public void fromBytes(ByteBuf b) {
            poseId = b.readInt();
        }
    }

    /** Клиент хочет начать чехарду. Стиль (O/V) сервер определяет сам по спринту. */
    public static final class LeapRequestC2S implements IMessage {

        public LeapRequestC2S() {
        }

        @Override
        public void toBytes(ByteBuf b) {
        }

        @Override
        public void fromBytes(ByteBuf b) {
        }
    }

    /** Значения, которые игрок зафиксировал на шкалах угла, силы и «рук». */
    public static final class LeapResultC2S implements IMessage {
        public int sessionId;
        public int hop;
        public double angle;
        public double power;
        public double hands;

        public LeapResultC2S() {
        }

        public LeapResultC2S(int sessionId, int hop, double angle, double power, double hands) {
            this.sessionId = sessionId;
            this.hop = hop;
            this.angle = angle;
            this.power = power;
            this.hands = hands;
        }

        @Override
        public void toBytes(ByteBuf b) {
            b.writeInt(sessionId);
            b.writeInt(hop);
            b.writeDouble(angle);
            b.writeDouble(power);
            b.writeDouble(hands);
        }

        @Override
        public void fromBytes(ByteBuf b) {
            sessionId = b.readInt();
            hop = b.readInt();
            angle = b.readDouble();
            power = b.readDouble();
            hands = b.readDouble();
        }
    }

    /** Нажатие на кольце приземления. */
    public static final class LeapLandC2S implements IMessage {
        public int sessionId;
        public int hop;
        public double value;

        public LeapLandC2S() {
        }

        public LeapLandC2S(int sessionId, int hop, double value) {
            this.sessionId = sessionId;
            this.hop = hop;
            this.value = value;
        }

        @Override
        public void toBytes(ByteBuf b) {
            b.writeInt(sessionId);
            b.writeInt(hop);
            b.writeDouble(value);
        }

        @Override
        public void fromBytes(ByteBuf b) {
            sessionId = b.readInt();
            hop = b.readInt();
            value = b.readDouble();
        }
    }

    /** Поза игрока (рассылается ему самому и всем, кто его видит). */
    public static final class PoseSyncS2C implements IMessage {
        public int entityId;
        public int poseId;

        public PoseSyncS2C() {
        }

        public PoseSyncS2C(int entityId, int poseId) {
            this.entityId = entityId;
            this.poseId = poseId;
        }

        @Override
        public void toBytes(ByteBuf b) {
            b.writeInt(entityId);
            b.writeInt(poseId);
        }

        @Override
        public void fromBytes(ByteBuf b) {
            entityId = b.readInt();
            poseId = b.readInt();
        }
    }

    /** Начало прыжка через очередного стоящего: клиент по этим данным сам строит LeapPlan (код общий, core). */
    public static final class LeapBeginS2C implements IMessage {
        public int sessionId;
        public int hop;
        public int hopCount;
        public int style;
        public int baseId;
        public double distance;
        public double gapToNext;
        public double difficulty;
        public boolean fullQte;
        public int prevLand;
        public int combo;
        public boolean focus;
        public double runLen;
        public double originX;
        public double originZ;
        public double dirX;
        public double dirZ;

        public LeapBeginS2C() {
        }

        public LeapBeginS2C(int sessionId, int hop, int hopCount, int style, int baseId, double distance, double gapToNext, double difficulty, boolean fullQte, int prevLand, int combo, boolean focus, double runLen, double originX, double originZ, double dirX, double dirZ) {
            this.sessionId = sessionId;
            this.hop = hop;
            this.hopCount = hopCount;
            this.style = style;
            this.baseId = baseId;
            this.distance = distance;
            this.gapToNext = gapToNext;
            this.difficulty = difficulty;
            this.fullQte = fullQte;
            this.prevLand = prevLand;
            this.combo = combo;
            this.focus = focus;
            this.runLen = runLen;
            this.originX = originX;
            this.originZ = originZ;
            this.dirX = dirX;
            this.dirZ = dirZ;
        }

        @Override
        public void toBytes(ByteBuf b) {
            b.writeInt(sessionId);
            b.writeInt(hop);
            b.writeInt(hopCount);
            b.writeInt(style);
            b.writeInt(baseId);
            b.writeDouble(distance);
            b.writeDouble(gapToNext);
            b.writeDouble(difficulty);
            b.writeBoolean(fullQte);
            b.writeInt(prevLand);
            b.writeInt(combo);
            b.writeBoolean(focus);
            b.writeDouble(runLen);
            b.writeDouble(originX);
            b.writeDouble(originZ);
            b.writeDouble(dirX);
            b.writeDouble(dirZ);
        }

        @Override
        public void fromBytes(ByteBuf b) {
            sessionId = b.readInt();
            hop = b.readInt();
            hopCount = b.readInt();
            style = b.readInt();
            baseId = b.readInt();
            distance = b.readDouble();
            gapToNext = b.readDouble();
            difficulty = b.readDouble();
            fullQte = b.readBoolean();
            prevLand = b.readInt();
            combo = b.readInt();
            focus = b.readBoolean();
            runLen = b.readDouble();
            originX = b.readDouble();
            originZ = b.readDouble();
            dirX = b.readDouble();
            dirZ = b.readDouble();
        }
    }

    /** Решение сервера по траектории: клиент прыгающего сам летит по параболе. */
    public static final class LeapFlightS2C implements IMessage {
        public int sessionId;
        public int hop;
        public double apex;
        public double travel;
        public double landOffset;
        public int ticks;
        public boolean clipped;
        public boolean tooTight;
        public boolean overshoot;
        public double dirX;
        public double dirZ;
        public int angleRating;
        public int powerRating;
        public int handsRating;

        public LeapFlightS2C() {
        }

        public LeapFlightS2C(int sessionId, int hop, double apex, double travel, double landOffset, int ticks, boolean clipped, boolean tooTight, boolean overshoot, double dirX, double dirZ, int angleRating, int powerRating, int handsRating) {
            this.sessionId = sessionId;
            this.hop = hop;
            this.apex = apex;
            this.travel = travel;
            this.landOffset = landOffset;
            this.ticks = ticks;
            this.clipped = clipped;
            this.tooTight = tooTight;
            this.overshoot = overshoot;
            this.dirX = dirX;
            this.dirZ = dirZ;
            this.angleRating = angleRating;
            this.powerRating = powerRating;
            this.handsRating = handsRating;
        }

        @Override
        public void toBytes(ByteBuf b) {
            b.writeInt(sessionId);
            b.writeInt(hop);
            b.writeDouble(apex);
            b.writeDouble(travel);
            b.writeDouble(landOffset);
            b.writeInt(ticks);
            b.writeBoolean(clipped);
            b.writeBoolean(tooTight);
            b.writeBoolean(overshoot);
            b.writeDouble(dirX);
            b.writeDouble(dirZ);
            b.writeInt(angleRating);
            b.writeInt(powerRating);
            b.writeInt(handsRating);
        }

        @Override
        public void fromBytes(ByteBuf b) {
            sessionId = b.readInt();
            hop = b.readInt();
            apex = b.readDouble();
            travel = b.readDouble();
            landOffset = b.readDouble();
            ticks = b.readInt();
            clipped = b.readBoolean();
            tooTight = b.readBoolean();
            overshoot = b.readBoolean();
            dirX = b.readDouble();
            dirZ = b.readDouble();
            angleRating = b.readInt();
            powerRating = b.readInt();
            handsRating = b.readInt();
        }
    }

    /** Анимация для всех зрителей: kind 1 полёт, 2 спотыкание, 3 эффектное приземление, 4 падение (variant 0..5). */
    public static final class LeapAnimS2C implements IMessage {
        public int entityId;
        public int kind;
        public int ticks;
        public int variant;

        public LeapAnimS2C() {
        }

        public LeapAnimS2C(int entityId, int kind, int ticks, int variant) {
            this.entityId = entityId;
            this.kind = kind;
            this.ticks = ticks;
            this.variant = variant;
        }

        @Override
        public void toBytes(ByteBuf b) {
            b.writeInt(entityId);
            b.writeInt(kind);
            b.writeInt(ticks);
            b.writeInt(variant);
        }

        @Override
        public void fromBytes(ByteBuf b) {
            entityId = b.readInt();
            kind = b.readInt();
            ticks = b.readInt();
            variant = b.readInt();
        }
    }

    /** Через тебя только что перепрыгнули чисто. Клиент сам решает, вставать ли из позы (личная настройка). */
    public static final class JumpedOverS2C implements IMessage {

        public JumpedOverS2C() {
        }

        @Override
        public void toBytes(ByteBuf b) {
        }

        @Override
        public void fromBytes(ByteBuf b) {
        }
    }

    /** Конец захода. reason: 0 чисто, 1 споткнулся/упал, 2 прервано/таймаут, 3 помешали. */
    public static final class LeapEndS2C implements IMessage {
        public int sessionId;
        public int reason;
        public int score;
        public int combo;
        public int landRating;
        public int finalPoseId;

        public LeapEndS2C() {
        }

        public LeapEndS2C(int sessionId, int reason, int score, int combo, int landRating, int finalPoseId) {
            this.sessionId = sessionId;
            this.reason = reason;
            this.score = score;
            this.combo = combo;
            this.landRating = landRating;
            this.finalPoseId = finalPoseId;
        }

        @Override
        public void toBytes(ByteBuf b) {
            b.writeInt(sessionId);
            b.writeInt(reason);
            b.writeInt(score);
            b.writeInt(combo);
            b.writeInt(landRating);
            b.writeInt(finalPoseId);
        }

        @Override
        public void fromBytes(ByteBuf b) {
            sessionId = b.readInt();
            reason = b.readInt();
            score = b.readInt();
            combo = b.readInt();
            landRating = b.readInt();
            finalPoseId = b.readInt();
        }
    }

    /** Серверные дальности прыжка для подсказок на клиенте. */
    public static final class ConfigSyncS2C implements IMessage {
        public double reachMin;
        public double reachMax;
        public double reachMaxRun;

        public ConfigSyncS2C() {
        }

        public ConfigSyncS2C(double reachMin, double reachMax, double reachMaxRun) {
            this.reachMin = reachMin;
            this.reachMax = reachMax;
            this.reachMaxRun = reachMaxRun;
        }

        @Override
        public void toBytes(ByteBuf b) {
            b.writeDouble(reachMin);
            b.writeDouble(reachMax);
            b.writeDouble(reachMaxRun);
        }

        @Override
        public void fromBytes(ByteBuf b) {
            reachMin = b.readDouble();
            reachMax = b.readDouble();
            reachMaxRun = b.readDouble();
        }
    }

}
