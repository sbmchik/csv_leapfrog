package ru.csv.leapfrog.net;

import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.world.WorldServer;
import net.minecraftforge.fml.common.network.NetworkRegistry;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import net.minecraftforge.fml.common.network.simpleimpl.IMessageHandler;
import net.minecraftforge.fml.common.network.simpleimpl.MessageContext;
import net.minecraftforge.fml.common.network.simpleimpl.SimpleNetworkWrapper;
import net.minecraftforge.fml.relauncher.Side;
import ru.csv.leapfrog.CsvLeapfrog;
import ru.csv.leapfrog.client.ClientHandlers;
import ru.csv.leapfrog.net.Messages.*;
import ru.csv.leapfrog.server.ServerHandlers;

/**
 * Сеть: один канал, сервер авторитетен (C2S - запросы, S2C - решения).
 * Обработчики клиента вызывают клиентский код только через {@link CsvLeapfrog#proxy}, поэтому на сервере
 * клиентские классы не подгружаются.
 */
public final class Net {
    public static final SimpleNetworkWrapper CHANNEL = NetworkRegistry.INSTANCE.newSimpleChannel("csv_leapfrog");

    private Net() {
    }

    public static void init() {
        int id = 0;
        CHANNEL.registerMessage(PoseRequestH.class, PoseRequestC2S.class, id++, Side.SERVER);
        CHANNEL.registerMessage(LeapRequestH.class, LeapRequestC2S.class, id++, Side.SERVER);
        CHANNEL.registerMessage(LeapResultH.class, LeapResultC2S.class, id++, Side.SERVER);
        CHANNEL.registerMessage(LeapLandH.class, LeapLandC2S.class, id++, Side.SERVER);

        CHANNEL.registerMessage(PoseSyncH.class, PoseSyncS2C.class, id++, Side.CLIENT);
        CHANNEL.registerMessage(LeapBeginH.class, LeapBeginS2C.class, id++, Side.CLIENT);
        CHANNEL.registerMessage(LeapFlightH.class, LeapFlightS2C.class, id++, Side.CLIENT);
        CHANNEL.registerMessage(LeapAnimH.class, LeapAnimS2C.class, id++, Side.CLIENT);
        CHANNEL.registerMessage(LeapEndH.class, LeapEndS2C.class, id++, Side.CLIENT);
        CHANNEL.registerMessage(JumpedOverH.class, JumpedOverS2C.class, id++, Side.CLIENT);
        CHANNEL.registerMessage(ConfigSyncH.class, ConfigSyncS2C.class, id++, Side.CLIENT);
    }

    // ------------------------------------------------------------------ отправка с сервера

    public static void sendTo(EntityPlayerMP p, IMessage m) {
        CHANNEL.sendTo(m, p);
    }

    /**
     * Всем, кто видит игрока, и ему самому. Пакет для каждого получателя собирается заново: один и тот же
     * Packet нельзя слать нескольким игрокам (после первой записи буфер освобождается, refCnt: 0 и кик).
     */
    public static void sendToTrackingAndSelf(EntityPlayerMP p, IMessage m) {
        CHANNEL.sendTo(m, p);
        sendToTracking(p, m);
    }

    /** Всем, кто видит сущность (без неё самой). */
    public static void sendToTracking(Entity e, IMessage m) {
        for (EntityPlayer viewer : ((WorldServer) e.world).getEntityTracker().getTrackingPlayers(e)) {
            if (viewer instanceof EntityPlayerMP && viewer != e) CHANNEL.sendTo(m, (EntityPlayerMP) viewer);
        }
    }

    public static void sendToServer(IMessage m) {
        CHANNEL.sendToServer(m);
    }

    // ------------------------------------------------------------------ обработчики сервера (главный поток)

    public static final class PoseRequestH implements IMessageHandler<PoseRequestC2S, IMessage> {
        @Override
        public IMessage onMessage(final PoseRequestC2S m, MessageContext ctx) {
            final EntityPlayerMP p = ctx.getServerHandler().player;
            p.getServerWorld().addScheduledTask(new Runnable() {
                public void run() {
                    ServerHandlers.onPoseRequest(p, m);
                }
            });
            return null;
        }
    }

    public static final class LeapRequestH implements IMessageHandler<LeapRequestC2S, IMessage> {
        @Override
        public IMessage onMessage(final LeapRequestC2S m, MessageContext ctx) {
            final EntityPlayerMP p = ctx.getServerHandler().player;
            p.getServerWorld().addScheduledTask(new Runnable() {
                public void run() {
                    ServerHandlers.onLeapRequest(p);
                }
            });
            return null;
        }
    }

    public static final class LeapResultH implements IMessageHandler<LeapResultC2S, IMessage> {
        @Override
        public IMessage onMessage(final LeapResultC2S m, MessageContext ctx) {
            final EntityPlayerMP p = ctx.getServerHandler().player;
            p.getServerWorld().addScheduledTask(new Runnable() {
                public void run() {
                    ServerHandlers.onLeapResult(p, m);
                }
            });
            return null;
        }
    }

    public static final class LeapLandH implements IMessageHandler<LeapLandC2S, IMessage> {
        @Override
        public IMessage onMessage(final LeapLandC2S m, MessageContext ctx) {
            final EntityPlayerMP p = ctx.getServerHandler().player;
            p.getServerWorld().addScheduledTask(new Runnable() {
                public void run() {
                    ServerHandlers.onLeapLand(p, m);
                }
            });
            return null;
        }
    }

    // ------------------------------------------------------------------ обработчики клиента (главный поток клиента)

    private static void onClient(Runnable r) {
        CsvLeapfrog.proxy.runOnClient(r);
    }

    public static final class PoseSyncH implements IMessageHandler<PoseSyncS2C, IMessage> {
        @Override
        public IMessage onMessage(final PoseSyncS2C m, MessageContext ctx) {
            onClient(new Runnable() {
                public void run() {
                    ClientHandlers.onPoseSync(m);
                }
            });
            return null;
        }
    }

    public static final class LeapBeginH implements IMessageHandler<LeapBeginS2C, IMessage> {
        @Override
        public IMessage onMessage(final LeapBeginS2C m, MessageContext ctx) {
            onClient(new Runnable() {
                public void run() {
                    ClientHandlers.onLeapBegin(m);
                }
            });
            return null;
        }
    }

    public static final class LeapFlightH implements IMessageHandler<LeapFlightS2C, IMessage> {
        @Override
        public IMessage onMessage(final LeapFlightS2C m, MessageContext ctx) {
            onClient(new Runnable() {
                public void run() {
                    ClientHandlers.onLeapFlight(m);
                }
            });
            return null;
        }
    }

    public static final class LeapAnimH implements IMessageHandler<LeapAnimS2C, IMessage> {
        @Override
        public IMessage onMessage(final LeapAnimS2C m, MessageContext ctx) {
            onClient(new Runnable() {
                public void run() {
                    ClientHandlers.onLeapAnim(m);
                }
            });
            return null;
        }
    }

    public static final class LeapEndH implements IMessageHandler<LeapEndS2C, IMessage> {
        @Override
        public IMessage onMessage(final LeapEndS2C m, MessageContext ctx) {
            onClient(new Runnable() {
                public void run() {
                    ClientHandlers.onLeapEnd(m);
                }
            });
            return null;
        }
    }

    public static final class JumpedOverH implements IMessageHandler<JumpedOverS2C, IMessage> {
        @Override
        public IMessage onMessage(final JumpedOverS2C m, MessageContext ctx) {
            onClient(new Runnable() {
                public void run() {
                    ClientHandlers.onJumpedOver();
                }
            });
            return null;
        }
    }

    public static final class ConfigSyncH implements IMessageHandler<ConfigSyncS2C, IMessage> {
        @Override
        public IMessage onMessage(final ConfigSyncS2C m, MessageContext ctx) {
            onClient(new Runnable() {
                public void run() {
                    ClientHandlers.onConfigSync(m);
                }
            });
            return null;
        }
    }
}
