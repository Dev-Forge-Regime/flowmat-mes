package org.myweb.flowmat.mes.worktime;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.myweb.flowmat.mes.equipment.application.EquipmentScheduleService;
import org.myweb.flowmat.mes.equipment.domain.entity.Equipment;
import org.myweb.flowmat.mes.equipment.repository.EquipmentRepository;
import org.myweb.flowmat.mes.project.ProjectCalendar;
import org.myweb.flowmat.mes.workforce.application.publicapi.WorkerCalendarQuery;
import org.myweb.flowmat.mes.workforce.application.publicapi.WorkerTime;
import org.springframework.stereotype.Component;

/**
 * How much of a pause or a stop was time when work would have been done (docs/jobs.md "Which hours count"): the machine's shifts when it
 * has any, else the person's, else the clock. Nights, breaks between shifts, holidays and the person's days off are left out. Planned
 * downtime is not: the same breakdown is often written down as both.
 */
@Component
@RequiredArgsConstructor
public class WorkingTimes {
    /** Longer ones are forgotten; they are counted up to here. */
    private static final Duration LONGEST = Duration.ofDays(366);

    private final EquipmentRepository equipment;
    private final EquipmentScheduleService schedules;
    private final WorkerCalendarQuery workers;
    private final ProjectCalendar calendar;

    /** @param equipmentId null when no machine is known. @param userId null when no person's shifts are to be used */
    public record Stretch(String equipmentId, String userId, OffsetDateTime from, OffsetDateTime to) {
    }

    /** One answer for each, in the same order. No access check; callers check it. */
    public List<CountedTime> count(String projectId, List<Stretch> some) {
        calendar.prepareDays(projectId);
        List<Stretch> all = some.stream().map(one -> one.to().isAfter(one.from().plus(LONGEST))
            ? new Stretch(one.equipmentId(), one.userId(), one.from(), one.from().plus(LONGEST)) : one).toList();
        CountedTime[] found = new CountedTime[all.size()];
        byMachine(projectId, all, found);
        byPerson(projectId, all, found);
        List<CountedTime> counted = new ArrayList<>();
        for (int i = 0; i < found.length; i++) {
            long clock = seconds(all.get(i));
            counted.add(clock == 0 ? new CountedTime(0, false) : found[i] != null ? found[i] : new CountedTime(clock, true));
        }
        return counted;
    }

    private void byMachine(String projectId, List<Stretch> all, CountedTime[] found) {
        List<Stretch> some = all.stream().filter(one -> one.equipmentId() != null).toList();
        if (some.isEmpty()) {
            return;
        }
        Map<String, Equipment> machines = equipment.findAllById(some.stream().map(Stretch::equipmentId).distinct().toList()).stream()
            .collect(Collectors.toMap(Equipment::getEquipmentId, Function.identity()));
        EquipmentScheduleService.Plans plans = schedules.plans(projectId, machines.keySet(),
            some.stream().map(Stretch::from).min(OffsetDateTime::compareTo).orElseThrow(),
            some.stream().map(Stretch::to).max(OffsetDateTime::compareTo).orElseThrow());
        for (int i = 0; i < found.length; i++) {
            Equipment machine = all.get(i).equipmentId() == null ? null : machines.get(all.get(i).equipmentId());
            if (machine != null && seconds(all.get(i)) > 0) {
                found[i] = plans.shiftTime(machine, all.get(i).from(), all.get(i).to()).orElse(null);
            }
        }
    }

    private void byPerson(String projectId, List<Stretch> all, CountedTime[] found) {
        ZoneId zone = calendar.zone(projectId);
        Map<String, List<Integer>> open = new HashMap<>();
        for (int i = 0; i < found.length; i++) {
            if (found[i] == null && all.get(i).userId() != null) {
                open.computeIfAbsent(all.get(i).userId(), id -> new ArrayList<>()).add(i);
            }
        }
        open.forEach((userId, indexes) -> {
            LocalDate first = indexes.stream().map(i -> day(all.get(i).from(), zone)).min(LocalDate::compareTo).orElseThrow();
            LocalDate last = indexes.stream().map(i -> day(all.get(i).to(), zone)).max(LocalDate::compareTo).orElseThrow();
            Map<LocalDate, WorkerTime> days = workers.workingDays(projectId, userId, first, last);
            indexes.forEach(i -> found[i] = counted(all.get(i), days, zone));
        });
    }

    /** Date by date, because shifts can begin or change in the middle. */
    private static CountedTime counted(Stretch one, Map<LocalDate, WorkerTime> days, ZoneId zone) {
        long seconds = 0;
        boolean byClock = false;
        Instant from = one.from().toInstant();
        Instant to = one.to().toInstant();
        for (LocalDate day = day(one.from(), zone); !day.isAfter(day(one.to(), zone)); day = day.plusDays(1)) {
            Instant start = later(from, day.atStartOfDay(zone).toInstant());
            Instant end = earlier(to, day.plusDays(1).atStartOfDay(zone).toInstant());
            if (!end.isAfter(start)) {
                continue;
            }
            WorkerTime time = days.get(day);
            if (time != null && time.calendarSet()) {
                seconds += time.secondsBetween(start, end);
            } else {
                seconds += Duration.between(start, end).getSeconds();
                byClock = true;
            }
        }
        return new CountedTime(seconds, byClock);
    }

    private static long seconds(Stretch one) {
        return Math.max(0, Duration.between(one.from(), one.to()).getSeconds());
    }

    private static LocalDate day(OffsetDateTime at, ZoneId zone) {
        return Objects.requireNonNull(at).atZoneSameInstant(zone).toLocalDate();
    }

    private static Instant later(Instant one, Instant other) {
        return one.isAfter(other) ? one : other;
    }

    private static Instant earlier(Instant one, Instant other) {
        return one.isBefore(other) ? one : other;
    }
}
