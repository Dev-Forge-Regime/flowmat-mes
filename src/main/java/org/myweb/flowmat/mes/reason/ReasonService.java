package org.myweb.flowmat.mes.reason;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.myweb.flowmat.mes.global.IdGenerator;
import org.myweb.flowmat.mes.global.Input;
import org.myweb.flowmat.mes.identity.ProjectAccess;
import org.myweb.flowmat.mes.identity.SignIn;
import org.myweb.flowmat.mes.stop.StopService;
import org.myweb.flowmat.mes.worktime.CountedTime;
import org.myweb.flowmat.mes.worktime.WorkingTimes;
import org.myweb.flowmat.mes.worktime.WorkingTimes.Stretch;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/** A project's reasons for pauses, defects and stopped machines, and what they add up to (docs/jobs.md). */
@Service
public class ReasonService {
    private static final Set<String> KINDS = Set.of(Reason.PAUSE, Reason.DEFECT, Reason.STOP);
    private static final int LONGEST_DAYS = 366;

    private final ReasonRepository reasons;
    private final StopService stops;
    private final WorkingTimes workingTimes;
    private final ProjectAccess access;
    private final SignIn signIn;
    private final IdGenerator ids;
    private final ZoneId zone;

    public ReasonService(ReasonRepository reasons, StopService stops, WorkingTimes workingTimes, ProjectAccess access, SignIn signIn, IdGenerator ids,
                         @Value("${mes.zone:Asia/Seoul}") ZoneId zone) {
        this.reasons = reasons;
        this.stops = stops;
        this.workingTimes = workingTimes;
        this.access = access;
        this.signIn = signIn;
        this.ids = ids;
        this.zone = zone;
    }

    /** The whole list, switched-off ones too, in the order they were added. */
    public List<ReasonResponse> list(String projectId) {
        access.requireRead(projectId);
        return reasons.findAllByProjectIdOrderByCreatedAt(projectId).stream().map(ReasonResponse::of).toList();
    }

    /** Adds a reason, or switches the one of that name on or off. Sent again it changes nothing more. */
    public ReasonResponse put(ReasonRequest request) {
        String project = Input.required(request.projectId(), "프로젝트", 50);
        access.requireWrite(project);
        String actor = signIn.requireUserId();
        String kind = Input.required(request.kind(), "종류", 20);
        if (!KINDS.contains(kind)) {
            throw Input.bad("사유의 종류는 멈춤, 불량, 설비 정지입니다.");
        }
        String name = Input.required(request.name(), "사유", 50);
        Reason reason = reasons.findByProjectIdAndReasonKindAndReasonName(project, kind, name).orElseGet(() -> {
            Reason added = new Reason();
            added.setReasonId(ids.generate());
            added.setProjectId(project);
            added.setReasonKind(kind);
            added.setReasonName(name);
            added.setCreatedBy(actor);
            added.setCreatedAt(OffsetDateTime.now());
            return added;
        });
        reason.setActive(!Boolean.FALSE.equals(request.active()));
        return ReasonResponse.of(reasons.saveAndFlush(reason));
    }

    /** What the reasons add up to over the days, the last seven when none are given. */
    public ReasonTotalsResponse totals(String projectId, LocalDate from, LocalDate to) {
        access.requireRead(projectId);
        LocalDate last = to == null ? LocalDate.now(zone) : to;
        LocalDate first = from == null ? last.minusDays(6) : from;
        if (last.isBefore(first) || first.plusDays(LONGEST_DAYS).isBefore(last)) {
            throw Input.bad("기간은 하루부터 " + LONGEST_DAYS + "일까지입니다.");
        }
        OffsetDateTime start = first.atStartOfDay(zone).toOffsetDateTime();
        OffsetDateTime end = last.plusDays(1).atStartOfDay(zone).toOffsetDateTime();
        return new ReasonTotalsResponse(first, last, pauses(projectId, start, end), rows(reasons.defects(projectId, start, end)),
            stops(projectId, start, end));
    }

    private static List<ReasonTotalsResponse.Total> rows(List<ReasonRepository.Total> some) {
        return some.stream().map(one -> new ReasonTotalsResponse.Total(one.getReasonId(), one.getReasonName(), one.getTimes(),
            Input.plain(one.getAmount()), BigDecimal.ZERO, 0)).toList();
    }

    /** A lapse of time under a reason: what counts of it and how long it was by the clock. */
    private record Lapse(String reasonId, String name, CountedTime counted, long clockSeconds) {
    }

    private List<ReasonTotalsResponse.Total> pauses(String projectId, OffsetDateTime from, OffsetDateTime to) {
        List<ReasonRepository.Pause> found = reasons.pauses(projectId, from, to);
        OffsetDateTime now = OffsetDateTime.now();
        List<Stretch> stretches = found.stream().map(one -> new Stretch(one.getEquipmentId(), one.getUserId(),
            one.getStartedAt().atOffset(ZoneOffset.UTC), one.getEndedAt() == null ? now : one.getEndedAt().atOffset(ZoneOffset.UTC))).toList();
        List<CountedTime> counted = workingTimes.count(projectId, stretches);
        List<Lapse> lapses = new ArrayList<>();
        for (int i = 0; i < found.size(); i++) {
            lapses.add(new Lapse(found.get(i).getReasonId(), found.get(i).getReasonName(), counted.get(i),
                Math.max(0, Duration.between(stretches.get(i).from(), stretches.get(i).to()).getSeconds())));
        }
        return totals(lapses);
    }

    private List<ReasonTotalsResponse.Total> stops(String projectId, OffsetDateTime from, OffsetDateTime to) {
        List<StopService.Part> parts = stops.parts(projectId, from, to);
        Map<String, String> names = reasons.findAllById(parts.stream().map(one -> one.stop().getReasonId()).filter(Objects::nonNull).distinct().toList())
            .stream().collect(Collectors.toMap(Reason::getReasonId, Reason::getReasonName));
        return totals(parts.stream().map(one -> new Lapse(one.stop().getReasonId(),
            one.stop().getReasonId() == null ? null : names.get(one.stop().getReasonId()), one.counted(), one.clockSeconds())).toList());
    }

    private static List<ReasonTotalsResponse.Total> totals(List<Lapse> lapses) {
        return lapses.stream().collect(Collectors.groupingBy(one -> Optional.ofNullable(one.reasonId()))).values().stream().map(some -> {
            long counted = some.stream().mapToLong(one -> one.counted().seconds()).sum();
            return new ReasonTotalsResponse.Total(some.getFirst().reasonId(), some.getFirst().name(), some.size(), minutes(counted),
                minutes(some.stream().mapToLong(Lapse::clockSeconds).sum() - counted), some.stream().filter(one -> one.counted().byClock()).count());
        }).sorted(Comparator.comparing(ReasonTotalsResponse.Total::amount).reversed()
            .thenComparing(ReasonTotalsResponse.Total::name, Comparator.nullsLast(Comparator.naturalOrder()))).toList();
    }

    private static BigDecimal minutes(long seconds) {
        return Input.plain(BigDecimal.valueOf(seconds).divide(BigDecimal.valueOf(60), 1, RoundingMode.HALF_UP));
    }
}
