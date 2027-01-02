package org.myweb.flowmat.mes.stop;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import org.myweb.flowmat.mes.equipment.domain.entity.Equipment;
import org.myweb.flowmat.mes.equipment.repository.EquipmentRepository;
import org.myweb.flowmat.mes.global.BusinessException;
import org.myweb.flowmat.mes.global.ErrorCode;
import org.myweb.flowmat.mes.global.IdGenerator;
import org.myweb.flowmat.mes.global.Input;
import org.myweb.flowmat.mes.identity.ProjectAccess;
import org.myweb.flowmat.mes.identity.SignIn;
import org.myweb.flowmat.mes.project.ProjectCalendar;
import org.myweb.flowmat.mes.reason.Reason;
import org.myweb.flowmat.mes.reason.ReasonRepository;
import org.myweb.flowmat.mes.worktime.CountedTime;
import org.myweb.flowmat.mes.worktime.WorkingTimes;
import org.myweb.flowmat.mes.worktime.WorkingTimes.Stretch;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Machines that stop and start again (docs/equipment.md "Stops"). Access is asked before the transaction, as in jobs. */
@Service
public class StopService {
    /** Clocks of terminals and of this service differ a little. */
    private static final Duration SKEW = Duration.ofMinutes(5);
    private static final int LONGEST_DAYS = 366;
    private static final BigDecimal SECONDS_PER_MINUTE = BigDecimal.valueOf(60);

    private final EquipmentStopRepository stops;
    private final EquipmentRepository equipment;
    private final ReasonRepository reasons;
    private final WorkingTimes workingTimes;
    private final ProjectCalendar calendar;
    private final ProjectAccess access;
    private final SignIn signIn;
    private final IdGenerator ids;
    private final TransactionTemplate writing;

    public StopService(EquipmentStopRepository stops, EquipmentRepository equipment, ReasonRepository reasons, WorkingTimes workingTimes,
                       ProjectCalendar calendar, ProjectAccess access, SignIn signIn, IdGenerator ids, PlatformTransactionManager transactions) {
        this.stops = stops;
        this.equipment = equipment;
        this.reasons = reasons;
        this.workingTimes = workingTimes;
        this.calendar = calendar;
        this.access = access;
        this.signIn = signIn;
        this.ids = ids;
        this.writing = new TransactionTemplate(transactions);
    }

    /** A stop and what counts of it within some days. */
    public record Part(EquipmentStop stop, CountedTime counted, long clockSeconds) {
    }

    /** The stops of the days, the last seven when none are given, and those that last. */
    public StopsResponse list(String projectId, LocalDate from, LocalDate to) {
        access.requireRead(projectId);
        ZoneId zone = calendar.zone(projectId);
        LocalDate last = to == null ? calendar.today(projectId) : to;
        LocalDate first = from == null ? last.minusDays(6) : from;
        if (last.isBefore(first) || first.plusDays(LONGEST_DAYS).isBefore(last)) {
            throw Input.bad("기간은 하루부터 " + LONGEST_DAYS + "일까지입니다.");
        }
        OffsetDateTime start = first.atStartOfDay(zone).toOffsetDateTime();
        OffsetDateTime end = last.plusDays(1).atStartOfDay(zone).toOffsetDateTime();
        List<EquipmentStop> found = stops.findIn(projectId, start, end);
        Map<String, List<Part>> byMachine = parts(projectId, found, start, end).stream()
            .collect(Collectors.groupingBy(part -> part.stop().getEquipmentId(), LinkedHashMap::new, Collectors.toList()));
        Map<String, String> names = names(found.stream().map(EquipmentStop::getEquipmentId).toList());
        List<StopsResponse.Machine> machines = byMachine.entrySet().stream().map(one -> new StopsResponse.Machine(one.getKey(),
                names.get(one.getKey()), one.getValue().size(), minutes(one.getValue().stream().mapToLong(part -> part.counted().seconds()).sum()),
                minutes(one.getValue().stream().mapToLong(part -> part.clockSeconds() - part.counted().seconds()).sum()),
                (int) one.getValue().stream().filter(part -> part.counted().byClock()).count()))
            .sorted(Comparator.comparing(StopsResponse.Machine::minutes).reversed().thenComparing(StopsResponse.Machine::equipmentName)).toList();
        return new StopsResponse(first, last, machines, responses(projectId, found));
    }

    /** What falls into [from, to) of the stops that are not cancelled; what lasts is counted up to now. No access check. */
    public List<Part> parts(String projectId, OffsetDateTime from, OffsetDateTime to) {
        return parts(projectId, stops.findIn(projectId, from, to), from, to);
    }

    private List<Part> parts(String projectId, List<EquipmentStop> some, OffsetDateTime from, OffsetDateTime to) {
        OffsetDateTime now = OffsetDateTime.now();
        List<EquipmentStop> counted = new ArrayList<>();
        List<Stretch> stretches = new ArrayList<>();
        for (EquipmentStop one : some) {
            OffsetDateTime start = one.getStartedAt().isAfter(from) ? one.getStartedAt() : from;
            OffsetDateTime end = one.getEndedAt() == null ? now : one.getEndedAt();
            end = end.isBefore(to) ? end : to;
            if (one.getCancelledAt() == null && end.isAfter(start)) {
                counted.add(one);
                stretches.add(new Stretch(one.getEquipmentId(), null, start, end));
            }
        }
        List<CountedTime> times = workingTimes.count(projectId, stretches);
        List<Part> parts = new ArrayList<>();
        for (int i = 0; i < counted.size(); i++) {
            parts.add(new Part(counted.get(i), times.get(i), Duration.between(stretches.get(i).from(), stretches.get(i).to()).getSeconds()));
        }
        return parts;
    }

    /** A machine has stopped. One that is over already comes with its end. Sent again with the same id it counts once. */
    public StopResponse start(StopRequest request) {
        String equipmentId = Input.required(request.equipmentId(), "설비", 50);
        // Before anything is said about the machine.
        String actor = signIn.requireUserId();
        Equipment machine = equipment.findByEquipmentIdAndDeletedYn(equipmentId, "N").orElseThrow(StopService::notFound);
        String projectId = machine.getProjectId();
        access.requireWrite(projectId);
        String requestId = Input.required(request.requestId(), "요청 번호", 100);
        String note = Input.optional(request.note(), "메모", 500);
        String reasonId = Input.optional(request.reasonId(), "사유", 50);
        OffsetDateTime now = now();
        OffsetDateTime start = request.startedAt() == null ? now : exact(request.startedAt());
        OffsetDateTime end = request.endedAt() == null ? null : exact(request.endedAt());
        requirePeriod(start, end, now);
        return respond(projectId, writing.execute(status -> {
            stops.lockMachine(equipmentId);
            EquipmentStop earlier = stops.findByProjectIdAndRequestId(projectId, requestId).orElse(null);
            if (earlier != null) {
                boolean same = earlier.getEquipmentId().equals(equipmentId) && earlier.getStartedBy().equals(actor)
                    && Objects.equals(earlier.getReasonId(), reasonId) && Objects.equals(earlier.getNote(), note)
                    && (request.startedAt() == null || earlier.getStartedAt().isEqual(start))
                    && (end == null || earlier.getEndedAt() != null && earlier.getEndedAt().isEqual(end));
                if (!same) {
                    throw new BusinessException(ErrorCode.CONFLICT, "같은 요청 번호로 다른 정지를 이미 기록했습니다.");
                }
                return earlier;
            }
            if ("inactive".equals(machine.getEquipmentStatus())) {
                throw new BusinessException(ErrorCode.CONFLICT, "쓰지 않는 설비입니다.");
            }
            if (reasonId != null) {
                reasons.findById(reasonId).filter(one -> projectId.equals(one.getProjectId()) && Reason.STOP.equals(one.getReasonKind()))
                    .orElseThrow(() -> Input.bad("목록에 없는 사유입니다."));
            }
            requireApart(equipmentId, null, start, end);
            EquipmentStop stop = new EquipmentStop();
            stop.setStopId(ids.generate());
            stop.setProjectId(projectId);
            stop.setEquipmentId(equipmentId);
            stop.setReasonId(reasonId);
            stop.setNote(note);
            stop.setStartedAt(start);
            stop.setStartedBy(actor);
            stop.setRequestId(requestId);
            stop.setRecordedAt(now);
            if (end != null) {
                end(stop, end, actor, now);
            }
            return stops.saveAndFlush(stop);
        }));
    }

    /** It runs again, since now or since an earlier time when nobody said so then. Ending it again at the same time changes nothing. */
    public StopResponse end(String stopId, StopEndRequest request) {
        OffsetDateTime now = now();
        OffsetDateTime end = request.endedAt() == null ? now : exact(request.endedAt());
        return change(stopId, (stop, actor) -> {
            if (stop.getEndedAt() != null) {
                if (stop.getEndedBy().equals(actor) && (request.endedAt() == null || stop.getEndedAt().isEqual(end))) {
                    return;
                }
                throw new BusinessException(ErrorCode.CONFLICT, "이미 끝난 정지입니다. 시각이 틀렸으면 취소하고 다시 적으세요.");
            }
            requirePeriod(stop.getStartedAt(), end, now);
            requireApart(stop.getEquipmentId(), stopId, stop.getStartedAt(), end);
            end(stop, end, actor, now);
        });
    }

    /** Takes a wrong one out of every total. It stays on record. */
    public StopResponse cancel(String stopId, StopCancelRequest request) {
        String reason = Input.required(request.reason(), "취소하는 까닭", 500);
        return change(stopId, (stop, actor) -> {
            stop.setCancelReason(reason);
            stop.setCancelledBy(actor);
            stop.setCancelledAt(now());
        });
    }

    private interface Change {
        void apply(EquipmentStop stop, String actor);
    }

    private StopResponse change(String stopId, Change how) {
        String actor = signIn.requireUserId();
        EquipmentStop known = stops.findById(stopId).orElseThrow(StopService::notFound);
        access.requireWrite(known.getProjectId());
        return respond(known.getProjectId(), writing.execute(status -> {
            stops.lockMachine(known.getEquipmentId());
            EquipmentStop stop = stops.findById(stopId).orElseThrow(StopService::notFound);
            if (stop.getCancelledAt() != null) {
                throw new BusinessException(ErrorCode.CONFLICT, "취소한 정지입니다.");
            }
            how.apply(stop, actor);
            return stops.saveAndFlush(stop);
        }));
    }

    private static void end(EquipmentStop stop, OffsetDateTime at, String actor, OffsetDateTime now) {
        stop.setEndedAt(at);
        stop.setEndedBy(actor);
        stop.setEndRecordedAt(now);
    }

    private static void requirePeriod(OffsetDateTime start, OffsetDateTime end, OffsetDateTime now) {
        if (start.isAfter(now.plus(SKEW)) || end != null && end.isAfter(now.plus(SKEW))) {
            throw Input.bad("아직 오지 않은 시각은 적을 수 없습니다.");
        }
        if (start.isBefore(now.minusDays(LONGEST_DAYS))) {
            throw Input.bad("정지는 " + LONGEST_DAYS + "일 전까지 적을 수 있습니다.");
        }
        if (end != null && !end.isAfter(start)) {
            throw Input.bad("끝난 때가 시작한 때보다 뒤여야 합니다.");
        }
    }

    private void requireApart(String equipmentId, String self, OffsetDateTime start, OffsetDateTime end) {
        stops.findOverlapping(equipmentId, start, end == null ? OffsetDateTime.of(9999, 1, 1, 0, 0, 0, 0, ZoneOffset.UTC) : end).stream()
            .filter(one -> !one.getStopId().equals(self)).findFirst().ifPresent(one -> {
                throw new BusinessException(ErrorCode.CONFLICT, one.getEndedAt() == null ? "이미 정지해 있는 설비입니다. 먼저 그 정지를 끝내세요."
                    : "이 설비의 다른 정지와 시간이 겹칩니다.");
            });
    }

    private StopResponse respond(String projectId, EquipmentStop stop) {
        return responses(projectId, List.of(stop)).getFirst();
    }

    private List<StopResponse> responses(String projectId, List<EquipmentStop> some) {
        Map<String, String> names = names(some.stream().map(EquipmentStop::getEquipmentId).toList());
        Map<String, String> why = reasons.findAllById(some.stream().map(EquipmentStop::getReasonId).filter(Objects::nonNull).distinct().toList())
            .stream().collect(Collectors.toMap(Reason::getReasonId, Reason::getReasonName));
        // The whole of each, whatever the days asked for.
        Map<String, Part> whole = parts(projectId, some, OffsetDateTime.MIN, OffsetDateTime.MAX).stream()
            .collect(Collectors.toMap(part -> part.stop().getStopId(), part -> part));
        return some.stream().map(one -> {
            Part part = whole.get(one.getStopId());
            return new StopResponse(one.getStopId(), one.getEquipmentId(), names.get(one.getEquipmentId()), one.getReasonId(),
                one.getReasonId() == null ? null : why.get(one.getReasonId()), one.getNote(), one.getStartedAt(), one.getStartedBy(),
                one.getRecordedAt(), one.getEndedAt(), one.getEndedBy(), one.getEndRecordedAt(),
                minutes(part == null ? 0 : part.counted().seconds()), minutes(part == null ? 0 : part.clockSeconds() - part.counted().seconds()),
                part != null && part.counted().byClock(), one.getCancelledBy(), one.getCancelReason());
        }).toList();
    }

    private Map<String, String> names(Collection<String> equipmentIds) {
        return equipment.findAllById(equipmentIds.stream().distinct().toList()).stream()
            .collect(Collectors.toMap(Equipment::getEquipmentId, Equipment::getEquipmentName));
    }

    private static BigDecimal minutes(long seconds) {
        return Input.plain(BigDecimal.valueOf(seconds).divide(SECONDS_PER_MINUTE, 1, RoundingMode.HALF_UP));
    }

    /** As the database keeps it, so that the same time sent again is equal. */
    private static OffsetDateTime exact(OffsetDateTime at) {
        if (at.getYear() < 1 || at.getYear() > 9999) {
            throw Input.bad("시각을 확인하세요.");
        }
        return at.truncatedTo(ChronoUnit.MICROS);
    }

    private static OffsetDateTime now() {
        return OffsetDateTime.now().truncatedTo(ChronoUnit.MICROS);
    }

    private static BusinessException notFound() {
        return new BusinessException(ErrorCode.NOT_FOUND);
    }
}
