package org.myweb.flowmat.mes.reason;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;
import org.myweb.flowmat.mes.global.IdGenerator;
import org.myweb.flowmat.mes.global.Input;
import org.myweb.flowmat.mes.identity.ProjectAccess;
import org.myweb.flowmat.mes.identity.SignIn;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/** A project's reasons for pauses and defects, and what they add up to (docs/jobs.md). */
@Service
public class ReasonService {
    private static final Set<String> KINDS = Set.of(Reason.PAUSE, Reason.DEFECT);
    private static final int LONGEST_DAYS = 366;

    private final ReasonRepository reasons;
    private final ProjectAccess access;
    private final SignIn signIn;
    private final IdGenerator ids;
    private final ZoneId zone;

    public ReasonService(ReasonRepository reasons, ProjectAccess access, SignIn signIn, IdGenerator ids,
                         @Value("${mes.zone:Asia/Seoul}") ZoneId zone) {
        this.reasons = reasons;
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
            throw Input.bad("사유의 종류는 멈춤이나 불량입니다.");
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
        return new ReasonTotalsResponse(first, last, rows(reasons.pauses(projectId, start, end)), rows(reasons.defects(projectId, start, end)));
    }

    private static List<ReasonTotalsResponse.Total> rows(List<ReasonRepository.Total> some) {
        return some.stream().map(one -> new ReasonTotalsResponse.Total(one.getReasonId(), one.getReasonName(), one.getTimes(),
            Input.plain(one.getAmount()))).toList();
    }
}
