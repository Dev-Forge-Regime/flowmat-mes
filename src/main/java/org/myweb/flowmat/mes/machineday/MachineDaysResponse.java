package org.myweb.flowmat.mes.machineday;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Both days included, and nothing after now (docs/machine-day.md).
 *
 * @param losses what cost the most planned time over all machines, largest first
 * @param withoutMachine steps worked on in the days whose routing names no machine, so that they are in no figure here
 */
public record MachineDaysResponse(LocalDate from, LocalDate to, List<MachineLoss> losses, List<Machine> machines, int withoutMachine) {

    public record MachineLoss(String equipmentId, String equipmentName, String kind, String reason, int times, BigDecimal minutes) {
    }

    /** {@code days}: each day by itself, earliest first. */
    public record Machine(String equipmentId, String equipmentName, Figures total, List<Day> days) {
    }

    public record Day(LocalDate day, Figures figures) {
    }

    /**
     * Times in minutes. What is counted by the clock, on dates without shifts, is always apart.
     *
     * @param plannedMinutes the shifts up to now, less planned maintenance; 0 on a day off and null when no date has shifts
     * @param maintenanceMinutes planned maintenance taken out of the shifts
     * @param runMinutes time in {@code plannedMinutes} in which a job ran and the machine was not stopped
     * @param outsideMinutes time it ran outside the planned time
     * @param unconfirmedMinutes time outside the planned time in which a job was left running and nobody pressed anything; counted nowhere
     * @param clockRunMinutes time it ran on dates without shifts
     * @param datesWithoutShifts how many dates have none
     * @param standing why it did not run in the planned time, largest first; with {@code runMinutes} they make up {@code plannedMinutes}
     * @param workedMinutes time worked on each job, added up; more than it ran when jobs overlap
     * @param standardMinutes time the routing gives for what was made, or null when it is not known for all of it
     * @param missing what keeps a figure from being known
     * @param leftOn steps begun outside the planned time that ran on for over four hours without a press; counted, but perhaps never paused
     */
    public record Figures(BigDecimal plannedMinutes, BigDecimal maintenanceMinutes, BigDecimal runMinutes, BigDecimal outsideMinutes,
                          BigDecimal unconfirmedMinutes, BigDecimal clockRunMinutes, int datesWithoutShifts, List<Loss> standing, List<Made> made,
                          BigDecimal workedMinutes, BigDecimal standardMinutes, BigDecimal availability, BigDecimal performance,
                          BigDecimal quality, BigDecimal oee, List<Missing> missing, List<String> leftOn) {
    }

    /** {@code kind}: stop, breakdown (written in the plan), pause, none (nobody recorded anything), slow or defect. */
    public record Loss(String kind, String reason, int times, BigDecimal minutes, BigDecimal clockMinutes) {
    }

    public record Made(String unit, BigDecimal good, BigDecimal defect) {
    }

    /**
     * {@code kind}: no_shifts, day_off, not_yet, not_run, nothing_made, mixed_units, or for the named steps no_standard, no_quantity (worked on and
     * nothing written down) and no_work (written down without having been worked on).
     */
    public record Missing(String kind, List<String> steps) {
    }
}
