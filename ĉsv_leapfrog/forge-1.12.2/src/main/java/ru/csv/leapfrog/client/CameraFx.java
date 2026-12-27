package ru.csv.leapfrog.client;

import ru.csv.leapfrog.config.ClientConfig;
import ru.csv.leapfrog.core.Rating;
import ru.csv.leapfrog.net.Messages.LeapFlightS2C;

/**
 * «Кинематографичная» камера: дыхание в QTE, наезд и отъезд по полю зрения, крен в полёте и тряска при касании.
 * Всё считается от времени и состояния захода, ничего не пишется в игру — только в углы и FOV кадра.
 */
public final class CameraFx {
    private CameraFx() {
    }

    /** Смещения кадра: рыскание, тангаж, крен (градусы). */
    public static final class Angles {
        public static final Angles ZERO = new Angles(0, 0, 0);
        public final float yaw, pitch, roll;

        public Angles(float yaw, float pitch, float roll) {
            this.yaw = yaw;
            this.pitch = pitch;
            this.roll = roll;
        }
    }

    private static double ease(double x) {
        x = Math.max(0.0, Math.min(1.0, x));
        return x * x * (3.0 - 2.0 * x);
    }

    /** 0..1: насколько сейчас «включён» кинорежим (для полос по краям). */
    public static double cinemaAmount() {
        double now = ClientState.nowSec();
        if (ClientState.session != null || Replay.playing()) return ease((now - ClientState.cinemaBegan) / 0.35);
        double out = (now - ClientState.cinemaEnded) / 0.45;
        return out < 1.0 ? 1.0 - ease(out) : 0.0;
    }

    private static double intensity() {
        return ClientConfig.camera.cinematic ? ClientConfig.camera.cinematicIntensity : 0.0;
    }

    public static Angles angles() {
        double k = intensity();
        if (k <= 0.0) return Angles.ZERO;
        double now = ClientState.nowSec();
        double yaw = 0, pitch = 0, roll = 0;

        ClientState.Session s = ClientState.session;
        if (s != null) {
            double side = (s.hop % 2 == 0) ? 1.0 : -1.0;
            if (s.phase == ClientState.Session.Phase.QTE) {
                double t = now - s.hopStart;
                roll += Math.sin(t * 1.7) * 0.6 * ease(t / 0.5);
                pitch += Math.sin(t * 1.1) * 0.35;
            }
            LeapFlightS2C f = s.flight;
            if (f != null && f.hop == s.hop && now >= s.flightStart) {
                double t = (now - s.flightStart) / Math.max(0.05, s.flightEnd - s.flightStart);
                if (t <= 1.0) {
                    double arc = Math.sin(Math.PI * t);
                    double wild = f.clipped ? 1.6 : 1.0;
                    roll += side * 4.2 * Math.sin(2.0 * Math.PI * t) * wild;
                    yaw += side * 3.0 * arc;
                    // вверх на взлёте, вниз перед землёй
                    pitch += -5.5 * Math.sin(Math.PI * Math.min(1.0, t * 1.4)) + 6.0 * ease((t - 0.6) / 0.4);
                }
            }
        }

        // Фокус: едва заметное «сердцебиение» кадра.
        double focus = FocusFx.amount();
        if (focus > 0.0) {
            pitch += 0.45 * Math.sin(now * 6.3) * focus;
            roll += 0.5 * Math.sin(now * 3.1) * focus;
        }

        // Касание земли: затухающая тряска.
        double dt = now - ClientState.shakeAt;
        if (dt >= 0 && dt < 0.7) {
            double decay = Math.exp(-6.0 * dt);
            pitch += ClientState.shakeAmp * 2.4 * decay * Math.sin(dt * 34.0);
            roll += ClientState.shakeAmp * 1.6 * decay * Math.sin(dt * 27.0 + 1.0);
        }
        return new Angles((float) (yaw * k), (float) (pitch * k), (float) (roll * k));
    }

    /** Добавка к полю зрения (градусы): сначала «фокус» на цели, в полёте — широкий кадр, на PERFECT — удар. */
    public static double fovDelta() {
        double k = ClientConfig.camera.fovKick;
        if (k <= 0.0) return 0.0;
        double now = ClientState.nowSec();
        // Фокус: кадр «наезжает» на цель.
        double d = -6.0 * FocusFx.amount();

        ClientState.Session s = ClientState.session;
        if (s != null) {
            if (s.phase == ClientState.Session.Phase.QTE) {
                d -= (3.0 + 2.0 * s.stageIdx) * ease((now - s.hopStart) / 0.4);
            }
            LeapFlightS2C f = s.flight;
            if (f != null && f.hop == s.hop && now >= s.flightStart) {
                double t = (now - s.flightStart) / Math.max(0.05, s.flightEnd - s.flightStart);
                if (t <= 1.0) {
                    d += 13.0 * Math.sin(Math.PI * t) - 3.0 * ease((t - 0.8) / 0.2);
                }
            }
            double since = now - s.landAt;
            if (s.landRating == Rating.PERFECT && since >= 0 && since < 0.35) {
                d += 6.0 * Math.sin(Math.PI * (since / 0.35));
            }
        }
        double dt = now - ClientState.shakeAt;
        if (dt >= 0 && dt < 0.3) {
            d -= ClientState.shakeAmp * 1.5 * Math.sin(Math.PI * dt / 0.3);
        }
        return d * k;
    }
}
