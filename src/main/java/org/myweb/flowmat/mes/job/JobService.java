package org.myweb.flowmat.mes.job;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.myweb.flowmat.mes.global.BusinessException;
import org.myweb.flowmat.mes.global.ErrorCode;
import org.myweb.flowmat.mes.global.IdGenerator;
import org.myweb.flowmat.mes.global.Input;
import org.myweb.flowmat.mes.identity.ProjectAccess;
import org.myweb.flowmat.mes.identity.SignIn;
import org.myweb.flowmat.mes.item.Item;
import org.myweb.flowmat.mes.item.ItemRepository;
import org.myweb.flowmat.mes.reason.Reason;
import org.myweb.flowmat.mes.reason.ReasonRepository;
import org.myweb.flowmat.mes.routing.RoutingRevision;
import org.myweb.flowmat.mes.routing.RoutingRevisionRepository;
import org.myweb.flowmat.mes.routing.RoutingStep;
import org.myweb.flowmat.mes.routing.RoutingStepCheck;
import org.myweb.flowmat.mes.routing.RoutingStepCheckRepository;
import org.myweb.flowmat.mes.routing.RoutingStepRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Jobs and the buttons pressed on their steps (docs/jobs.md). Access is asked before the transaction, as in routings. */
@Service
public class JobService {
    private static final Set<String> KINDS = Set.of("start", "pause", "report", "finish", "correct", "reopen");
    private static final Set<String> STARTED = Set.of(JobStep.RUNNING, JobStep.PAUSED);

    private final JobRepository jobs;
    private final JobStepRepository steps;
    private final JobStepEventRepository events;
    private final JobStepCheckRepository results;
    private final RoutingRevisionRepository revisions;
    private final RoutingStepRepository routingSteps;
    private final RoutingStepCheckRepository checks;
    private final ItemRepository items;
    private final ReasonRepository reasons;
    private final ProjectAccess access;
    private final SignIn signIn;
    private final IdGenerator ids;
    private final ZoneId zone;
    private final TransactionTemplate reading;
    private final TransactionTemplate writing;

    public JobService(JobRepository jobs, JobStepRepository steps, JobStepEventRepository events, JobStepCheckRepository results,
                      RoutingRevisionRepository revisions, RoutingStepRepository routingSteps, RoutingStepCheckRepository checks,
                      ItemRepository items, ReasonRepository reasons, ProjectAccess access, SignIn signIn, IdGenerator ids, @Value("${mes.zone:Asia/Seoul}") ZoneId zone, PlatformTransactionManager transactions) {
        this.jobs = jobs;
        this.steps = steps;
        this.events = events;
        this.results = results;
        this.revisions = revisions;
        this.routingSteps = routingSteps;
        this.checks = checks;
        this.items = items;
        this.reasons = reasons;
        this.access = access;
        this.signIn = signIn;
        this.ids = ids;
        this.zone = zone;
        this.reading = new TransactionTemplate(transactions);
        this.reading.setReadOnly(true);
        this.writing = new TransactionTemplate(transactions);
    }

    /** What is open up to today, or up to {@code upTo} when given, and what was finished today. */
    public List<JobResponse> board(String projectId, LocalDate upTo) {
        access.requireRead(projectId);
        LocalDate today = LocalDate.now(zone);
        return reading.execute(status -> responses(jobs.findBoard(projectId, upTo == null ? today : upTo,
            today.atStartOfDay(zone).toOffsetDateTime())));
    }

    /** A job by the routing revision approved for its day. */
    public JobResponse create(JobCreateRequest request) {
        String project = Input.required(request.projectId(), "프로젝트", 50);
        access.requireWrite(project);
        String actor = signIn.requireUserId();
        String requestId = Input.required(request.requestId(), "요청 번호", 100);
        String itemId = Input.required(request.itemId(), "품목", 50);
        BigDecimal target = Input.positive(request.targetQuantity(), "목표 수량");
        LocalDate day = request.workDate() == null ? LocalDate.now(zone) : request.workDate();
        String note = Input.optional(request.note(), "메모", 500);
        return writing.execute(status -> {
            // Counting locks the project's row, so the same request sent twice at once waits here and then finds the first.
            int number = jobs.nextNumber(project);
            Job earlier = jobs.findByProjectIdAndRequestId(project, requestId).orElse(null);
            if (earlier != null) {
                status.setRollbackOnly();
                if (!earlier.getItemId().equals(itemId) || earlier.getTargetQuantity().compareTo(target) != 0) {
                    throw new BusinessException(ErrorCode.CONFLICT, "같은 요청 번호로 다른 작업을 이미 만들었습니다.");
                }
                return response(earlier);
            }
            Item item = items.findById(itemId).filter(one -> project.equals(one.getProjectId()))
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "품목을 찾을 수 없습니다."));
            RoutingRevision revision = revisions.findApproved(project, itemId).stream().filter(one -> one.covers(day)).findFirst()
                .orElseThrow(() -> new BusinessException(ErrorCode.CONFLICT,
                    item.getItemCode() + "에 " + day + "에 쓸 승인된 공정 순서가 없습니다."));
            Job job = new Job();
            job.setJobId(ids.generate());
            job.setProjectId(project);
            job.setJobNo(number);
            job.setItemId(itemId);
            job.setRoutingRevisionId(revision.getRoutingRevisionId());
            job.setTargetQuantity(target);
            job.setWorkDate(day);
            job.setNote(note);
            job.setJobStatus(Job.OPEN);
            job.setRequestId(requestId);
            job.setCreatedBy(actor);
            job.setCreatedAt(OffsetDateTime.now());
            jobs.saveAndFlush(job);
            for (RoutingStep one : routingSteps.findAllByRoutingRevisionIdOrderByStepNo(revision.getRoutingRevisionId())) {
                JobStep step = new JobStep();
                step.setJobStepId(ids.generate());
                step.setJobId(job.getJobId());
                step.setRoutingStepId(one.getRoutingStepId());
                step.setStepNo(one.getStepNo());
                step.setStepStatus(JobStep.READY);
                step.setGoodQuantity(BigDecimal.ZERO);
                step.setDefectQuantity(BigDecimal.ZERO);
                steps.save(step);
            }
            steps.flush();
            return response(job);
        });
    }

    /** Takes an open job off the list. What was recorded on it stays. */
    public JobResponse cancel(String jobId, JobCancelRequest request) {
        access.requireWrite(jobs.findById(jobId).orElseThrow(JobService::notFound).getProjectId());
        String actor = signIn.requireUserId();
        String reason = Input.required(request.reason(), "취소하는 까닭", 500);
        return writing.execute(status -> {
            Job job = jobs.lock(jobId).orElseThrow(JobService::notFound);
            if (!Job.OPEN.equals(job.getJobStatus())) {
                throw new BusinessException(ErrorCode.CONFLICT, "이미 끝났거나 취소한 작업입니다.");
            }
            if (steps.findAllByJobIdInOrderByStepNo(List.of(jobId)).stream().anyMatch(one -> JobStep.RUNNING.equals(one.getStepStatus()))) {
                throw new BusinessException(ErrorCode.CONFLICT, "지금 하고 있는 단계가 있습니다. 먼저 멈추세요.");
            }
            job.setJobStatus(Job.CANCELLED);
            job.setCancelReason(reason);
            job.setCancelledBy(actor);
            job.setCancelledAt(OffsetDateTime.now());
            return response(jobs.saveAndFlush(job));
        });
    }

    /** A button pressed on a step. The same press sent again changes nothing and answers with how things are now. */
    public JobResponse press(String jobStepId, StepEventRequest request) {
        access.requireWrite(jobs.findProjectIdOfStep(jobStepId).orElseThrow(JobService::notFound));
        String actor = signIn.requireUserId();
        String requestId = Input.required(request.requestId(), "요청 번호", 100);
        String kind = Input.required(request.kind(), "단추", 20);
        if (!KINDS.contains(kind)) {
            throw Input.bad("모르는 단추입니다.");
        }
        BigDecimal good = quantity(kind, request.goodQuantity(), "양품");
        BigDecimal defect = quantity(kind, request.defectQuantity(), "불량");
        String reasonId = Input.optional(request.reasonId(), "사유", 50);
        return writing.execute(status -> {
            Job job = jobs.lock(steps.findJobId(jobStepId).orElseThrow(JobService::notFound)).orElseThrow(JobService::notFound);
            JobStepEvent earlier = events.findByJobStepIdAndRequestId(jobStepId, requestId).orElse(null);
            if (earlier != null) {
                if (!earlier.getEventKind().equals(kind) || earlier.getGoodQuantity().compareTo(good) != 0
                    || earlier.getDefectQuantity().compareTo(defect) != 0 || !Objects.equals(earlier.getReasonId(), reasonId)) {
                    throw new BusinessException(ErrorCode.CONFLICT, "같은 요청 번호로 다른 일을 이미 기록했습니다.");
                }
                return response(job);
            }
            if (Job.CANCELLED.equals(job.getJobStatus())) {
                throw new BusinessException(ErrorCode.CONFLICT, "취소한 작업입니다.");
            }
            requireReason(job.getProjectId(), reasonId, kind, defect);
            JobStep step = steps.findById(jobStepId).orElseThrow(JobService::notFound);
            OffsetDateTime now = OffsetDateTime.now();
            apply(step, kind, good, defect, now);
            if ("finish".equals(kind)) {
                requireChecks(step);
            }
            step.setLastUserId(actor);
            steps.saveAndFlush(step);
            record(step, requestId, kind, good, defect, reasonId, actor, now);
            boolean done = steps.findAllByJobIdInOrderByStepNo(List.of(job.getJobId())).stream()
                .allMatch(one -> JobStep.DONE.equals(one.getStepStatus()));
            if (done != Job.DONE.equals(job.getJobStatus())) {
                job.setJobStatus(done ? Job.DONE : Job.OPEN);
                job.setFinishedAt(done ? now : null);
                jobs.saveAndFlush(job);
            }
            return response(job);
        });
    }

    /** What was found at a check. The same one sent again changes nothing. Checking again is a new result, and the last one counts. */
    public JobResponse check(String jobStepId, StepCheckRequest request) {
        access.requireWrite(jobs.findProjectIdOfStep(jobStepId).orElseThrow(JobService::notFound));
        String actor = signIn.requireUserId();
        String requestId = Input.required(request.requestId(), "요청 번호", 100);
        String checkId = Input.required(request.checkId(), "확인", 50);
        BigDecimal value = Input.number(request.value(), "잰 값");
        String note = Input.optional(request.note(), "메모", 500);
        return writing.execute(status -> {
            Job job = jobs.lock(steps.findJobId(jobStepId).orElseThrow(JobService::notFound)).orElseThrow(JobService::notFound);
            JobStep step = steps.findById(jobStepId).orElseThrow(JobService::notFound);
            RoutingStepCheck check = checks.findById(checkId).filter(one -> one.getRoutingStepId().equals(step.getRoutingStepId()))
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "이 단계의 확인이 아닙니다."));
            boolean passed = passed(check, value, request.passed());
            JobStepCheck earlier = results.findByJobStepIdAndRequestId(jobStepId, requestId).orElse(null);
            if (earlier != null) {
                if (!earlier.getRoutingStepCheckId().equals(checkId) || !Objects.equals(Input.plain(earlier.getMeasuredValue()), value)
                    || earlier.isPassed() != passed || !Objects.equals(earlier.getNote(), note)) {
                    throw new BusinessException(ErrorCode.CONFLICT, "같은 요청 번호로 다른 일을 이미 기록했습니다.");
                }
                return response(job);
            }
            if (Job.CANCELLED.equals(job.getJobStatus())) {
                throw new BusinessException(ErrorCode.CONFLICT, "취소한 작업입니다.");
            }
            if (JobStep.DONE.equals(step.getStepStatus())) {
                throw new BusinessException(ErrorCode.CONFLICT, "이미 끝난 단계입니다.");
            }
            JobStepCheck result = new JobStepCheck();
            result.setJobStepId(jobStepId);
            result.setRoutingStepCheckId(checkId);
            result.setRequestId(requestId);
            result.setMeasuredValue(value);
            result.setPassed(passed);
            result.setNote(note);
            result.setUserId(actor);
            result.setHappenedAt(OffsetDateTime.now());
            results.saveAndFlush(result);
            return response(job);
        });
    }

    private static boolean passed(RoutingStepCheck check, BigDecimal value, Boolean said) {
        if (check.isMeasured() != (value != null)) {
            throw Input.bad(check.isMeasured() ? check.getCheckName() + "의 값을 숫자로 적으세요." : check.getCheckName() + "은(는) 값을 적지 않는 확인입니다.");
        }
        if (check.hasLimits()) {
            if (said != null) {
                throw Input.bad(check.getCheckName() + "은(는) 한계로 판정합니다.");
            }
            return check.holds(value);
        }
        if (said == null) {
            throw Input.bad(check.getCheckName() + "이(가) 맞는지 고르세요.");
        }
        return said;
    }

    /** A result outside the limits still counts as checked, as in FlowMat: it is for the foreman to see, not for the operator to hide. */
    private void requireChecks(JobStep step) {
        Set<String> checked = results.findLatest(List.of(step.getJobStepId())).stream().map(JobStepCheck::getRoutingStepCheckId)
            .collect(Collectors.toSet());
        String missing = checks.findAllByRoutingStepIdInOrderByCheckNo(List.of(step.getRoutingStepId())).stream()
            .filter(one -> one.isRequired() && !checked.contains(one.getRoutingStepCheckId())).map(RoutingStepCheck::getCheckName)
            .collect(Collectors.joining(", "));
        if (!missing.isEmpty()) {
            throw new BusinessException(ErrorCode.CONFLICT, "아직 확인하지 않은 것이 있습니다: " + missing);
        }
    }

    /** One of the project's reasons of the kind the press takes. A switched-off one still counts: the press may be an old one. */
    private void requireReason(String projectId, String reasonId, String kind, BigDecimal defect) {
        if (reasonId == null) {
            return;
        }
        String takes = "pause".equals(kind) ? Reason.PAUSE : defect.signum() != 0 ? Reason.DEFECT : null;
        if (takes == null) {
            throw Input.bad("이 기록은 사유를 받지 않습니다.");
        }
        reasons.findById(reasonId).filter(one -> projectId.equals(one.getProjectId()) && takes.equals(one.getReasonKind()))
            .orElseThrow(() -> Input.bad("목록에 없는 사유입니다."));
    }

    private static BigDecimal quantity(String kind, BigDecimal value, String label) {
        BigDecimal number = value == null ? BigDecimal.ZERO : value;
        switch (kind) {
            case "report", "finish" -> Input.notNegative(number, label + " 수량");
            case "correct" -> Input.notNegative(number.abs(), label + " 수량");
            default -> {
                if (number.signum() != 0) {
                    throw Input.bad("이 단추는 수량을 받지 않습니다.");
                }
            }
        }
        return Input.plain(number);
    }

    private static void apply(JobStep step, String kind, BigDecimal good, BigDecimal defect, OffsetDateTime now) {
        String from = step.getStepStatus();
        boolean fits = switch (kind) {
            case "start" -> JobStep.READY.equals(from) || JobStep.PAUSED.equals(from);
            case "pause" -> JobStep.RUNNING.equals(from);
            case "report", "finish" -> STARTED.contains(from);
            case "correct" -> !JobStep.READY.equals(from);
            default -> JobStep.DONE.equals(from);
        };
        if (!fits) {
            throw new BusinessException(ErrorCode.CONFLICT, switch (from) {
                case JobStep.READY -> "아직 시작하지 않은 단계입니다.";
                case JobStep.RUNNING -> "이미 하고 있는 단계입니다.";
                case JobStep.PAUSED -> "멈춰 있는 단계입니다.";
                default -> "이미 끝난 단계입니다.";
            });
        }
        if (Set.of("report", "correct").contains(kind) && good.signum() == 0 && defect.signum() == 0) {
            throw Input.bad("수량을 넣으세요.");
        }
        BigDecimal goodTotal = step.getGoodQuantity().add(good);
        BigDecimal defectTotal = step.getDefectQuantity().add(defect);
        if (goodTotal.signum() < 0 || defectTotal.signum() < 0) {
            throw Input.bad("지금까지 적은 수량보다 많이 뺄 수 없습니다.");
        }
        Input.notNegative(goodTotal, "양품 합계");
        Input.notNegative(defectTotal, "불량 합계");
        if ("finish".equals(kind) && goodTotal.signum() == 0 && defectTotal.signum() == 0) {
            throw Input.bad("만든 수량을 넣으세요.");
        }
        step.setGoodQuantity(goodTotal);
        step.setDefectQuantity(defectTotal);
        switch (kind) {
            case "start" -> step.run(now);
            case "pause" -> step.stop(JobStep.PAUSED, now);
            case "finish" -> step.stop(JobStep.DONE, now);
            case "reopen" -> step.setStepStatus(JobStep.PAUSED);
            default -> {
            }
        }
    }

    private void record(JobStep step, String requestId, String kind, BigDecimal good, BigDecimal defect, String reasonId, String actor,
                        OffsetDateTime now) {
        JobStepEvent event = new JobStepEvent();
        event.setJobStepId(step.getJobStepId());
        event.setRequestId(requestId);
        event.setEventKind(kind);
        event.setGoodQuantity(good);
        event.setDefectQuantity(defect);
        event.setReasonId(reasonId);
        event.setUserId(actor);
        event.setHappenedAt(now);
        events.saveAndFlush(event);
    }

    private JobResponse response(Job job) {
        return responses(List.of(job)).getFirst();
    }

    private List<JobResponse> responses(List<Job> some) {
        LocalDate today = LocalDate.now(zone);
        OffsetDateTime now = OffsetDateTime.now();
        Map<String, Item> itemById = byId(items.findAllById(ids(some, Job::getItemId)), Item::getItemId);
        Map<String, RoutingRevision> revisionById = byId(revisions.findAllById(ids(some, Job::getRoutingRevisionId)),
            RoutingRevision::getRoutingRevisionId);
        List<JobStep> all = steps.findAllByJobIdInOrderByStepNo(ids(some, Job::getJobId));
        Map<String, RoutingStep> routingById = byId(routingSteps.findAllById(ids(all, JobStep::getRoutingStepId)), RoutingStep::getRoutingStepId);
        Map<String, List<RoutingStepCheck>> checksByStep = checks.findAllByRoutingStepIdInOrderByCheckNo(routingById.keySet()).stream()
            .collect(Collectors.groupingBy(RoutingStepCheck::getRoutingStepId));
        Map<String, JobStepCheck> found = checksByStep.isEmpty() ? Map.of() : results.findLatest(ids(all, JobStep::getJobStepId)).stream()
            .collect(Collectors.toMap(one -> one.getJobStepId() + "|" + one.getRoutingStepCheckId(), Function.identity()));
        Map<String, List<JobStep>> byJob = all.stream().collect(Collectors.groupingBy(JobStep::getJobId));
        return some.stream().map(job -> {
            Item item = itemById.get(job.getItemId());
            BigDecimal base = revisionById.get(job.getRoutingRevisionId()).getBaseQuantity();
            return new JobResponse(job.getJobId(), job.getJobNo(), item.getItemId(), item.getItemCode(), item.getItemName(),
                item.getUnitCode(), job.getRoutingRevisionId(), Input.plain(job.getTargetQuantity()), job.getWorkDate(), job.getNote(),
                job.getJobStatus(), Job.OPEN.equals(job.getJobStatus()) && job.getWorkDate().isBefore(today),
                byJob.getOrDefault(job.getJobId(), List.of()).stream().map(step -> {
                    RoutingStep says = routingById.get(step.getRoutingStepId());
                    BigDecimal standard = says.getSetupMinutes().add(says.getRunMinutes().multiply(job.getTargetQuantity())
                        .divide(base, 1, RoundingMode.HALF_UP));
                    return new JobResponse.Step(step.getJobStepId(), step.getStepNo(), says.getStepName(), says.getWorkCenter(),
                        says.getEquipmentId(), says.getEquipmentName(), says.getWorkCondition(), step.getStepStatus(), Input.plain(step.getGoodQuantity()),
                        Input.plain(step.getDefectQuantity()), step.workedSecondsAt(now), Input.plain(standard), step.getLastUserId(),
                        checksByStep.getOrDefault(step.getRoutingStepId(), List.of()).stream()
                            .map(one -> check(one, found.get(step.getJobStepId() + "|" + one.getRoutingStepCheckId()))).toList());
                }).toList());
        }).toList();
    }

    private static JobResponse.Check check(RoutingStepCheck one, JobStepCheck result) {
        return new JobResponse.Check(one.getRoutingStepCheckId(), one.getCheckName(), one.isMeasured(), one.getUnit(),
            Input.plain(one.getLowerLimit()), Input.plain(one.getUpperLimit()), one.isRequired(), result == null ? null : result.isPassed(),
            result == null ? null : Input.plain(result.getMeasuredValue()), result == null ? null : result.getNote(),
            result == null ? null : result.getUserId(), result == null ? null : result.getHappenedAt());
    }

    private static <T> Set<String> ids(Collection<T> some, Function<T, String> id) {
        return some.stream().map(id).filter(Objects::nonNull).collect(Collectors.toSet());
    }

    private static <T> Map<String, T> byId(List<T> some, Function<T, String> id) {
        return some.stream().collect(Collectors.toMap(id, Function.identity()));
    }

    private static BusinessException notFound() {
        return new BusinessException(ErrorCode.NOT_FOUND);
    }
}
