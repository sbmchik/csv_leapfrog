package ru.csv.leapfrog.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.resources.I18n;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import ru.csv.leapfrog.config.ClientConfig;
import ru.csv.leapfrog.core.LeapStyle;
import ru.csv.leapfrog.core.PoseType;
import ru.csv.leapfrog.core.Qte;
import ru.csv.leapfrog.core.QteSetup;
import ru.csv.leapfrog.core.Rating;

import java.util.ArrayList;
import java.util.List;

/** Весь интерфейс мода: кинополосы, QTE-панель, кольца, оценки, подсказки, реплей и итоговое табло. */
public final class LeapHud {
    private static final int PANEL_W = 190;

    @SubscribeEvent
    public void onOverlay(RenderGameOverlayEvent.Post event) {
        if (event.getType() != RenderGameOverlayEvent.ElementType.ALL) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.player == null || mc.gameSettings.hideGUI) return;
        ScaledResolution res = event.getResolution();
        int w = res.getScaledWidth();
        int h = res.getScaledHeight();
        double now = ClientState.nowSec();

        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
        GlStateManager.color(1f, 1f, 1f, 1f);

        drawFocus(w, h, now);
        int bar = drawCinema(w, h);
        ClientState.Session s = ClientState.session;
        if (Replay.playing()) {
            drawReplay(mc, w, h, bar, now);
        } else if (s != null) {
            drawSession(mc, s, w, h, bar, now);
        } else {
            drawHints(mc, w, h);
            drawReplayReady(mc, w, h, now);
            drawResult(mc, w, bar, now);
        }
        GlStateManager.color(1f, 1f, 1f, 1f);
    }

    // ------------------------------------------------------------------ текст

    private static void text(FontRenderer f, String s, int x, int y, int color) {
        f.drawStringWithShadow(s, x, y, color);
    }

    private static void centered(FontRenderer f, String s, int cx, int y, int color) {
        f.drawStringWithShadow(s, cx - f.getStringWidth(s) / 2f, y, color);
    }

    // ------------------------------------------------------------------ реплей

    /** Во время показа: мигающая метка «ПОВТОР», полоска прогресса и подсказка, как пропустить. */
    private void drawReplay(Minecraft mc, int w, int h, int bar, double now) {
        FontRenderer font = mc.fontRenderer;
        String title = I18n.format("hud.csv_leapfrog.replay.title");
        int x = 14;
        int y = bar + 12;
        Ui.panel(x - 6, y - 5, font.getStringWidth(title) + 30, 19);
        if (((int) (now * 2.0)) % 2 == 0) {
            Ui.fill(x, y + 1, x + 6, y + 7, 0xFFFF3B3B);
        }
        text(font, title, x + 12, y, 0xFFFFFFFF);

        int bw = Math.min(220, w / 2);
        int bx = w / 2 - bw / 2;
        int by = h - bar - 30;
        Ui.fill(bx - 1, by - 1, bx + bw + 1, by + 5, Ui.BLACK);
        Ui.fill(bx, by, bx + bw, by + 4, 0xFF303030);
        Ui.fill(bx, by, bx + (int) (bw * Replay.progress()), by + 4, 0xFFFF3B3B);
        centered(font, I18n.format("hud.csv_leapfrog.replay.skip", Keys.name(Keys.REPLAY)), w / 2, by - 13, 0xFFCCCCCC);
    }

    /** После чехарды (режим по клавише): короткая подсказка, что есть повтор. */
    private void drawReplayReady(Minecraft mc, int w, int h, double now) {
        if (!Replay.hasLast() || ClientConfig.replay.replayMode != ClientConfig.ReplayMode.MANUAL) return;
        double age = now - Replay.lastReadyAt();
        if (age < 0.0 || age > 7.0) return;
        float alpha = (float) Math.max(0.0, Math.min(1.0, (7.0 - age) / 0.8));
        FontRenderer font = mc.fontRenderer;
        String c = I18n.format("hud.csv_leapfrog.replay.ready", Keys.name(Keys.REPLAY));
        int tw = font.getStringWidth(c);
        int y = h - 86;
        Ui.panel(w / 2 - tw / 2 - 7, y - 5, tw + 14, 19);
        int col = Ui.withAlpha(0xFFFFFFFF, alpha);
        if ((col >>> 24) > 4) text(font, c, w / 2 - tw / 2, y, col);
    }

    // ------------------------------------------------------------------ фокус

    /**
     * Эффект концентрации при разбеге: холодный оттенок, затемнение по краям и линии скорости.
     * Это не чёрно-белый фильтр (настоящее обесцвечивание требует шейдера), а контрастная «ледяная» подача.
     */
    private void drawFocus(int w, int h, double now) {
        double amt = FocusFx.amount() * ClientConfig.focus.focusFx;
        if (amt <= 0.01) return;
        ClientState.Session s = ClientState.session;
        boolean flying = s != null && s.phase == ClientState.Session.Phase.FLIGHT;

        Ui.fill(0, 0, w, h, (((int) (0x34 * amt)) << 24) | 0x0A2240);

        int steps = 14;
        int sw = Math.max(2, w / 36);
        for (int i = 0; i < steps; i++) {
            float f = 1f - i / (float) steps;
            int a = (int) (0x78 * amt * f * f);
            if (a <= 0) continue;
            int col = Math.min(a, 0x7F) << 24;
            Ui.fill(i * sw, 0, (i + 1) * sw, h, col);
            Ui.fill(w - (i + 1) * sw, 0, w - i * sw, h, col);
        }

        int n = flying ? 44 : 22;
        java.util.Random r = new java.util.Random((long) (now * 16.0) * 7919L + 13L);
        float min = Math.min(w, h);
        GlStateManager.pushMatrix();
        GlStateManager.translate(w / 2f, h / 2f, 0f);
        for (int i = 0; i < n; i++) {
            float ang = r.nextFloat() * 360f;
            float r0 = min * (0.34f + 0.20f * r.nextFloat());
            float r1 = r0 + min * (0.10f + 0.30f * r.nextFloat());
            int a = (int) (0x58 * amt * (0.35 + 0.65 * r.nextFloat()) * (flying ? 1.0 : 0.6));
            if (a <= 4) continue;
            GlStateManager.pushMatrix();
            GlStateManager.rotate(ang, 0f, 0f, 1f);
            Ui.fill((int) r0, -1, (int) r1, 1, (Math.min(a, 0x7F) << 24) | 0xCFE8FF);
            GlStateManager.popMatrix();
        }
        GlStateManager.popMatrix();
    }

    // ------------------------------------------------------------------ кино

    /** Рисует чёрные полосы и виньетку, возвращает высоту верхней полосы. */
    private int drawCinema(int w, int h) {
        double a = CameraFx.cinemaAmount();
        if (a <= 0.001) return 0;
        int bar = 0;
        if (ClientConfig.camera.letterbox) {
            bar = (int) Math.round(h * 0.10 * a);
            Ui.fill(0, 0, w, bar, Ui.BLACK);
            Ui.fill(0, h - bar, w, h, Ui.BLACK);
        }
        int top = (int) (0x58 * a);
        Ui.fillGradient(0, bar, w, bar + h / 4, top << 24, 0x00000000);
        Ui.fillGradient(0, h - bar - h / 4, w, h - bar, 0x00000000, top << 24);
        return bar;
    }

    // ------------------------------------------------------------------ заход

    private void drawSession(Minecraft mc, final ClientState.Session s, int w, int h, int bar, final double now) {
        final FontRenderer font = mc.fontRenderer;
        drawHeader(font, s, w, bar);

        float scale = (float) ClientConfig.ui.hudScale;
        final QteSetup st = s.phase == ClientState.Session.Phase.QTE ? s.stage() : null;

        // Кольца по центру экрана.
        int cx = w / 2;
        int cy = (int) (h * 0.44);
        if (st != null && st.kind() == QteSetup.Kind.HANDS) {
            final double pr = Math.max(0.0, Math.min(1.25, (now - s.stageStart) / st.seconds()));
            scaled(cx, cy, scale, new Runnable() {
                public void run() {
                    Ui.ring(0, 0, pr, st, false);
                }
            });
        } else if (s.flight != null && s.flight.hop == s.hop && !s.landSent && now >= s.ringStart - 0.02
                && now <= s.flightEnd + 0.35) {
            final double pr = Math.max(0.0, Math.min(1.25, (now - s.ringStart) / s.plan.land().seconds()));
            final QteSetup land = s.plan.land();
            scaled(cx, cy, scale, new Runnable() {
                public void run() {
                    Ui.ring(0, 0, pr, land, false);
                }
            });
            centered(font, I18n.format("hud.csv_leapfrog.stage.land"), cx, cy + (int) (34 * scale), 0xFFFFFFFF);
        }

        // Панель QTE снизу.
        if (st != null) {
            int py = (int) (h * 0.66);
            scaled(cx, py, scale, new Runnable() {
                public void run() {
                    drawQtePanel(font, s, st, now);
                }
            });
        }

        drawPopups(font, s, w, h, now);
    }

    private void drawHeader(FontRenderer font, ClientState.Session s, int w, int bar) {
        String style = I18n.format(s.style == LeapStyle.V ? "hud.csv_leapfrog.style.v" : "hud.csv_leapfrog.style.o");
        String title = I18n.format("hud.csv_leapfrog.header", s.hop + 1, s.hopCount, style);
        int tw = font.getStringWidth(title);
        int y = bar + 8;
        Ui.panel(w / 2 - tw / 2 - 8, y - 4, tw + 16, 17);
        text(font, title, w / 2 - tw / 2, y, 0xFFFFFFFF);
        if (s.combo > 0) {
            centered(font, I18n.format("hud.csv_leapfrog.combo", s.combo), w / 2, y + 18, 0xFFFFD83A);
        }
    }

    private void drawQtePanel(FontRenderer font, ClientState.Session s, QteSetup st, double now) {
        boolean ring = st.kind().isRing();
        int h = ring ? 44 : 98;
        int x = -PANEL_W / 2;
        int y = 0;
        Ui.panel(x, y, PANEL_W, h);

        text(font, I18n.format(stageKey(st.kind())), x + 9, y + 8, 0xFFFFFFFF);
        String key = I18n.format("hud.csv_leapfrog.press", Keys.name(Keys.QTE));
        text(font, key, x + PANEL_W - 9 - font.getStringWidth(key), y + 8, 0xFFAAAAAA);

        int cursor = y + 22;
        if (!ring) {
            double marker = Qte.markerAt(st, now - s.stageStart);
            double angle = s.stageIdx > 0 ? s.values[0] : marker;
            double power = st.kind() == QteSetup.Kind.POWER ? marker : s.plan.power().center();
            Ui.preview(x + 10, cursor, PANEL_W - 20, 44, s.plan, angle, power);
            cursor += 56;
            Ui.bar(x + 10, cursor, PANEL_W - 20, 12, st, marker, false);
        } else {
            centered(font, I18n.format("hud.csv_leapfrog.ring_hint"), 0, cursor - 2, 0xFFCCCCCC);
        }

        // Точки стадий.
        int dotsY = y + h - 12;
        for (int i = 0; i < s.stages.size(); i++) {
            int dx = x + 10 + i * 10;
            Rating rr = s.ratings[Math.min(2, i)];
            int col = i < s.stageIdx ? Ui.zoneColor(rr == null ? Rating.OK : rr)
                    : i == s.stageIdx ? 0xFFFFFFFF : 0xFF555555;
            Ui.fill(dx - 1, dotsY - 1, dx + 6, dotsY + 6, Ui.BLACK);
            Ui.fill(dx, dotsY, dx + 5, dotsY + 5, col);
        }
    }

    private void drawPopups(FontRenderer font, ClientState.Session s, int w, int h, double now) {
        int baseY = (int) (h * 0.27);
        int i = 0;
        for (int k = s.popups.size() - 1; k >= 0 && i < 5; k--, i++) {
            ClientState.Popup p = s.popups.get(k);
            double age = now - p.at;
            if (age < 0 || age > 1.6) continue;
            float alpha = (float) Math.max(0.0, Math.min(1.0, 1.0 - (age - 1.0) / 0.6));
            int slide = (int) ((1.0 - Math.min(1.0, age / 0.15)) * 8);
            int y = baseY + i * 11 + slide - (int) (age * 6);
            int color = Ui.withAlpha(p.color, alpha);
            if ((color >>> 24) > 4) {
                centered(font, p.text, w / 2 + 110, y, color);
            }
        }
    }

    // ------------------------------------------------------------------ вне захода

    private void drawHints(Minecraft mc, int w, int h) {
        if (!ClientConfig.ui.showHints) return;
        PoseType mine = ClientState.poseOf(mc.player.getEntityId());
        boolean target = ClientEvents.hasTarget(mc);
        String leapKey = Keys.name(Keys.LEAP);
        String poseKey = Keys.name(Keys.POSE);

        List<String> lines = new ArrayList<String>();
        if (mine.active()) {
            // G ставит позу по умолчанию, Ctrl+G вторую; своя поза снимается той же комбинацией.
            // Во всех строках используются позиции %1$s…%4$s, счёт аргументов не расходится.
            PoseType def = ClientEvents.defaultPose();
            String plain = poseKey;
            String withCtrl = I18n.format("hud.csv_leapfrog.ctrl", poseKey);
            boolean onDefault = mine == def;
            lines.add(I18n.format("hud.csv_leapfrog.hint.posed", poseName(mine),
                    onDefault ? plain : withCtrl, onDefault ? withCtrl : plain, poseName(mine.next())));
            if (target) lines.add(I18n.format("hud.csv_leapfrog.hint.posed.jump", leapKey));
        } else if (target) {
            lines.add(I18n.format("hud.csv_leapfrog.hint.leap", leapKey));
        } else {
            return;
        }

        FontRenderer font = mc.fontRenderer;
        int tw = 0;
        for (String c : lines) tw = Math.max(tw, font.getStringWidth(c));
        int ph = 8 + lines.size() * 11;
        int y = h - 60 - (lines.size() - 1) * 11;
        Ui.panel(w / 2 - tw / 2 - 7, y - 5, tw + 14, ph);
        for (int i = 0; i < lines.size(); i++) {
            text(font, lines.get(i), w / 2 - tw / 2, y + i * 11, 0xFFFFFFFF);
        }
    }

    private void drawResult(Minecraft mc, int w, int bar, double now) {
        ClientState.Result r = ClientState.lastResult;
        if (r == null) return;
        double age = now - r.shownAt;
        if (age > 3.2) {
            ClientState.lastResult = null;
            return;
        }
        float alpha = (float) Math.max(0.0, Math.min(1.0, 1.0 - (age - 2.5) / 0.7));
        float pop = (float) (1.0 + 0.25 * Math.max(0.0, 1.0 - age / 0.25));

        String titleKey;
        int color;
        switch (r.reason) {
            case 0:
                titleKey = "hud.csv_leapfrog.result.clean";
                color = 0xFF55FF55;
                break;
            case 1:
                titleKey = "hud.csv_leapfrog.result.stumble";
                color = 0xFFFF5555;
                break;
            case 3:
                titleKey = "hud.csv_leapfrog.result.cancel";
                color = 0xFFFFAA00;
                break;
            default:
                titleKey = "hud.csv_leapfrog.result.abort";
                color = 0xFFAAAAAA;
        }
        FontRenderer font = mc.fontRenderer;
        String title = I18n.format(titleKey);
        String score = I18n.format("hud.csv_leapfrog.result.score", r.score, r.combo);
        int pw = Math.max(font.getStringWidth(title) * 2, font.getStringWidth(score)) + 28;
        int top = bar + 14;
        GlStateManager.pushMatrix();
        GlStateManager.translate(w / 2f, top, 0);
        GlStateManager.scale(pop, pop, 1f);
        Ui.panel(-pw / 2, 0, pw, 44);
        GlStateManager.pushMatrix();
        GlStateManager.scale(2f, 2f, 1f);
        int c1 = Ui.withAlpha(color, alpha);
        if ((c1 >>> 24) > 4) centered(font, title, 0, 6, c1);
        GlStateManager.popMatrix();
        int c2 = Ui.withAlpha(0xFFFFFFFF, alpha);
        if ((c2 >>> 24) > 4) centered(font, score, 0, 30, c2);
        GlStateManager.popMatrix();
    }

    // ------------------------------------------------------------------ утилиты

    private static void scaled(int cx, int cy, float scale, Runnable body) {
        GlStateManager.pushMatrix();
        GlStateManager.translate(cx, cy, 0);
        GlStateManager.scale(scale, scale, 1f);
        body.run();
        GlStateManager.popMatrix();
    }

    private static String poseName(PoseType t) {
        return I18n.format(t == PoseType.V ? "hud.csv_leapfrog.pose.v" : "hud.csv_leapfrog.pose.o");
    }

    private static String stageKey(QteSetup.Kind k) {
        switch (k) {
            case ANGLE:
                return "hud.csv_leapfrog.stage.angle";
            case POWER:
                return "hud.csv_leapfrog.stage.power";
            case HANDS:
                return "hud.csv_leapfrog.stage.hands";
            default:
                return "hud.csv_leapfrog.stage.land";
        }
    }
}
