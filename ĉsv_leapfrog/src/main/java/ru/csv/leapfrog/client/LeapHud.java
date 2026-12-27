package ru.csv.leapfrog.client;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.LayeredDraw;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import ru.csv.leapfrog.config.ClientConfig;
import ru.csv.leapfrog.core.LeapStyle;
import ru.csv.leapfrog.core.PoseType;
import ru.csv.leapfrog.core.QteSetup;
import ru.csv.leapfrog.core.Rating;

/** Весь интерфейс мода: кинополосы, QTE-панель, кольца, оценки, подсказки и итоговое табло. */
public final class LeapHud implements LayeredDraw.Layer {
    private static final int PANEL_W = 190;

    @Override
    public void render(GuiGraphics g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui) return;
        int w = g.guiWidth();
        int h = g.guiHeight();
        double now = ClientState.nowSec();

        drawFocus(g, w, h, now);
        int bar = drawCinema(g, w, h);
        ClientState.Session s = ClientState.session;
        if (Replay.playing()) {
            drawReplay(g, mc, w, h, bar, now);
        } else if (s != null) {
            drawSession(g, mc, s, w, h, bar, now);
        } else {
            drawHints(g, mc, w, h);
            drawReplayReady(g, mc, w, h, now);
            drawResult(g, mc, w, bar, now);
        }
    }

    // ------------------------------------------------------------------ реплей

    /** Во время показа: мигающая метка «ПОВТОР», полоска прогресса и подсказка, как пропустить. */
    private void drawReplay(GuiGraphics g, Minecraft mc, int w, int h, int bar, double now) {
        Font font = mc.font;
        Component title = Component.translatable("hud.csv_leapfrog.replay.title");
        int x = 14;
        int y = bar + 12;
        Ui.panel(g, x - 6, y - 5, font.width(title) + 30, 19);
        if (((int) (now * 2.0)) % 2 == 0) {
            g.fill(x, y + 1, x + 6, y + 7, 0xFFFF3B3B);
        }
        g.drawString(font, title, x + 12, y, 0xFFFFFFFF, true);

        int bw = Math.min(220, w / 2);
        int bx = w / 2 - bw / 2;
        int by = h - bar - 30;
        g.fill(bx - 1, by - 1, bx + bw + 1, by + 5, Ui.BLACK);
        g.fill(bx, by, bx + bw, by + 4, 0xFF303030);
        g.fill(bx, by, bx + (int) (bw * Replay.progress()), by + 4, 0xFFFF3B3B);
        Component skip = Component.translatable("hud.csv_leapfrog.replay.skip", Keys.REPLAY.getTranslatedKeyMessage());
        g.drawCenteredString(font, skip, w / 2, by - 13, 0xFFCCCCCC);
    }

    /** После чехарды (режим по клавише): короткая подсказка, что есть повтор. */
    private void drawReplayReady(GuiGraphics g, Minecraft mc, int w, int h, double now) {
        if (!Replay.hasLast() || ClientConfig.REPLAY_MODE.get() != ClientConfig.ReplayMode.MANUAL) return;
        double age = now - Replay.lastReadyAt();
        if (age < 0.0 || age > 7.0) return;
        float alpha = (float) Mth.clamp((7.0 - age) / 0.8, 0.0, 1.0);
        Font font = mc.font;
        Component c = Component.translatable("hud.csv_leapfrog.replay.ready", Keys.REPLAY.getTranslatedKeyMessage());
        int tw = font.width(c);
        int y = h - 86;
        Ui.panel(g, w / 2 - tw / 2 - 7, y - 5, tw + 14, 19);
        int col = Ui.withAlpha(0xFFFFFFFF, alpha);
        if ((col >>> 24) > 4) g.drawString(font, c, w / 2 - tw / 2, y, col, true);
    }

    // ------------------------------------------------------------------ фокус

    /**
     * Эффект концентрации при разбеге: холодный оттенок, затемнение по краям и линии скорости.
     * Это не чёрно-белый фильтр (настоящее обесцвечивание требует шейдера), а контрастная «ледяная» подача.
     */
    private void drawFocus(GuiGraphics g, int w, int h, double now) {
        double amt = FocusFx.amount() * ClientConfig.FOCUS_FX.get();
        if (amt <= 0.01) return;
        ClientState.Session s = ClientState.session;
        boolean flying = s != null && s.phase == ClientState.Session.Phase.FLIGHT;

        g.fill(0, 0, w, h, (((int) (0x34 * amt)) << 24) | 0x0A2240);

        int steps = 14;
        int sw = Math.max(2, w / 36);
        for (int i = 0; i < steps; i++) {
            float f = 1f - i / (float) steps;
            int a = (int) (0x78 * amt * f * f);
            if (a <= 0) continue;
            int col = Math.min(a, 0x7F) << 24;
            g.fill(i * sw, 0, (i + 1) * sw, h, col);
            g.fill(w - (i + 1) * sw, 0, w - i * sw, h, col);
        }

        int n = flying ? 44 : 22;
        java.util.Random r = new java.util.Random((long) (now * 16.0) * 7919L + 13L);
        float min = Math.min(w, h);
        g.pose().pushPose();
        g.pose().translate(w / 2f, h / 2f, 0f);
        for (int i = 0; i < n; i++) {
            float ang = r.nextFloat() * 360f;
            float r0 = min * (0.34f + 0.20f * r.nextFloat());
            float r1 = r0 + min * (0.10f + 0.30f * r.nextFloat());
            int a = (int) (0x58 * amt * (0.35 + 0.65 * r.nextFloat()) * (flying ? 1.0 : 0.6));
            if (a <= 4) continue;
            g.pose().pushPose();
            g.pose().mulPose(com.mojang.math.Axis.ZP.rotationDegrees(ang));
            g.fill((int) r0, -1, (int) r1, 1, (Math.min(a, 0x7F) << 24) | 0xCFE8FF);
            g.pose().popPose();
        }
        g.pose().popPose();
    }

    // ------------------------------------------------------------------ кино

    /** Рисует чёрные полосы и виньетку, возвращает высоту верхней полосы. */
    private int drawCinema(GuiGraphics g, int w, int h) {
        double a = CameraFx.cinemaAmount();
        if (a <= 0.001) return 0;
        int bar = 0;
        if (ClientConfig.LETTERBOX.get()) {
            bar = (int) Math.round(h * 0.10 * a);
            g.fill(0, 0, w, bar, Ui.BLACK);
            g.fill(0, h - bar, w, h, Ui.BLACK);
        }
        int top = (int) (0x58 * a);
        g.fillGradient(0, bar, w, bar + h / 4, top << 24, 0x00000000);
        g.fillGradient(0, h - bar - h / 4, w, h - bar, 0x00000000, top << 24);
        return bar;
    }

    // ------------------------------------------------------------------ заход

    private void drawSession(GuiGraphics g, Minecraft mc, ClientState.Session s, int w, int h, int bar, double now) {
        Font font = mc.font;
        drawHeader(g, font, s, w, bar);

        float scale = ClientConfig.HUD_SCALE.get().floatValue();
        QteSetup st = s.phase == ClientState.Session.Phase.QTE ? s.stage() : null;

        // Кольца по центру экрана.
        int cx = w / 2;
        int cy = (int) (h * 0.44);
        if (st != null && st.kind() == QteSetup.Kind.HANDS) {
            double pr = Mth.clamp((now - s.stageStart) / st.seconds(), 0.0, 1.25);
            scaled(g, cx, cy, scale, () -> Ui.ring(g, 0, 0, pr, st, false));
        } else if (s.flight != null && s.flight.hop() == s.hop && !s.landSent && now >= s.ringStart - 0.02
                && now <= s.flightEnd + 0.35) {
            double pr = Mth.clamp((now - s.ringStart) / s.plan.land().seconds(), 0.0, 1.25);
            scaled(g, cx, cy, scale, () -> Ui.ring(g, 0, 0, pr, s.plan.land(), false));
            Component label = Component.translatable("hud.csv_leapfrog.stage.land");
            g.drawCenteredString(font, label, cx, cy + (int) (34 * scale), 0xFFFFFFFF);
        }

        // Панель QTE снизу.
        if (st != null) {
            int py = (int) (h * 0.66);
            scaled(g, cx, py, scale, () -> drawQtePanel(g, font, s, st, now));
        }

        drawPopups(g, font, s, w, h, now);
    }

    private void drawHeader(GuiGraphics g, Font font, ClientState.Session s, int w, int bar) {
        Component style = Component.translatable(s.style == LeapStyle.V
                ? "hud.csv_leapfrog.style.v" : "hud.csv_leapfrog.style.o");
        Component title = Component.translatable("hud.csv_leapfrog.header", s.hop + 1, s.hopCount, style);
        int tw = font.width(title);
        int y = bar + 8;
        Ui.panel(g, w / 2 - tw / 2 - 8, y - 4, tw + 16, 17);
        g.drawString(font, title, w / 2 - tw / 2, y, 0xFFFFFFFF, true);
        if (s.combo > 0) {
            Component combo = Component.translatable("hud.csv_leapfrog.combo", s.combo);
            g.drawCenteredString(font, combo, w / 2, y + 18, 0xFFFFD83A);
        }
    }

    private void drawQtePanel(GuiGraphics g, Font font, ClientState.Session s, QteSetup st, double now) {
        boolean ring = st.kind().isRing();
        int h = ring ? 44 : 98;
        int x = -PANEL_W / 2;
        int y = 0;
        Ui.panel(g, x, y, PANEL_W, h);

        Component name = Component.translatable(stageKey(st.kind()));
        g.drawString(font, name, x + 9, y + 8, 0xFFFFFFFF, true);
        Component key = Component.translatable("hud.csv_leapfrog.press", keyName());
        g.drawString(font, key, x + PANEL_W - 9 - font.width(key), y + 8, 0xFFAAAAAA, true);

        int cursor = y + 22;
        if (!ring) {
            double marker = markerNow(s, st, now);
            double angle = s.stageIdx > 0 ? s.values[0] : marker;
            double power = st.kind() == QteSetup.Kind.POWER ? marker : s.plan.power().center();
            Ui.preview(g, x + 10, cursor, PANEL_W - 20, 44, s.plan, angle, power);
            cursor += 56;
            Ui.bar(g, x + 10, cursor, PANEL_W - 20, 12, st, marker, false);
        } else {
            Component hint = Component.translatable("hud.csv_leapfrog.ring_hint");
            g.drawCenteredString(font, hint, 0, cursor - 2, 0xFFCCCCCC);
        }

        // Точки стадий.
        int dotsY = y + h - 12;
        for (int i = 0; i < s.stages.size(); i++) {
            int dx = x + 10 + i * 10;
            int col = i < s.stageIdx ? Ui.zoneColor(s.ratings[Math.min(2, i)] == null ? Rating.OK : s.ratings[Math.min(2, i)])
                    : i == s.stageIdx ? 0xFFFFFFFF : 0xFF555555;
            g.fill(dx - 1, dotsY - 1, dx + 6, dotsY + 6, Ui.BLACK);
            g.fill(dx, dotsY, dx + 5, dotsY + 5, col);
        }
    }

    private static double markerNow(ClientState.Session s, QteSetup st, double now) {
        return ru.csv.leapfrog.core.Qte.markerAt(st, now - s.stageStart);
    }

    private void drawPopups(GuiGraphics g, Font font, ClientState.Session s, int w, int h, double now) {
        int baseY = (int) (h * 0.27);
        int i = 0;
        for (int k = s.popups.size() - 1; k >= 0 && i < 5; k--, i++) {
            ClientState.Popup p = s.popups.get(k);
            double age = now - p.at();
            if (age < 0 || age > 1.6) continue;
            float alpha = (float) Mth.clamp(1.0 - (age - 1.0) / 0.6, 0.0, 1.0);
            int slide = (int) ((1.0 - Math.min(1.0, age / 0.15)) * 8);
            int y = baseY + i * 11 + slide - (int) (age * 6);
            int color = Ui.withAlpha(p.color(), alpha);
            if ((color >>> 24) > 4) {
                g.drawCenteredString(font, p.text(), w / 2 + 110, y, color);
            }
        }
    }

    // ------------------------------------------------------------------ вне захода

    private void drawHints(GuiGraphics g, Minecraft mc, int w, int h) {
        if (!ClientConfig.SHOW_HINTS.get()) return;
        PoseType mine = ClientState.poseOf(mc.player.getId());
        boolean target = ClientEvents.hasTarget(mc);
        Component leapKey = Keys.LEAP.getTranslatedKeyMessage();
        Component poseKey = Keys.POSE.getTranslatedKeyMessage();

        java.util.List<Component> lines = new java.util.ArrayList<>();
        if (mine.active()) {
            // G ставит позу по умолчанию, Ctrl+G вторую; своя поза снимается той же комбинацией.
            // Во всех аргументах строки используются позиции %1$s…%4$s, счёт аргументов не расходится.
            PoseType def = ClientConfig.DEFAULT_POSE.get();
            if (!def.active()) def = PoseType.O;
            Component plain = poseKey;
            Component withCtrl = Component.translatable("hud.csv_leapfrog.ctrl", poseKey);
            boolean onDefault = mine == def;
            lines.add(Component.translatable("hud.csv_leapfrog.hint.posed", poseName(mine),
                    onDefault ? plain : withCtrl, onDefault ? withCtrl : plain, poseName(mine.next())));
            if (target) lines.add(Component.translatable("hud.csv_leapfrog.hint.posed.jump", leapKey));
        } else if (target) {
            lines.add(Component.translatable("hud.csv_leapfrog.hint.leap", leapKey));
        } else {
            return;
        }

        Font font = mc.font;
        int tw = 0;
        for (Component c : lines) tw = Math.max(tw, font.width(c));
        int ph = 8 + lines.size() * 11;
        int y = h - 60 - (lines.size() - 1) * 11;
        Ui.panel(g, w / 2 - tw / 2 - 7, y - 5, tw + 14, ph);
        for (int i = 0; i < lines.size(); i++) {
            g.drawString(font, lines.get(i), w / 2 - tw / 2, y + i * 11, 0xFFFFFFFF, true);
        }
    }

    private void drawResult(GuiGraphics g, Minecraft mc, int w, int bar, double now) {
        ClientState.Result r = ClientState.lastResult;
        if (r == null) return;
        double age = now - r.shownAt();
        if (age > 3.2) {
            ClientState.lastResult = null;
            return;
        }
        float alpha = (float) Mth.clamp(1.0 - (age - 2.5) / 0.7, 0.0, 1.0);
        float pop = (float) (1.0 + 0.25 * Math.max(0.0, 1.0 - age / 0.25));

        String titleKey = switch (r.reason()) {
            case 0 -> "hud.csv_leapfrog.result.clean";
            case 1 -> "hud.csv_leapfrog.result.stumble";
            case 3 -> "hud.csv_leapfrog.result.cancel";
            default -> "hud.csv_leapfrog.result.abort";
        };
        int color = switch (r.reason()) {
            case 0 -> 0xFF55FF55;
            case 1 -> 0xFFFF5555;
            case 3 -> 0xFFFFAA00;
            default -> 0xFFAAAAAA;
        };
        Font font = mc.font;
        Component title = Component.translatable(titleKey);
        Component score = Component.translatable("hud.csv_leapfrog.result.score", r.score(), r.combo());
        int pw = Math.max(font.width(title) * 2, font.width(score)) + 28;
        int top = bar + 14;
        g.pose().pushPose();
        g.pose().translate(w / 2f, top, 0);
        g.pose().scale(pop, pop, 1f);
        Ui.panel(g, -pw / 2, 0, pw, 44);
        g.pose().pushPose();
        g.pose().scale(2f, 2f, 1f);
        int c1 = Ui.withAlpha(color, alpha);
        if ((c1 >>> 24) > 4) g.drawCenteredString(font, title, 0, 6, c1);
        g.pose().popPose();
        int c2 = Ui.withAlpha(0xFFFFFFFF, alpha);
        if ((c2 >>> 24) > 4) g.drawCenteredString(font, score, 0, 30, c2);
        g.pose().popPose();
    }

    // ------------------------------------------------------------------ утилиты

    private static void scaled(GuiGraphics g, int cx, int cy, float scale, Runnable body) {
        g.pose().pushPose();
        g.pose().translate(cx, cy, 0);
        g.pose().scale(scale, scale, 1f);
        body.run();
        g.pose().popPose();
    }

    /** Показываем клавишу QTE (она переназначаема и отдельна от прыжка), а не жёстко пробел. */
    private static Component keyName() {
        return Keys.QTE.getTranslatedKeyMessage();
    }

    private static Component poseName(PoseType t) {
        return Component.translatable(t == PoseType.V ? "hud.csv_leapfrog.pose.v" : "hud.csv_leapfrog.pose.o");
    }

    private static String stageKey(QteSetup.Kind k) {
        return switch (k) {
            case ANGLE -> "hud.csv_leapfrog.stage.angle";
            case POWER -> "hud.csv_leapfrog.stage.power";
            case HANDS -> "hud.csv_leapfrog.stage.hands";
            case LAND -> "hud.csv_leapfrog.stage.land";
        };
    }
}
