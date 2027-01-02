package org.myweb.flowmat.mes.helpcall;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.myweb.flowmat.mes.equipment.repository.EquipmentRepository;
import org.myweb.flowmat.mes.global.BusinessException;
import org.myweb.flowmat.mes.global.ErrorCode;
import org.myweb.flowmat.mes.global.IdGenerator;
import org.myweb.flowmat.mes.global.Input;
import org.myweb.flowmat.mes.helpcall.HelpCallStore.Place;
import org.myweb.flowmat.mes.helpcall.HelpCalls.Answer;
import org.myweb.flowmat.mes.helpcall.HelpCalls.Call;
import org.myweb.flowmat.mes.helpcall.HelpCalls.Week;
import org.myweb.flowmat.mes.identity.ProjectAccess;
import org.myweb.flowmat.mes.identity.SignIn;
import org.myweb.flowmat.mes.project.ProjectCalendar;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Calls for help from the floor (docs/help-call.md). They touch no machine and no job. Access is asked before the transaction, as in jobs. */
@Service
public class HelpCallService {
    private static final Set<String> KINDS = Set.of("material", "maintenance", "quality");
    /** Fewer answers than this say nothing about how long one takes. */
    private static final int ENOUGH = 5;

    private final HelpCallStore store;
    private final EquipmentRepository equipment;
    private final ProjectCalendar calendar;
    private final ProjectAccess access;
    private final SignIn signIn;
    private final IdGenerator ids;
    private final TransactionTemplate writing;

    public HelpCallService(HelpCallStore store, EquipmentRepository equipment, ProjectCalendar calendar, ProjectAccess access, SignIn signIn,
                           IdGenerator ids, PlatformTransactionManager transactions) {
        this.store = store;
        this.equipment = equipment;
        this.calendar = calendar;
        this.access = access;
        this.signIn = signIn;
        this.ids = ids;
        this.writing = new TransactionTemplate(transactions);
    }

    public HelpCalls list(String projectId) {
        access.requireRead(projectId);
        ZoneId zone = calendar.zone(projectId);
        LocalDate today = calendar.today(projectId);
        OffsetDateTime monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).atStartOfDay(zone).toOffsetDateTime();
        return new HelpCalls(now(), today, store.open(projectId, zone), week(store.since(projectId, monday, zone)));
    }

    /** By what was asked for and where, never by who came. */
    private static List<Week> week(List<Call> calls) {
        record Group(String kind, String equipmentId, String place) {
        }
        return calls.stream().collect(Collectors.groupingBy(one -> new Group(one.kind(), one.equipmentId(), one.place()))).entrySet().stream().map(one -> {
            List<Long> waits = one.getValue().stream().filter(call -> answeredAt(call) != null)
                .map(call -> Duration.between(call.calledAt(), answeredAt(call)).getSeconds()).toList();
            BigDecimal average = waits.size() < ENOUGH ? null : Input.plain(BigDecimal.valueOf(waits.stream().mapToLong(Long::longValue).sum())
                .divide(BigDecimal.valueOf(60L * waits.size()), 1, RoundingMode.HALF_UP));
            return new Week(one.getKey().kind(), one.getKey().place(), one.getValue().size(), waits.size(), average);
        }).sorted(Comparator.comparing(Week::calls).reversed().thenComparing(Week::place).thenComparing(Week::kind)).toList();
    }

    private static OffsetDateTime answeredAt(Call call) {
        return call.takenAt() != null ? call.takenAt() : call.closedAt();
    }

    /** One press. When the same is asked for at the same place already, that call is the answer and no second one is made. */
    public Answer call(HelpCalls.Request request) {
        String actor = signIn.requireUserId();
        String stepId = Input.optional(request.jobStepId(), "작업", 50);
        String equipmentId = Input.optional(request.equipmentId(), "설비", 50);
        if ((stepId == null) == (equipmentId == null)) {
            throw Input.bad("작업이나 설비 가운데 하나에서 부르세요.");
        }
        Place place = (stepId != null ? store.placeOfStep(stepId)
            : equipment.findByEquipmentIdAndDeletedYn(equipmentId, "N").map(one -> new Place(one.getProjectId(), equipmentId, null)))
            .orElseThrow(HelpCallService::notFound);
        access.requireWrite(place.projectId());
        ZoneId zone = calendar.zone(place.projectId());
        String requestId = Input.required(request.requestId(), "요청 번호", 100);
        String note = Input.optional(request.note(), "메모", 200);
        if (request.kind() == null || !KINDS.contains(request.kind())) {
            throw Input.bad("자재, 정비, 품질 가운데 하나를 고르세요.");
        }
        return writing.execute(status -> {
            store.lock(place, request.kind());
            Call earlier = store.ofRequest(place.projectId(), requestId, zone).orElse(null);
            if (earlier != null) {
                if (!earlier.kind().equals(request.kind()) || !earlier.calledBy().equals(actor) || !Objects.equals(earlier.note(), note)
                    || !Objects.equals(earlier.jobStepId(), stepId) || !Objects.equals(earlier.equipmentId(), place.equipmentId())) {
                    throw new BusinessException(ErrorCode.CONFLICT, "같은 요청 번호로 다른 것을 이미 불렀습니다.");
                }
                return new Answer(earlier, true);
            }
            Call open = store.open(place, request.kind(), zone).orElse(null);
            if (open != null) {
                return new Answer(open, false);
            }
            String callId = ids.generate();
            store.add(callId, place, request.kind(), stepId, note, requestId, actor, now());
            return new Answer(store.call(callId, zone), true);
        });
    }

    /** Somebody is on the way. The first one is; the next is told who. */
    public Call take(String callId) {
        return change(callId, (call, actor) -> {
            if (call.takenBy() == null) {
                store.take(callId, actor, now());
            } else if (!call.takenBy().equals(actor)) {
                throw new BusinessException(ErrorCode.CONFLICT, call.takenBy() + "이(가) 먼저 가고 있습니다.");
            }
        });
    }

    /** It is done. Anybody who may record work says so, also without having said before that they were coming. */
    public Call close(String callId, String done) {
        String text = Input.required(done, "한 일", 500);
        return change(callId, (call, actor) -> store.close(callId, text, actor, now()),
            (call, actor) -> "closed".equals(call.state()) && call.closedBy().equals(actor) && call.done().equals(text));
    }

    /** Not needed any more. Only the one who called says so. */
    public Call withdraw(String callId) {
        return change(callId, (call, actor) -> {
            if (!call.calledBy().equals(actor)) {
                throw new BusinessException(ErrorCode.FORBIDDEN, "부른 사람만 취소할 수 있습니다. 끝난 일이면 끝냄을 누르세요.");
            }
            store.withdraw(callId, actor, now());
        }, (call, actor) -> "withdrawn".equals(call.state()) && call.calledBy().equals(actor));
    }

    private interface Change {
        void apply(Call call, String actor);
    }

    private interface Same {
        boolean test(Call call, String actor);
    }

    private Call change(String callId, Change how) {
        return change(callId, how, (call, actor) -> false);
    }

    /** {@code same}: the press was carried out before, so that sending it again after a lost answer changes nothing. */
    private Call change(String callId, Change how, Same same) {
        String actor = signIn.requireUserId();
        String projectId = store.projectOf(callId).orElseThrow(HelpCallService::notFound);
        access.requireWrite(projectId);
        ZoneId zone = calendar.zone(projectId);
        return writing.execute(status -> {
            store.lock(callId);
            Call call = store.call(callId, zone);
            if (same.test(call, actor)) {
                return call;
            }
            if ("closed".equals(call.state())) {
                throw new BusinessException(ErrorCode.CONFLICT, call.closedBy() + "이(가) 먼저 끝냈습니다: " + call.done());
            }
            if ("withdrawn".equals(call.state())) {
                throw new BusinessException(ErrorCode.CONFLICT, "부른 사람이 취소했습니다.");
            }
            how.apply(call, actor);
            return store.call(callId, zone);
        });
    }

    private static OffsetDateTime now() {
        return OffsetDateTime.now().truncatedTo(ChronoUnit.MICROS);
    }

    private static BusinessException notFound() {
        return new BusinessException(ErrorCode.NOT_FOUND);
    }
}
