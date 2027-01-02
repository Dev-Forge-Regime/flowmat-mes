package org.myweb.flowmat.mes.machineday;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.myweb.flowmat.mes.machineday.MachineDaysResponse.Figures;
import org.myweb.flowmat.mes.machineday.StepPresses.Press;

/** How time is counted, with a clock of its own: shifts 09:00-12:00 and 13:00-18:00 on the 4th to the 6th, seen from the 20th. */
class MachineTimeTest {
    private static final Instant LATER = at(20, "00:00");
    private final List<Spans> shifts = new ArrayList<>(List.of(hours(4, "09:00", "12:00"), hours(4, "13:00", "18:00"), hours(5, "09:00", "12:00"),
        hours(5, "13:00", "18:00"), hours(6, "09:00", "12:00"), hours(6, "13:00", "18:00")));
    private final List<MachineTime.Stop> stops = new ArrayList<>();
    private final List<StepWork> steps = new ArrayList<>();
    private Spans open = Spans.NONE;
    private Spans maintenance = Spans.NONE;
    private Spans breakdowns = Spans.NONE;
    private Instant now = LATER;

    private static Instant at(int day, String time) {
        return OffsetDateTime.parse("2026-05-%02dT%s:00+09:00".formatted(day, time)).toInstant();
    }

    private static Spans hours(int day, String from, String to) {
        return Spans.of(at(day, from), at(day, to));
    }

    /** One minute for a piece, unless {@code standard} says otherwise. Presses: "4 09:00 start", "4 12:00 report 30 2", "4 15:00 pause 0 0 why". */
    private void stepOf(int job, String unit, String standard, String setup, String... presses) {
        steps.add(new StepWork(java.util.Arrays.stream(presses).map(one -> {
            String[] part = one.split(" ");
            return new Press("s" + job, job, "절단", unit, "m", new BigDecimal(setup), new BigDecimal(standard), BigDecimal.ONE, null, part[2],
                new BigDecimal(part.length > 3 ? part[3] : "0"), new BigDecimal(part.length > 4 ? part[4] : "0"),
                part.length > 5 ? part[5] : null, part.length > 5 ? part[5] : null,
                OffsetDateTime.parse("2026-05-%02dT%s:00+09:00".formatted(Integer.parseInt(part[0]), part[1])));
        }).toList(), now));
    }

    private void step(int job, String... presses) {
        stepOf(job, "EA", "1", "0", presses);
    }

    private void stop(int day, String from, String to, String why) {
        stops.add(new MachineTime.Stop(why, why, at(day, from), at(day, to)));
    }

    private MachineTime time() {
        return new MachineTime(Spans.of(at(1, "00:00"), at(25, "00:00")), Spans.union(shifts), open, maintenance, breakdowns, stops, steps, now);
    }

    private Figures day(int day) {
        return time().figures(at(day, "00:00"), at(day + 1, "00:00"), 0);
    }

    private static String standing(Figures of) {
        return String.join(", ", of.standing().stream().map(one -> one.kind() + (one.reason() == null ? "" : " " + one.reason()) + " "
            + one.minutes().toPlainString() + "x" + one.times()).toList());
    }

    private static List<String> missing(Figures of) {
        return of.missing().stream().map(one -> one.kind() + one.steps()).toList();
    }

    @Test
    void aDayIsMadeUpOfItsPartsAndTheRatesFollowFromThem() {
        // 08:00 planned. Ran 09-12 and 14-17, paused 13-14, stopped 15-16, nothing said 17-18.
        stepOf(1, "EA", "1", "20", "4 09:00 start", "4 12:00 pause 0 0 자재", "4 14:00 start", "4 17:00 finish 180 20");
        stop(4, "15:00", "16:00", "고장");
        Figures of = day(4);
        assertThat(of.plannedMinutes()).isEqualByComparingTo("480");
        assertThat(of.runMinutes()).isEqualByComparingTo("300");
        assertThat(standing(of)).isEqualTo("none 60x1, stop 고장 60x1, pause 자재 60x1");
        assertThat(of.availability()).isEqualByComparingTo("0.625");
        // 200 pieces of a minute and 20 minutes of setup in 300 minutes.
        assertThat(of.standardMinutes()).isEqualByComparingTo("220");
        assertThat(of.performance()).isEqualByComparingTo("0.7333");
        assertThat(of.quality()).isEqualByComparingTo("0.9");
        assertThat(of.oee()).isEqualByComparingTo("0.4125");
        assertThat(of.missing()).isEmpty();
        // What was lost and the time the good pieces take make up the planned time.
        BigDecimal lost = MachineTime.losses(of).stream().map(MachineDaysResponse.Loss::minutes).reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(lost.doubleValue()).isCloseTo(480 * (1 - 0.4125), org.assertj.core.data.Offset.offset(0.2));
    }

    @Test
    void overlappingJobsCountOnceForTheMachineAndEachForItsOwnPace() {
        step(1, "4 09:00 start", "4 12:00 finish 180");
        step(2, "4 10:00 start", "4 12:00 pause", "4 13:00 start", "4 14:00 finish 180");
        Figures of = day(4);
        assertThat(of.runMinutes()).isEqualByComparingTo("240");
        assertThat(of.workedMinutes()).isEqualByComparingTo("360");
        // Two jobs at once do not make a machine twice as fast as the standard.
        assertThat(of.performance()).isEqualByComparingTo("1");
        assertThat(standing(of)).isEqualTo("none 240x1");
    }

    @Test
    void aStopGoesBeforeAPauseAndARunningJobAndAPauseOfOneJobIsNoneWhileAnotherRuns() {
        step(1, "4 09:00 start", "4 10:00 pause 0 0 휴식", "4 12:00 start", "4 13:00 finish 60");
        step(2, "4 11:00 start", "4 11:30 finish 30");
        stop(4, "10:15", "10:30", "고장");
        stop(4, "11:10", "11:20", "정비");
        Figures of = day(4);
        // Paused 10-12 less the stop and the other job; the job ran on through the second stop.
        assertThat(standing(of)).isEqualTo("none 300x1, pause 휴식 75x1, stop 고장 15x1, stop 정비 10x1");
        assertThat(of.runMinutes()).isEqualByComparingTo("80");
    }

    @Test
    void ofTwoPausesAtOnceTheLastOneCounts() {
        step(1, "4 09:00 start", "4 10:00 pause 0 0 먼저", "4 18:00 finish 60");
        step(2, "4 09:00 start", "4 11:00 pause 0 0 나중", "4 18:00 finish 120");
        assertThat(standing(day(4))).isEqualTo("pause 나중 360x1");
    }

    @Test
    void outsideTheShiftsOnlyAPressShowsThatSomebodyWorked() {
        // Nobody pressed at lunch, and then overtime to 20:00.
        step(1, "4 09:00 start", "4 20:00 finish 600");
        Figures of = day(4);
        assertThat(of.runMinutes()).isEqualByComparingTo("480");
        assertThat(of.outsideMinutes()).isEqualByComparingTo("120");
        assertThat(of.unconfirmedMinutes()).isEqualByComparingTo("60");
        // Overtime makes no more of the planned time, and its pieces are measured against all the time worked.
        assertThat(of.availability()).isEqualByComparingTo("1");
        assertThat(of.performance()).isEqualByComparingTo("1");

        steps.clear();
        step(1, "4 07:00 start", "4 09:00 report 10", "4 19:00 report 10", "5 10:00 finish 10");
        of = day(4);
        assertThat(of.outsideMinutes()).isEqualByComparingTo("180");
        // Lunch and from the last press until midnight; the next day from midnight until the shift.
        assertThat(of.unconfirmedMinutes()).isEqualByComparingTo("360");
        assertThat(day(5).unconfirmedMinutes()).isEqualByComparingTo("540");
        assertThat(day(5).runMinutes()).isEqualByComparingTo("60");
    }

    @Test
    void aJobBegunAfterTheShiftAndNeverPausedIsCountedAndPointedOut() {
        step(1, "4 19:00 start", "4 20:00 report 60", "5 10:00 finish 60");
        Figures of = day(4);
        assertThat(of.outsideMinutes()).isEqualByComparingTo("300");
        assertThat(of.leftOn()).containsExactly("1번 절단");
        assertThat(day(5).leftOn()).containsExactly("1번 절단");
        assertThat(day(6).leftOn()).isEmpty();

        // Overtime that was ended, an early start, and a job left on since the shift, which is not counted anyway.
        steps.clear();
        step(2, "4 18:00 start", "4 23:30 finish 60");
        step(3, "5 07:00 start", "5 12:00 pause");
        step(4, "5 17:00 start", "6 10:00 finish 60");
        assertThat(day(4).leftOn()).isEmpty();
        assertThat(day(5).leftOn()).isEmpty();
        assertThat(day(6).leftOn()).isEmpty();
    }

    @Test
    void aNightShiftIsSplitAtMidnight() {
        shifts.clear();
        shifts.add(Spans.of(at(4, "22:00"), at(5, "06:00")));
        step(1, "4 22:00 start", "4 23:30 report 90", "5 02:00 pause 0 0 자재", "5 04:00 start", "5 06:00 finish 270");
        stop(4, "23:30", "23:45", "고장");
        Figures first = day(4);
        Figures second = day(5);
        assertThat(first.plannedMinutes()).isEqualByComparingTo("120");
        assertThat(first.runMinutes()).isEqualByComparingTo("105");
        assertThat(second.plannedMinutes()).isEqualByComparingTo("360");
        assertThat(second.runMinutes()).isEqualByComparingTo("240");
        assertThat(standing(second)).isEqualTo("pause 자재 120x1");
        // Pieces count on the day they were written down.
        assertThat(first.made().getFirst().good()).isEqualByComparingTo("90");
        Figures both = time().figures(at(4, "00:00"), at(6, "00:00"), 0);
        assertThat(both.runMinutes()).isEqualByComparingTo("345");
        assertThat(both.plannedMinutes()).isEqualByComparingTo("480");
    }

    @Test
    void aRunningJobAndThePlanCountUpToNow() {
        now = at(5, "11:00");
        step(1, "5 09:30 start", "5 10:30 report 60");
        Figures of = day(5);
        assertThat(of.plannedMinutes()).isEqualByComparingTo("120");
        assertThat(of.runMinutes()).isEqualByComparingTo("90");
        assertThat(standing(of)).isEqualTo("none 30x1");
        assertThat(of.performance()).isEqualByComparingTo("0.6667");
        assertThat(missing(day(6))).containsExactly("not_yet[]", "not_run[]", "nothing_made[]");

        // Left running into lunch: now is no press.
        now = at(5, "12:40");
        steps.clear();
        step(1, "5 09:30 start", "5 10:30 report 60");
        of = day(5);
        assertThat(of.outsideMinutes()).isZero();
        assertThat(of.unconfirmedMinutes()).isEqualByComparingTo("40");
    }

    @Test
    void aDayOffHasNoAvailabilityAndWorkOnItIsOutside() {
        step(1, "9 10:00 start", "9 12:00 finish 120");
        Figures of = day(9);
        assertThat(of.plannedMinutes()).isZero();
        assertThat(of.availability()).isNull();
        assertThat(of.oee()).isNull();
        assertThat(of.outsideMinutes()).isEqualByComparingTo("120");
        assertThat(of.performance()).isEqualByComparingTo("1");
        assertThat(of.standing()).isEmpty();
        assertThat(missing(of)).containsExactly("day_off[]");
    }

    @Test
    void withoutShiftsTimeIsCountedByTheClockAndApart() {
        shifts.clear();
        open = Spans.of(at(1, "00:00"), at(25, "00:00"));
        step(1, "4 10:00 start", "4 12:00 pause 0 0 자재", "4 13:00 start", "4 14:00 finish 180");
        stop(4, "15:00", "16:00", "고장");
        Figures of = day(4);
        assertThat(of.plannedMinutes()).isNull();
        assertThat(of.availability()).isNull();
        assertThat(of.oee()).isNull();
        assertThat(of.runMinutes()).isZero();
        assertThat(of.clockRunMinutes()).isEqualByComparingTo("180");
        assertThat(of.performance()).isEqualByComparingTo("1");
        assertThat(of.standing()).allSatisfy(one -> {
            assertThat(one.minutes()).isZero();
            assertThat(one.clockMinutes()).isEqualByComparingTo("60");
        }).hasSize(2);
        assertThat(missing(of)).containsExactly("no_shifts[]");
        assertThat(MachineTime.losses(of)).isEmpty();
    }

    @Test
    void whatIsNotKnownIsLeftOutAndNamed() {
        // Only a setup time: what a piece should take is not known.
        stepOf(1, "EA", "0", "15", "4 09:00 start", "4 10:00 finish 10 10");
        Figures of = day(4);
        assertThat(of.performance()).isNull();
        assertThat(of.standardMinutes()).isNull();
        assertThat(of.oee()).isNull();
        assertThat(of.quality()).isEqualByComparingTo("0.5");
        assertThat(missing(of)).containsExactly("no_standard[1번 절단]");
        assertThat(MachineTime.losses(of)).extracting(MachineDaysResponse.Loss::kind).containsOnly("none");

        // Worked on one day and written down on the next without working: neither day has a pace, both together do.
        steps.clear();
        step(2, "4 09:00 start", "4 11:00 pause", "5 09:00 finish 60");
        assertThat(missing(day(4))).containsExactly("nothing_made[]", "no_quantity[2번 절단]");
        assertThat(missing(day(5))).containsExactly("not_run[]", "no_work[2번 절단]");
        assertThat(time().figures(at(4, "00:00"), at(6, "00:00"), 0).performance()).isEqualByComparingTo("0.5");

        // Pieces and kilograms do not add up.
        stepOf(3, "kg", "1", "0", "4 13:00 start", "4 14:00 finish 60");
        of = time().figures(at(4, "00:00"), at(6, "00:00"), 0);
        assertThat(of.quality()).isNull();
        assertThat(of.made()).hasSize(2);
        assertThat(missing(of)).containsExactly("mixed_units[]");
    }

    @Test
    void fasterThanTheStandardIsShownAsItIs() {
        step(1, "4 09:00 start", "4 10:00 finish 90");
        assertThat(day(4).performance()).isEqualByComparingTo("1.5");
        assertThat(MachineTime.losses(day(4))).extracting(MachineDaysResponse.Loss::kind).containsExactly("none");
    }

    @Test
    void aCorrectionCountsOnTheDayOfWhatItCorrects() {
        step(1, "4 09:00 start", "4 12:00 pause", "4 12:00 report 100", "5 09:00 start", "5 10:00 report 10", "5 10:30 correct -30 5", "5 11:00 finish 0");
        assertThat(day(4).made().getFirst().good()).isEqualByComparingTo("80");
        assertThat(day(5).made().getFirst().good()).isZero();
        assertThat(day(5).made().getFirst().defect()).isEqualByComparingTo("5");
    }

    @Test
    void plannedMaintenanceIsTakenOutAndABreakdownWrittenInThePlanIsNot() {
        maintenance = hours(4, "09:00", "10:00");
        breakdowns = hours(4, "10:00", "12:00");
        step(1, "4 11:00 start", "4 12:00 finish 60");
        stop(4, "09:30", "10:30", "고장");
        Figures of = day(4);
        assertThat(of.plannedMinutes()).isEqualByComparingTo("420");
        assertThat(of.maintenanceMinutes()).isEqualByComparingTo("60");
        // Half of the stop falls into the maintenance; the breakdown was over when the job ran.
        assertThat(standing(of)).isEqualTo("none 300x1, breakdown 30x1, stop 고장 30x1");
    }
}
