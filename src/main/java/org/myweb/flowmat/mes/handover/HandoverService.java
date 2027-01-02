package org.myweb.flowmat.mes.handover;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import org.myweb.flowmat.mes.global.BusinessException;
import org.myweb.flowmat.mes.global.ErrorCode;
import org.myweb.flowmat.mes.global.IdGenerator;
import org.myweb.flowmat.mes.global.Input;
import org.myweb.flowmat.mes.handover.HandoverStore.Row;
import org.myweb.flowmat.mes.handover.Handovers.Handover;
import org.myweb.flowmat.mes.handover.Handovers.Line;
import org.myweb.flowmat.mes.handover.Handovers.Note;
import org.myweb.flowmat.mes.handover.Handovers.Page;
import org.myweb.flowmat.mes.handover.Handovers.Shift;
import org.myweb.flowmat.mes.handover.ShiftTimes.Time;
import org.myweb.flowmat.mes.identity.ProjectAccess;
import org.myweb.flowmat.mes.identity.SignIn;
import org.myweb.flowmat.mes.project.ProjectCalendar;
import org.myweb.flowmat.mes.project.ProjectMembers;
import org.myweb.flowmat.mes.workforce.application.publicapi.WorkerCalendarQuery;
import org.myweb.flowmat.mes.workforce.application.publicapi.WorkerTime;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** One shift hands over to the next (docs/handover.md). Access and everything FlowMat knows are asked before the transaction. */
@Service
public class HandoverService {
    private static final int DAYS_BACK = 3;
    /** Later than this after the shift's end, the page would no longer be the shift's. */
    private static final Duration LATE = Duration.ofHours(12);

    private final HandoverStore store;
    private final HandoverLines lines;
    private final WorkerCalendarQuery workers;
    private final ProjectMembers members;
    private final ProjectCalendar calendar;
    private final ProjectAccess access;
    private final SignIn signIn;
    private final IdGenerator ids;
    private final TransactionTemplate writing;

    public HandoverService(HandoverStore store, HandoverLines lines, WorkerCalendarQuery workers, ProjectMembers members, ProjectCalendar calendar,
                           ProjectAccess access, SignIn signIn, IdGenerator ids, PlatformTransactionManager transactions) {
        this.store = store;
        this.lines = lines;
        this.workers = workers;
        this.members = members;
        this.calendar = calendar;
        this.access = access;
        this.signIn = signIn;
        this.ids = ids;
        this.writing = new TransactionTemplate(transactions);
    }

    /** A shift of the last days with its row, if it was handed over. */
    private record Known(Time time, Row row) {
    }

    /**
     * The page of the shift that began at {@code start}; without one, of the newest handover nobody has confirmed, or else of the shift that
     * began last.
     */
    public Page page(String projectId, OffsetDateTime start) {
        access.requireRead(projectId);
        calendar.prepareDays(projectId);
        ZoneId zone = calendar.zone(projectId);
        LocalDate today = calendar.today(projectId);
        Instant now = Instant.now();
        List<Known> known = known(projectId, zone, today, now);
        Known chosen = start == null
            ? known.stream().filter(one -> one.row() != null && one.row().handover().confirmedBy() == null).findFirst().orElseGet(known::getFirst)
            : known.stream().filter(one -> one.time().start().equals(start.toInstant())).findFirst()
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "그 교대를 찾을 수 없습니다. 지난 " + DAYS_BACK + "일의 교대만 볼 수 있습니다."));
        List<Line> live = lines.of(projectId, chosen.time().day(), today);
        Handover handover = chosen.row() == null ? null : chosen.row().handover();
        return new Page(OffsetDateTime.now(), known.stream().map(one -> shift(one, zone)).toList(), shift(chosen, zone), live, handover,
            handover == null ? null : HandoverLines.changes(handover.lines(), live), handover == null && inTime(chosen.time(), now));
    }

    /** Shifts that have begun, newest first and never empty. What was handed over keeps the hours it had then. */
    private List<Known> known(String projectId, ZoneId zone, LocalDate today, Instant now) {
        LocalDate first = today.minusDays(DAYS_BACK);
        members.prepareMembers(projectId);
        List<WorkerTime> people = List.copyOf(workers.workingTime(projectId, members.readers(projectId), first.minusDays(1).atStartOfDay(zone).toOffsetDateTime(),
            today.plusDays(2).atStartOfDay(zone).toOffsetDateTime()).values());
        List<Row> rows = store.of(projectId, first, today);
        List<Time> all = ShiftTimes.of(people, first, today, zone);
        List<Time> times = new ArrayList<>(all.stream().filter(one -> !one.start().isAfter(now)).toList());
        boolean shiftsKnown = people.stream().anyMatch(WorkerTime::calendarSet);
        first.datesUntil(today.plusDays(1)).filter(day -> all.stream().noneMatch(one -> one.day().equals(day)))
            // Where there are shifts, a day without one is a day off, unless it is today and nobody's shift runs: somebody may be at work.
            .filter(day -> !shiftsKnown || day.equals(today) && times.stream().noneMatch(one -> one.end().isAfter(now)))
            .map(day -> ShiftTimes.wholeDay(day, zone)).toList().forEach(times::add);
        List<Known> known = new ArrayList<>(rows.stream().map(one -> new Known(one.time(), one)).toList());
        times.stream().filter(one -> rows.stream().noneMatch(row -> row.time().sameAs(one) || row.time().start().equals(one.start())))
            .forEach(one -> known.add(new Known(one, null)));
        if (known.isEmpty()) {
            known.add(new Known(ShiftTimes.wholeDay(today, zone), null));
        }
        known.sort(Comparator.comparing((Known one) -> one.time().start()).reversed());
        return known;
    }

    private static boolean inTime(Time time, Instant now) {
        return !now.isAfter(time.end().plus(LATE));
    }

    private static Shift shift(Known one, ZoneId zone) {
        Handover handover = one.row() == null ? null : one.row().handover();
        return new Shift(one.time().day(), one.time().start().atZone(zone).toOffsetDateTime(), one.time().end().atZone(zone).toOffsetDateTime(),
            one.time().wholeDay(), handover == null ? "none" : handover.confirmedBy() == null ? "handed" : "confirmed", handover == null ? null : handover.handedBy());
    }

    /** Keeps the page as it is now. Of two people at once one hands over and the other is told who. */
    public Handover hand(Handovers.HandRequest request) {
        String projectId = Input.required(request.projectId(), "프로젝트", 50);
        access.requireWrite(projectId);
        String actor = signIn.requireUserId();
        calendar.prepareDays(projectId);
        String requestId = Input.required(request.requestId(), "요청 번호", 100);
        String note = Input.optional(request.note(), "남길 말", 1000);
        if (request.start() == null) {
            throw Input.bad("어느 교대인지 필요합니다.");
        }
        Instant start = request.start().toInstant();
        ZoneId zone = calendar.zone(projectId);
        LocalDate today = calendar.today(projectId);
        members.prepareMembers(projectId);
        Row earlier = store.ofRequest(projectId, requestId).orElse(null);
        List<Line> page = earlier != null ? List.of()
            : lines.of(projectId, start.atZone(zone).toLocalDate().isAfter(today) ? today : start.atZone(zone).toLocalDate(), today);
        return writing.execute(status -> {
            store.lock(projectId);
            Row same = store.ofRequest(projectId, requestId).orElse(null);
            if (same != null) {
                if (!same.time().start().equals(start) || !same.handover().handedBy().equals(actor) || !Objects.equals(same.handover().note(), note)) {
                    throw new BusinessException(ErrorCode.CONFLICT, "같은 요청 번호로 다른 인계를 이미 적었습니다.");
                }
                return same.handover();
            }
            Instant now = Instant.now();
            Known shift = known(projectId, zone, today, now).stream().filter(one -> one.time().start().equals(start)).findFirst()
                .orElseThrow(() -> new BusinessException(ErrorCode.CONFLICT, "그 교대를 찾을 수 없습니다. 교대가 바뀌었을 수 있으니 다시 읽으세요."));
            if (shift.row() != null) {
                throw new BusinessException(ErrorCode.CONFLICT, shift.row().handover().handedBy() + "이(가) 이미 넘겼습니다. 더할 말은 덧붙이세요.");
            }
            if (!inTime(shift.time(), now)) {
                throw new BusinessException(ErrorCode.CONFLICT, "끝난 지 " + LATE.toHours() + "시간이 지난 교대는 넘길 수 없습니다.");
            }
            String id = ids.generate();
            store.add(id, projectId, shift.time(), page, note, requestId, actor, now());
            return store.find(id, false).orElseThrow().handover();
        });
    }

    /** Somebody has read it: one person, who may be the one that handed it over. */
    public Handover confirm(String handoverId) {
        String actor = writer(handoverId);
        return writing.execute(status -> {
            Handover one = store.find(handoverId, true).orElseThrow(HandoverService::notFound).handover();
            if (one.confirmedBy() == null) {
                store.confirm(handoverId, actor, now());
            } else if (!one.confirmedBy().equals(actor)) {
                throw new BusinessException(ErrorCode.CONFLICT, one.confirmedBy() + "이(가) 먼저 확인했습니다.");
            }
            return store.find(handoverId, false).orElseThrow().handover();
        });
    }

    /** Something to add or to put right. What was handed over stays as it was. */
    public Handover addNote(String handoverId, Handovers.NoteRequest request) {
        String actor = writer(handoverId);
        String requestId = Input.required(request.requestId(), "요청 번호", 100);
        String text = Input.required(request.note(), "덧붙일 말", 1000);
        return writing.execute(status -> {
            store.find(handoverId, true).orElseThrow(HandoverService::notFound);
            Note earlier = store.noteOfRequest(handoverId, requestId).orElse(null);
            if (earlier == null) {
                store.addNote(ids.generate(), handoverId, text, requestId, actor, now());
            } else if (!earlier.note().equals(text) || !earlier.addedBy().equals(actor)) {
                throw new BusinessException(ErrorCode.CONFLICT, "같은 요청 번호로 다른 말을 이미 덧붙였습니다.");
            }
            return store.find(handoverId, false).orElseThrow().handover();
        });
    }

    private String writer(String handoverId) {
        String actor = signIn.requireUserId();
        access.requireWrite(store.find(handoverId, false).orElseThrow(HandoverService::notFound).projectId());
        return actor;
    }

    private static OffsetDateTime now() {
        return OffsetDateTime.now().truncatedTo(ChronoUnit.MICROS);
    }

    private static BusinessException notFound() {
        return new BusinessException(ErrorCode.NOT_FOUND);
    }
}
