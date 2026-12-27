package ru.csv.leapfrog.net;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import ru.csv.leapfrog.LeapfrogMod;
import ru.csv.leapfrog.client.ClientHandlers;
import ru.csv.leapfrog.server.ServerHandlers;

/**
 * Все сетевые пакеты мода. Кодеки ручные (через ByteBuf) — так проще переносить на другие версии.
 * Направления: C2S — запросы клиента, S2C — решения сервера (сервер авторитетен).
 */
public final class Payloads {
    private Payloads() {
    }

    static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(LeapfrogMod.MOD_ID, path);
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar r = event.registrar("1");
        r.playToServer(PoseRequestC2S.TYPE, PoseRequestC2S.CODEC, ServerHandlers::onPoseRequest);
        r.playToServer(LeapRequestC2S.TYPE, LeapRequestC2S.CODEC, ServerHandlers::onLeapRequest);
        r.playToServer(LeapResultC2S.TYPE, LeapResultC2S.CODEC, ServerHandlers::onLeapResult);
        r.playToServer(LeapLandC2S.TYPE, LeapLandC2S.CODEC, ServerHandlers::onLeapLand);

        r.playToClient(PoseSyncS2C.TYPE, PoseSyncS2C.CODEC, ClientHandlers::onPoseSync);
        r.playToClient(LeapBeginS2C.TYPE, LeapBeginS2C.CODEC, ClientHandlers::onLeapBegin);
        r.playToClient(LeapFlightS2C.TYPE, LeapFlightS2C.CODEC, ClientHandlers::onLeapFlight);
        r.playToClient(LeapAnimS2C.TYPE, LeapAnimS2C.CODEC, ClientHandlers::onLeapAnim);
        r.playToClient(LeapEndS2C.TYPE, LeapEndS2C.CODEC, ClientHandlers::onLeapEnd);
        r.playToClient(JumpedOverS2C.TYPE, JumpedOverS2C.CODEC, ClientHandlers::onJumpedOver);
    }

    // ---------------------------------------------------------------- C2S

    /** Клиент просит сменить позу: {@code poseId} = PoseType.id (0 — встать обратно). */
    public record PoseRequestC2S(int poseId) implements CustomPacketPayload {
        public static final Type<PoseRequestC2S> TYPE = new Type<>(id("pose_request"));
        public static final StreamCodec<ByteBuf, PoseRequestC2S> CODEC =
                StreamCodec.ofMember(PoseRequestC2S::write, PoseRequestC2S::read);

        void write(ByteBuf b) {
            b.writeInt(poseId);
        }

        static PoseRequestC2S read(ByteBuf b) {
            return new PoseRequestC2S(b.readInt());
        }

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Клиент хочет начать чехарду. Стиль (O/V) сервер определяет сам по спринту. */
    public record LeapRequestC2S() implements CustomPacketPayload {
        public static final Type<LeapRequestC2S> TYPE = new Type<>(id("leap_request"));
        public static final StreamCodec<ByteBuf, LeapRequestC2S> CODEC = StreamCodec.unit(new LeapRequestC2S());

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Значения, которые игрок зафиксировал на шкалах угла, силы и «рук». */
    public record LeapResultC2S(int sessionId, int hop, double angle, double power, double hands)
            implements CustomPacketPayload {
        public static final Type<LeapResultC2S> TYPE = new Type<>(id("leap_result"));
        public static final StreamCodec<ByteBuf, LeapResultC2S> CODEC =
                StreamCodec.ofMember(LeapResultC2S::write, LeapResultC2S::read);

        void write(ByteBuf b) {
            b.writeInt(sessionId);
            b.writeInt(hop);
            b.writeDouble(angle);
            b.writeDouble(power);
            b.writeDouble(hands);
        }

        static LeapResultC2S read(ByteBuf b) {
            return new LeapResultC2S(b.readInt(), b.readInt(), b.readDouble(), b.readDouble(), b.readDouble());
        }

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Нажатие на кольце приземления. */
    public record LeapLandC2S(int sessionId, int hop, double value) implements CustomPacketPayload {
        public static final Type<LeapLandC2S> TYPE = new Type<>(id("leap_land"));
        public static final StreamCodec<ByteBuf, LeapLandC2S> CODEC =
                StreamCodec.ofMember(LeapLandC2S::write, LeapLandC2S::read);

        void write(ByteBuf b) {
            b.writeInt(sessionId);
            b.writeInt(hop);
            b.writeDouble(value);
        }

        static LeapLandC2S read(ByteBuf b) {
            return new LeapLandC2S(b.readInt(), b.readInt(), b.readDouble());
        }

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    // ---------------------------------------------------------------- S2C

    /** Поза игрока (рассылается ему самому и всем, кто его видит). */
    public record PoseSyncS2C(int entityId, int poseId) implements CustomPacketPayload {
        public static final Type<PoseSyncS2C> TYPE = new Type<>(id("pose_sync"));
        public static final StreamCodec<ByteBuf, PoseSyncS2C> CODEC =
                StreamCodec.ofMember(PoseSyncS2C::write, PoseSyncS2C::read);

        void write(ByteBuf b) {
            b.writeInt(entityId);
            b.writeInt(poseId);
        }

        static PoseSyncS2C read(ByteBuf b) {
            return new PoseSyncS2C(b.readInt(), b.readInt());
        }

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /**
     * Начало прыжка через очередного стоящего: клиент по этим данным сам строит LeapPlan (код общий, core).
     *
     * @param prevLand оценка приземления предыдущего прыжка (ordinal Rating) или -1
     * @param combo    текущее комбо
     * @param fullQte  true — три стадии (угол, сила, руки); false — только угол
     */
    public record LeapBeginS2C(int sessionId, int hop, int hopCount, int style, int baseId,
                               double distance, double gapToNext, double difficulty,
                               boolean fullQte, int prevLand, int combo,
                               boolean focus, double runLen, double originX, double originZ,
                               double dirX, double dirZ) implements CustomPacketPayload {
        public static final Type<LeapBeginS2C> TYPE = new Type<>(id("leap_begin"));
        public static final StreamCodec<ByteBuf, LeapBeginS2C> CODEC =
                StreamCodec.ofMember(LeapBeginS2C::write, LeapBeginS2C::read);

        void write(ByteBuf b) {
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

        static LeapBeginS2C read(ByteBuf b) {
            return new LeapBeginS2C(b.readInt(), b.readInt(), b.readInt(), b.readInt(), b.readInt(),
                    b.readDouble(), b.readDouble(), b.readDouble(), b.readBoolean(), b.readInt(), b.readInt(),
                    b.readBoolean(), b.readDouble(), b.readDouble(), b.readDouble(), b.readDouble(), b.readDouble());
        }

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Решение сервера по траектории: клиент прыгающего сам летит по параболе, остальные видят позиции как обычно. */
    public record LeapFlightS2C(int sessionId, int hop, double apex, double travel, double landOffset,
                                int ticks, boolean clipped, boolean tooTight, boolean overshoot,
                                double dirX, double dirZ, int angleRating, int powerRating, int handsRating)
            implements CustomPacketPayload {
        public static final Type<LeapFlightS2C> TYPE = new Type<>(id("leap_flight"));
        public static final StreamCodec<ByteBuf, LeapFlightS2C> CODEC =
                StreamCodec.ofMember(LeapFlightS2C::write, LeapFlightS2C::read);

        void write(ByteBuf b) {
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

        static LeapFlightS2C read(ByteBuf b) {
            return new LeapFlightS2C(b.readInt(), b.readInt(), b.readDouble(), b.readDouble(), b.readDouble(),
                    b.readInt(), b.readBoolean(), b.readBoolean(), b.readBoolean(),
                    b.readDouble(), b.readDouble(), b.readInt(), b.readInt(), b.readInt());
        }

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /**
     * Анимация для всех зрителей: kind 1 — полёт, 2 — спотыкание, 3 — эффектное приземление, 4 — падение.
     * Для падения {@code variant} — вариант 0..5 (см. LeapRules.pickFall).
     */
    public record LeapAnimS2C(int entityId, int kind, int ticks, int variant) implements CustomPacketPayload {
        public static final Type<LeapAnimS2C> TYPE = new Type<>(id("leap_anim"));
        public static final StreamCodec<ByteBuf, LeapAnimS2C> CODEC =
                StreamCodec.ofMember(LeapAnimS2C::write, LeapAnimS2C::read);

        void write(ByteBuf b) {
            b.writeInt(entityId);
            b.writeInt(kind);
            b.writeInt(ticks);
            b.writeInt(variant);
        }

        static LeapAnimS2C read(ByteBuf b) {
            return new LeapAnimS2C(b.readInt(), b.readInt(), b.readInt(), b.readInt());
        }

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /**
     * Через тебя только что перепрыгнули чисто (спину не задели). Клиент сам решает, вставать ли из позы:
     * это личная настройка standUpAfterJumped, серверу о ней знать не нужно.
     */
    public record JumpedOverS2C() implements CustomPacketPayload {
        public static final Type<JumpedOverS2C> TYPE = new Type<>(id("jumped_over"));
        public static final StreamCodec<ByteBuf, JumpedOverS2C> CODEC = StreamCodec.unit(new JumpedOverS2C());

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Конец захода. reason: 0 — чисто, 1 — споткнулся или упал, 2 — прервано/таймаут, 3 — помешали. */
    public record LeapEndS2C(int sessionId, int reason, int score, int combo, int landRating, int finalPoseId)
            implements CustomPacketPayload {
        public static final Type<LeapEndS2C> TYPE = new Type<>(id("leap_end"));
        public static final StreamCodec<ByteBuf, LeapEndS2C> CODEC =
                StreamCodec.ofMember(LeapEndS2C::write, LeapEndS2C::read);

        void write(ByteBuf b) {
            b.writeInt(sessionId);
            b.writeInt(reason);
            b.writeInt(score);
            b.writeInt(combo);
            b.writeInt(landRating);
            b.writeInt(finalPoseId);
        }

        static LeapEndS2C read(ByteBuf b) {
            return new LeapEndS2C(b.readInt(), b.readInt(), b.readInt(), b.readInt(), b.readInt(), b.readInt());
        }

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }
}
