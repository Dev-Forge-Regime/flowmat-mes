package org.myweb.flowmat.mes.machineday;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.myweb.flowmat.mes.global.Input;
import org.myweb.flowmat.mes.machineday.MachineDaysResponse.Figures;
import org.myweb.flowmat.mes.machineday.MachineDaysResponse.Loss;
import org.myweb.flowmat.mes.machineday.MachineDaysResponse.Made;
import org.myweb.flowmat.mes.machineday.MachineDaysResponse.Missing;
import org.myweb.flowmat.mes.machineday.Spans.Span;

/**
 * One machine's time, each moment of it counted once (docs/machine-day.md "How time is counted"). A stop goes before a running job, that
 * before a breakdown written in the plan, that before a pause; what is left of the planned time is time nobody recorded.
 */
final class MachineTime {
    private static final int RATE_SCALE = 4;

    private final List<StepWork> steps;
    private final Instant now;
    /** Planned time on dates with shifts, also after now. */
    private final Spans shifts;
    private final Spans maintenance;
    private final Spans open;
    private final Spans run;
    private final Spans unconfirmed;
    private final Map<StepWork, Spans> worked = new LinkedHashMap<>();
    private final Map<StepWork, Spans> leftOn = new LinkedHashMap<>();
    private final List<Standing> standing = new ArrayList<>();

    /** A time the machine stood still and why. */
    private record Standing(String kind, String reasonId, String reason, Spans time) {
    }

    record Stop(String reasonId, String reason, Instant from, Instant to) {
    }

    /**
     * @param shifts the shifts on dates that have them, and {@code open} the whole of the dates that have none; both reach well beyond the days
     *     asked for, so that a run is judged by the whole of the night it runs into
     * @param maintenance downtime planned ahead
     * @param breakdowns breakdowns written in the plan
     */
    MachineTime(Spans reach, Spans shifts, Spans open, Spans maintenance, Spans breakdowns, List<Stop> stops, List<StepWork> steps, Instant now) {
        this.steps = steps;
        this.now = now;
        Spans known = shifts.less(open);
        this.maintenance = known.within(maintenance);
        this.shifts = known.less(maintenance);
        this.open = open.less(maintenance);
        Spans planned = this.shifts.and(this.open);
        Spans outside = reach.less(planned);
        Spans stopped = Spans.union(stops.stream().map(one -> Spans.of(one.from(), one.to())).toList());
        steps.forEach(one -> worked.put(one, one.worked(planned, outside).less(stopped)));
        steps.forEach(one -> leftOn.put(one, one.leftOn(outside).less(stopped)));
        run = Spans.union(worked.values());
        unconfirmed = Spans.union(steps.stream().map(StepWork::ran).toList()).less(stopped).less(run);

        Spans left = planned.within(Instant.MIN, now);
        for (Stop one : stops) {
            standing.add(new Standing("stop", one.reasonId(), one.reason(), Spans.of(one.from(), one.to()).within(left)));
        }
        left = left.less(stopped).less(run);
        for (Span one : breakdowns.all()) {
            standing.add(new Standing("breakdown", null, null, Spans.of(one.from(), one.to()).within(left)));
        }
        left = left.less(breakdowns);
        // Of several pauses at once the last one says why the machine stands.
        for (StepWork.Pause one : steps.stream().flatMap(step -> step.pauses.stream()).sorted(Comparator.comparing(StepWork.Pause::from).reversed()).toList()) {
            Spans time = Spans.of(one.from(), one.to());
            standing.add(new Standing("pause", one.reasonId(), one.reasonName(), time.within(left)));
            left = left.less(time);
        }
        // Without shifts nobody can say that it should have run.
        left.within(this.shifts).all().forEach(one -> standing.add(new Standing("none", null, null, Spans.of(one.from(), one.to()))));
    }

    /** Whether anything was recorded on it in [from, to). */
    boolean used(Instant from, Instant to) {
        return !run.within(from, to).isEmpty() || !unconfirmed.within(from, to).isEmpty()
            || standing.stream().anyMatch(one -> "stop".equals(one.kind()) && !one.time().within(from, to).isEmpty())
            || steps.stream().map(one -> one.madeIn(from, to)).anyMatch(one -> one.good().add(one.defect()).signum() != 0);
    }

    Figures figures(Instant from, Instant until, int datesWithoutShifts) {
        Instant to = until.isBefore(now) ? until : now;
        long planned = shifts.within(from, to).seconds();
        long ran = run.within(shifts).within(from, to).seconds();
        boolean hasShifts = !shifts.within(from, until).isEmpty();
        boolean known = hasShifts || open.within(from, until).isEmpty();
        List<Missing> missing = new ArrayList<>();
        if (!known) {
            missing.add(new Missing("no_shifts", List.of()));
        } else if (planned == 0) {
            missing.add(new Missing(hasShifts ? "not_yet" : "day_off", List.of()));
        }

        Map<String, BigDecimal[]> byUnit = new LinkedHashMap<>();
        List<String> noStandard = new ArrayList<>();
        List<String> noQuantity = new ArrayList<>();
        List<String> noWork = new ArrayList<>();
        BigDecimal standard = BigDecimal.ZERO;
        long work = 0;
        for (StepWork one : steps) {
            StepWork.Made made = one.madeIn(from, until);
            BigDecimal pieces = made.good().add(made.defect());
            long seconds = worked.get(one).within(from, to).seconds();
            if (seconds == 0 && pieces.signum() == 0) {
                continue;
            }
            work += seconds;
            String name = one.about.jobNo() + "번 " + one.about.stepName();
            if (pieces.signum() == 0) {
                noQuantity.add(name);
            } else {
                BigDecimal[] sums = byUnit.computeIfAbsent(one.about.unit(), unit -> new BigDecimal[] {BigDecimal.ZERO, BigDecimal.ZERO});
                sums[0] = sums[0].add(made.good());
                sums[1] = sums[1].add(made.defect());
            }
            if (seconds == 0) {
                noWork.add(name);
            }
            if (one.about.runMinutes().signum() == 0) {
                noStandard.add(name);
            }
            standard = standard.add(one.about.runMinutes().multiply(pieces).divide(one.about.baseQuantity(), 6, RoundingMode.HALF_UP));
            if (one.begunIn(from, until)) {
                standard = standard.add(one.about.setupMinutes());
            }
        }
        if (work == 0) {
            missing.add(new Missing("not_run", List.of()));
        }
        if (byUnit.isEmpty()) {
            missing.add(new Missing("nothing_made", List.of()));
        } else if (byUnit.size() > 1) {
            missing.add(new Missing("mixed_units", List.of()));
        }
        name(missing, "no_standard", noStandard);
        name(missing, "no_quantity", noQuantity);
        name(missing, "no_work", noWork);
        boolean comparable = work > 0 && noStandard.isEmpty() && noQuantity.isEmpty() && noWork.isEmpty();

        BigDecimal availability = planned == 0 ? null : rate(BigDecimal.valueOf(ran), BigDecimal.valueOf(planned));
        BigDecimal performance = comparable ? rate(standard.multiply(BigDecimal.valueOf(60)), BigDecimal.valueOf(work)) : null;
        BigDecimal quality = byUnit.size() != 1 ? null : byUnit.values().stream().map(one -> rate(one[0], one[0].add(one[1]))).findFirst().orElseThrow();
        BigDecimal oee = availability == null || performance == null || quality == null ? null
            : availability.multiply(performance).multiply(quality).setScale(RATE_SCALE, RoundingMode.HALF_UP);
        return new Figures(known ? minutes(planned) : null, minutes(maintenance.within(from, to).seconds()), minutes(ran),
            minutes(run.less(shifts).less(open).within(from, to).seconds()), minutes(unconfirmed.within(from, to).seconds()),
            minutes(run.within(open).within(from, to).seconds()), datesWithoutShifts, standing(from, to),
            byUnit.entrySet().stream().map(one -> new Made(one.getKey(), Input.plain(one.getValue()[0]), Input.plain(one.getValue()[1]))).toList(),
            minutes(work), noStandard.isEmpty() && !byUnit.isEmpty() ? Input.plain(standard.setScale(1, RoundingMode.HALF_UP)) : null,
            Input.plain(availability), Input.plain(performance), Input.plain(quality), Input.plain(oee), missing,
            steps.stream().filter(one -> !leftOn.get(one).within(from, to).isEmpty()).map(one -> one.about.jobNo() + "번 " + one.about.stepName()).toList());
    }

    /** As the time it stood, and the planned time lost to running slower than the standard and to defective pieces, where that is known. */
    static List<Loss> losses(Figures of) {
        List<Loss> all = new ArrayList<>(of.standing());
        if (of.performance() != null) {
            BigDecimal slow = of.runMinutes().multiply(BigDecimal.ONE.subtract(of.performance()).max(BigDecimal.ZERO));
            all.add(new Loss("slow", null, 0, Input.plain(slow.setScale(1, RoundingMode.HALF_UP)), BigDecimal.ZERO));
            if (of.quality() != null) {
                BigDecimal defect = of.runMinutes().multiply(of.performance().min(BigDecimal.ONE)).multiply(BigDecimal.ONE.subtract(of.quality()));
                all.add(new Loss("defect", null, 0, Input.plain(defect.setScale(1, RoundingMode.HALF_UP)), BigDecimal.ZERO));
            }
        }
        return all.stream().filter(one -> one.minutes().signum() > 0).toList();
    }

    private record Why(String kind, String reasonId) {
    }

    private List<Loss> standing(Instant from, Instant to) {
        Map<Why, List<Standing>> byReason = new LinkedHashMap<>();
        standing.stream().filter(one -> !one.time().within(from, to).isEmpty())
            .forEach(one -> byReason.computeIfAbsent(new Why(one.kind(), one.reasonId()), why -> new ArrayList<>()).add(one));
        return byReason.values().stream().map(some -> new Loss(some.getFirst().kind(), some.getFirst().reason(), some.size(),
                minutes(some.stream().mapToLong(one -> one.time().within(shifts).within(from, to).seconds()).sum()),
                minutes(some.stream().mapToLong(one -> one.time().within(open).within(from, to).seconds()).sum())))
            .sorted(Comparator.comparing(Loss::minutes).thenComparing(Loss::clockMinutes).reversed()
                .thenComparing(one -> Objects.requireNonNullElse(one.reason(), ""))).toList();
    }

    private static void name(List<Missing> missing, String kind, List<String> steps) {
        if (!steps.isEmpty()) {
            missing.add(new Missing(kind, steps));
        }
    }

    private static BigDecimal rate(BigDecimal part, BigDecimal whole) {
        return part.divide(whole, RATE_SCALE, RoundingMode.HALF_UP);
    }

    private static BigDecimal minutes(long seconds) {
        return Input.plain(BigDecimal.valueOf(seconds).divide(BigDecimal.valueOf(60), 1, RoundingMode.HALF_UP));
    }
}
