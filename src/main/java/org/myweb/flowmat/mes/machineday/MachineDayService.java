package org.myweb.flowmat.mes.machineday;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.myweb.flowmat.mes.equipment.application.EquipmentScheduleService;
import org.myweb.flowmat.mes.equipment.application.publicapi.EquipmentSlot;
import org.myweb.flowmat.mes.equipment.domain.entity.Equipment;
import org.myweb.flowmat.mes.equipment.domain.entity.EquipmentDowntime;
import org.myweb.flowmat.mes.equipment.repository.EquipmentRepository;
import org.myweb.flowmat.mes.global.Input;
import org.myweb.flowmat.mes.identity.ProjectAccess;
import org.myweb.flowmat.mes.machineday.MachineDaysResponse.Day;
import org.myweb.flowmat.mes.machineday.MachineDaysResponse.Figures;
import org.myweb.flowmat.mes.machineday.MachineDaysResponse.Machine;
import org.myweb.flowmat.mes.machineday.MachineDaysResponse.MachineLoss;
import org.myweb.flowmat.mes.machineday.StepPresses.Press;
import org.myweb.flowmat.mes.project.ProjectCalendar;
import org.myweb.flowmat.mes.reason.Reason;
import org.myweb.flowmat.mes.reason.ReasonRepository;
import org.myweb.flowmat.mes.stop.EquipmentStop;
import org.myweb.flowmat.mes.stop.EquipmentStopRepository;
import org.springframework.stereotype.Service;

/** What each machine did with its planned time, day by day (docs/machine-day.md). Reads only. */
@Service
@RequiredArgsConstructor
public class MachineDayService {
    private static final int LONGEST_DAYS = 92;
    /** How far around the days the calendar is read: longer than the longest run of days off. */
    private static final Duration AROUND = Duration.ofDays(14);

    private final EquipmentRepository equipment;
    private final EquipmentScheduleService schedules;
    private final EquipmentStopRepository stops;
    private final ReasonRepository reasons;
    private final StepPresses presses;
    private final ProjectCalendar calendar;
    private final ProjectAccess access;

    /** The days from {@code from} to {@code to}, today when none are given. */
    public MachineDaysResponse list(String projectId, LocalDate from, LocalDate to) {
        access.requireRead(projectId);
        calendar.prepareDays(projectId);
        ZoneId zone = calendar.zone(projectId);
        LocalDate today = calendar.today(projectId);
        LocalDate last = to == null ? today : to;
        LocalDate first = from == null ? last : from;
        if (last.isBefore(first) || !first.plusDays(LONGEST_DAYS).isAfter(last)) {
            throw Input.bad("기간은 하루부터 " + LONGEST_DAYS + "일까지입니다.");
        }
        Instant now = Instant.now();
        OffsetDateTime start = first.atStartOfDay(zone).toOffsetDateTime();
        OffsetDateTime end = last.plusDays(1).atStartOfDay(zone).toOffsetDateTime();

        List<StepWork> steps = presses.find(projectId, start, end).stream()
            .collect(Collectors.groupingBy(Press::jobStepId, LinkedHashMap::new, Collectors.toList())).values().stream()
            .map(some -> new StepWork(some, now)).toList();
        Map<String, List<StepWork>> stepsOf = steps.stream().filter(one -> one.about.equipmentId() != null)
            .collect(Collectors.groupingBy(one -> one.about.equipmentId()));
        Map<String, List<MachineTime.Stop>> stopsOf = stops(projectId, start, end, now);
        List<Equipment> all = equipment.findAllByProjectIdAndDeletedYnOrderByCreatedAtDesc(projectId, "N");
        OffsetDateTime wideStart = start.minus(AROUND);
        OffsetDateTime wideEnd = end.plus(AROUND);
        EquipmentScheduleService.Plans plans = schedules.plans(projectId, all.stream().map(Equipment::getEquipmentId).toList(), wideStart, wideEnd);

        List<LocalDate> days = first.datesUntil(last.plusDays(1)).filter(day -> !day.isAfter(today)).toList();
        List<Machine> machines = new ArrayList<>();
        for (Equipment one : all) {
            EquipmentScheduleService.WorkingHours hours = plans.workingHours(one, wideStart, wideEnd);
            Spans open = spans(hours.open());
            List<EquipmentDowntime> down = plans.downtimes(one);
            MachineTime time = new MachineTime(Spans.of(wideStart.toInstant(), wideEnd.toInstant()), spans(hours.shifts()), open,
                downtime(down, false), downtime(down, true), stopsOf.getOrDefault(one.getEquipmentId(), List.of()),
                stepsOf.getOrDefault(one.getEquipmentId(), List.of()), now);
            if ("inactive".equals(one.getEquipmentStatus()) && !time.used(start.toInstant(), end.toInstant())) {
                continue;
            }
            List<Day> each = days.stream().map(day -> {
                Instant dayStart = day.atStartOfDay(zone).toInstant();
                Instant dayEnd = day.plusDays(1).atStartOfDay(zone).toInstant();
                return new Day(day, time.figures(dayStart, dayEnd, open.within(dayStart, dayEnd).isEmpty() ? 0 : 1));
            }).toList();
            Figures total = time.figures(start.toInstant(), end.toInstant(), each.stream().mapToInt(day -> day.figures().datesWithoutShifts()).sum());
            machines.add(new Machine(one.getEquipmentId(), one.getEquipmentName(), total, each));
        }
        machines.sort(Comparator.comparing(Machine::equipmentName).thenComparing(Machine::equipmentId));
        List<MachineLoss> losses = machines.stream().flatMap(one -> MachineTime.losses(one.total()).stream().map(loss -> new MachineLoss(
                one.equipmentId(), one.equipmentName(), loss.kind(), loss.reason(), loss.times(), loss.minutes())))
            .sorted(Comparator.comparing(MachineLoss::minutes).reversed().thenComparing(MachineLoss::equipmentName)).toList();
        int withoutMachine = (int) steps.stream().filter(one -> one.about.equipmentId() == null
            && !one.ran().within(start.toInstant(), end.toInstant()).isEmpty()).count();
        return new MachineDaysResponse(first, last, losses, machines, withoutMachine);
    }

    private Map<String, List<MachineTime.Stop>> stops(String projectId, OffsetDateTime from, OffsetDateTime to, Instant now) {
        List<EquipmentStop> found = stops.findIn(projectId, from, to).stream().filter(one -> one.getCancelledAt() == null).toList();
        Map<String, String> names = reasons.findAllById(found.stream().map(EquipmentStop::getReasonId).filter(Objects::nonNull).distinct().toList())
            .stream().collect(Collectors.toMap(Reason::getReasonId, Reason::getReasonName));
        return found.stream().collect(Collectors.groupingBy(EquipmentStop::getEquipmentId, Collectors.mapping(one -> new MachineTime.Stop(
            one.getReasonId(), one.getReasonId() == null ? null : names.get(one.getReasonId()), one.getStartedAt().toInstant(),
            one.getEndedAt() == null ? now : one.getEndedAt().toInstant()), Collectors.toList())));
    }

    private static Spans downtime(List<EquipmentDowntime> some, boolean breakdowns) {
        return Spans.union(some.stream().filter(one -> breakdowns == "breakdown".equals(one.getDowntimeType()))
            .map(one -> Spans.of(one.getStartsAt().toInstant(), one.getEndsAt().toInstant())).toList());
    }

    private static Spans spans(Collection<EquipmentSlot> some) {
        return Spans.union(some.stream().map(one -> Spans.of(one.start().toInstant(), one.end().toInstant())).toList());
    }
}
