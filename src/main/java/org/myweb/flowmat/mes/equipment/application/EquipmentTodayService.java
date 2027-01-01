package org.myweb.flowmat.mes.equipment.application;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.myweb.flowmat.mes.equipment.api.dto.response.EquipmentTodayResponse;
import org.myweb.flowmat.mes.equipment.domain.entity.EquipmentDowntime;
import org.myweb.flowmat.mes.equipment.repository.EquipmentDowntimeRepository;
import org.myweb.flowmat.mes.equipment.repository.EquipmentRepository;
import org.myweb.flowmat.mes.identity.ProjectAccess;
import org.myweb.flowmat.mes.project.ProjectCalendar;
import org.springframework.stereotype.Service;

/** Today and the rest of the week of all the project's equipment, in one answer. */
@Service
@RequiredArgsConstructor
public class EquipmentTodayService {
    private static final int DAYS_AHEAD = 7;

    private final EquipmentRepository equipment;
    private final EquipmentDowntimeRepository downtimes;
    private final EquipmentScheduleService schedules;
    private final ProjectAccess access;
    private final ProjectCalendar calendar;

    public List<EquipmentTodayResponse> today(String projectId) {
        access.requireRead(projectId);
        calendar.prepareDays(projectId);
        ZoneId zone = calendar.zone(projectId);
        LocalDate today = calendar.today(projectId);
        LocalDate nextMonday = today.with(TemporalAdjusters.next(DayOfWeek.MONDAY));
        OffsetDateTime now = OffsetDateTime.now(zone);
        return equipment.findAllByProjectIdAndDeletedYnOrderByCreatedAtDesc(projectId, "N").stream().map(one -> {
            List<EquipmentDowntime> ahead = downtimes.findOverlapping(one.getEquipmentId(), now, now.plusDays(DAYS_AHEAD));
            return new EquipmentTodayResponse(one.getEquipmentId(),
                schedules.window(one, start(today, zone), start(today.plusDays(1), zone)).availableHours(),
                schedules.window(one, start(today, zone), start(nextMonday, zone)).availableHours(),
                ahead.stream().filter(down -> !down.getStartsAt().isAfter(now)).findFirst().map(EquipmentTodayService::downtime).orElse(null),
                ahead.stream().filter(down -> down.getStartsAt().isAfter(now)).findFirst().map(EquipmentTodayService::downtime).orElse(null));
        }).toList();
    }

    private static OffsetDateTime start(LocalDate day, ZoneId zone) {
        return day.atStartOfDay(zone).toOffsetDateTime();
    }

    private static EquipmentTodayResponse.Downtime downtime(EquipmentDowntime one) {
        return new EquipmentTodayResponse.Downtime(one.getDowntimeType(), one.getStartsAt(), one.getEndsAt(), one.getReason());
    }
}
