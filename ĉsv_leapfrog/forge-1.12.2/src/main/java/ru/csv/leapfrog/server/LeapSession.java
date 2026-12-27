package ru.csv.leapfrog.server;

import net.minecraft.util.math.Vec3d;
import ru.csv.leapfrog.core.LeapOutcome;
import ru.csv.leapfrog.core.LeapPlan;
import ru.csv.leapfrog.core.LeapRules;
import ru.csv.leapfrog.core.LeapStyle;
import ru.csv.leapfrog.core.PoseType;
import ru.csv.leapfrog.core.Rating;

import java.util.List;
import java.util.UUID;

/** Состояние одного захода прыгающего через цепочку стоящих. Живёт только на сервере. */
final class LeapSession {
    enum Phase {AWAIT_QTE, FLIGHT, AWAIT_LAND}

    final int id;
    final UUID leaper;
    final LeapStyle style;
    /** Режим фокуса (слоу-мо у прыгающего): включён при разбеге. */
    final boolean focus;
    /** Во сколько раз сервер ждёт дольше обычного: клиент в фокусе идёт медленнее. */
    final double timeScale;
    /** Стоящие в порядке прыжков. */
    final List<UUID> bases;
    /** Дистанции всех кандидатов вдоль направления прыжка (по возрастанию) и индексы выбранных в цепочке. */
    final double[] along;
    final List<Integer> chain;
    final Vec3d origin;
    final Vec3d dir;

    int hop;
    Phase phase = Phase.AWAIT_QTE;
    long phaseStart;
    int qteTimeoutTicks;

    LeapPlan plan;
    LeapOutcome outcome;
    long flightEnd;
    boolean landReceived;
    double landValue;

    /** Поза последнего стоящего, через которого прыгаем: в такую встаём в конце, даже если он уже встал после прыжка. */
    PoseType lastBasePose;

    int combo;
    int score;
    Rating lastLand;
    int lastLandOrdinal = -1;
    /** Оценки QTE текущего прыжка до приземления (для опыта). */
    Rating[] ratedBeforeLand = new Rating[0];

    LeapSession(int id, UUID leaper, LeapStyle style, List<UUID> bases, double[] along, List<Integer> chain,
                Vec3d origin, Vec3d dir) {
        this.id = id;
        this.leaper = leaper;
        this.style = style;
        this.focus = style == LeapStyle.V;
        this.timeScale = LeapRules.timeScale(style);
        this.bases = bases;
        this.along = along;
        this.chain = chain;
        this.origin = origin;
        this.dir = dir;
    }
}
