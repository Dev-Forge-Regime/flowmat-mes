package org.myweb.flowmat.mes.routing;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.myweb.flowmat.mes.equipment.domain.entity.Equipment;
import org.myweb.flowmat.mes.equipment.repository.EquipmentRepository;
import org.myweb.flowmat.mes.global.BusinessException;
import org.myweb.flowmat.mes.global.ErrorCode;
import org.myweb.flowmat.mes.global.IdGenerator;
import org.myweb.flowmat.mes.global.Input;
import org.myweb.flowmat.mes.identity.ProjectAccess;
import org.myweb.flowmat.mes.identity.SignIn;
import org.myweb.flowmat.mes.item.Item;
import org.myweb.flowmat.mes.item.ItemRepository;
import org.myweb.flowmat.mes.routing.dto.RevisionApproveRequest;
import org.myweb.flowmat.mes.routing.dto.RevisionCreateRequest;
import org.myweb.flowmat.mes.routing.dto.RevisionResponse;
import org.myweb.flowmat.mes.routing.dto.RevisionRetireRequest;
import org.myweb.flowmat.mes.routing.dto.RevisionSaveRequest;
import org.myweb.flowmat.mes.routing.dto.RoutingCreateRequest;
import org.myweb.flowmat.mes.routing.dto.RoutingResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Routings and their revisions (docs/routing.md). The rules are those of FlowMat's BOM revisions: a draft is edited, an approved
 * revision is fixed, and an item's approved revisions never cover the same day.
 *
 * <p>Access may be asked over the network, so it is asked before the transaction: a slow answer then holds no connection and no
 * lock. What is asked about, the project of a routing, never changes.
 */
@Service
public class RoutingService {
    private static final int MAX_STEPS = 100;
    private static final int MAX_MATERIALS = 100;
    private static final int MAX_CHECKS = 20;

    private final RoutingRepository routings;
    private final RoutingRevisionRepository revisions;
    private final RoutingStepRepository steps;
    private final RoutingStepMaterialRepository materials;
    private final RoutingStepCheckRepository checks;
    private final ItemRepository items;
    private final EquipmentRepository equipment;
    private final ProjectAccess access;
    private final SignIn signIn;
    private final IdGenerator ids;
    private final ZoneId zone;
    private final TransactionTemplate reading;
    private final TransactionTemplate writing;

    public RoutingService(RoutingRepository routings, RoutingRevisionRepository revisions, RoutingStepRepository steps,
                          RoutingStepMaterialRepository materials, RoutingStepCheckRepository checks, ItemRepository items, EquipmentRepository equipment,
                          ProjectAccess access, SignIn signIn,
                          IdGenerator ids, @Value("${mes.zone:Asia/Seoul}") ZoneId zone,
                          PlatformTransactionManager transactions) {
        this.routings = routings;
        this.revisions = revisions;
        this.steps = steps;
        this.materials = materials;
        this.checks = checks;
        this.items = items;
        this.equipment = equipment;
        this.access = access;
        this.signIn = signIn;
        this.ids = ids;
        this.zone = zone;
        this.reading = new TransactionTemplate(transactions);
        this.reading.setReadOnly(true);
        this.writing = new TransactionTemplate(transactions);
    }

    /** The project's routings by item code. */
    public List<RoutingResponse> list(String projectId) {
        access.requireRead(projectId);
        return reading.execute(status -> {
            List<Routing> all = routings.findAllByProjectId(projectId);
            Map<String, Item> byId = itemsById(all.stream().map(Routing::getItemId).toList());
            Map<String, List<RoutingRevision>> byRouting = revisions
                .findAllByRoutingIdInOrderByRevisionNoDesc(all.stream().map(Routing::getRoutingId).toList()).stream()
                .collect(Collectors.groupingBy(RoutingRevision::getRoutingId));
            return all.stream().map(one -> response(one, byId.get(one.getItemId()), byRouting.getOrDefault(one.getRoutingId(), List.of())))
                .sorted(Comparator.comparing(RoutingResponse::itemCode)).toList();
        });
    }

    public RoutingResponse get(String routingId) {
        access.requireRead(routings.findById(routingId).orElseThrow(RoutingService::notFound).getProjectId());
        return reading.execute(status -> {
            Routing routing = routings.findById(routingId).orElseThrow(RoutingService::notFound);
            return response(routing);
        });
    }

    /** An item's routing, with an empty first draft. */
    public RoutingResponse create(RoutingCreateRequest request) {
        String project = Input.required(request.projectId(), "프로젝트", 50);
        access.requireWrite(project);
        String actor = signIn.requireUserId();
        return writing.execute(status -> {
            Item item = items.findById(Input.required(request.itemId(), "품목", 50)).filter(one -> project.equals(one.getProjectId()))
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "품목을 찾을 수 없습니다."));
            if (routings.findByProjectIdAndItemId(project, item.getItemId()).isPresent()) {
                throw new BusinessException(ErrorCode.CONFLICT, item.getItemCode() + "의 공정 순서가 이미 있습니다.");
            }
            Routing routing = new Routing();
            routing.setRoutingId(ids.generate());
            routing.setProjectId(project);
            routing.setItemId(item.getItemId());
            routing.setCreatedBy(actor);
            routing.setCreatedAt(OffsetDateTime.now());
            // The row that is saved is the returned one, and the draft's number is counted on it.
            Routing saved = routings.saveAndFlush(routing);
            newDraft(saved, actor);
            return response(saved);
        });
    }

    /** A new draft after the last revision, copied from another one or empty. A routing has one draft at a time. */
    public RevisionResponse createRevision(String routingId, RevisionCreateRequest request) {
        access.requireWrite(routings.findById(routingId).orElseThrow(RoutingService::notFound).getProjectId());
        String actor = signIn.requireUserId();
        return writing.execute(status -> {
            Routing routing = routings.lock(routingId).orElseThrow(RoutingService::notFound);
            List<RoutingRevision> existing = revisions.findAllByRoutingIdOrderByRevisionNoDesc(routingId);
            existing.stream().filter(one -> one.getRevisionStatus() == RoutingStatus.DRAFT).findFirst().ifPresent(draft -> {
                throw new BusinessException(ErrorCode.CONFLICT, draft.getRevisionNo() + "판 초안이 이미 있습니다. 그것을 고치거나 지우세요.");
            });
            RoutingRevision from = null;
            if (request != null && request.copyFromRevisionId() != null) {
                from = existing.stream().filter(one -> one.getRoutingRevisionId().equals(request.copyFromRevisionId())).findFirst()
                    .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "베낄 판을 찾을 수 없습니다."));
            }
            RoutingRevision draft = newDraft(routing, actor);
            if (from != null) {
                draft.setBaseQuantity(from.getBaseQuantity());
                copySteps(from, draft);
            }
            return response(routing, draft);
        });
    }

    public RevisionResponse getRevision(String revisionId) {
        access.requireRead(projectOf(revisionId));
        return reading.execute(status -> {
            RoutingRevision revision = revisions.findById(revisionId).orElseThrow(RoutingService::notFound);
            Routing routing = routings.findById(revision.getRoutingId()).orElseThrow(RoutingService::notFound);
            return response(routing, revision);
        });
    }

    /** The approved revision of the item in force on the day, today when none is given. */
    public RevisionResponse effective(String projectId, String itemId, LocalDate on) {
        access.requireRead(projectId);
        return reading.execute(status -> {
            LocalDate day = on == null ? LocalDate.now(zone) : on;
            Routing routing = routings.findByProjectIdAndItemId(projectId, itemId).orElseThrow(() -> noneInForce(day));
            return revisions.findAllByRoutingIdOrderByRevisionNoDesc(routing.getRoutingId()).stream()
                .filter(one -> one.getRevisionStatus() == RoutingStatus.APPROVED && one.covers(day)).findFirst()
                .map(one -> response(routing, one)).orElseThrow(() -> noneInForce(day));
        });
    }

    /** Replaces a draft's content. */
    public RevisionResponse save(String revisionId, RevisionSaveRequest request) {
        access.requireWrite(projectOf(revisionId));
        String actor = signIn.requireUserId();
        return writing.execute(status -> {
            Locked locked = lock(revisionId);
            RoutingRevision draft = locked.revision;
            requireVersion(draft, request.expectedVersion());
            requireDraft(draft);
            if (request.effectiveFrom() != null && request.effectiveTo() != null && request.effectiveTo().isBefore(request.effectiveFrom())) {
                throw Input.bad("끝나는 날이 시작하는 날보다 빠릅니다.");
            }
            draft.setBaseQuantity(Input.positive(request.baseQuantity(), "기준 수량"));
            draft.setEffectiveFrom(request.effectiveFrom());
            draft.setEffectiveTo(request.effectiveTo());
            draft.setNote(Input.optional(request.note(), "메모", 1000));
            replaceSteps(locked.routing, draft, request.steps() == null ? List.of() : request.steps());
            touch(draft, actor);
            return response(locked.routing, draft);
        });
    }

    /** Removes a draft. Approved revisions are retired instead, so what was made by them can still be read. */
    public void delete(String revisionId, Long expectedVersion) {
        access.requireWrite(projectOf(revisionId));
        writing.executeWithoutResult(status -> {
            Locked locked = lock(revisionId);
            requireVersion(locked.revision, expectedVersion);
            requireDraft(locked.revision);
            revisions.delete(locked.revision);
        });
    }

    /** The project's owner approves, as with BOMs. Every problem is reported at once. */
    public RevisionResponse approve(String revisionId, RevisionApproveRequest request) {
        access.requireOwner(projectOf(revisionId));
        String actor = signIn.requireUserId();
        return writing.execute(status -> {
            Locked locked = lock(revisionId);
            RoutingRevision draft = locked.revision;
            requireVersion(draft, request.expectedVersion());
            requireDraft(draft);
            List<String> problems = problems(locked.routing, draft);
            if (!problems.isEmpty()) {
                throw Input.bad("승인할 수 없습니다. " + String.join(" ", problems));
            }
            List<RoutingRevision> overlapping = revisions.findAllByRoutingIdOrderByRevisionNoDesc(draft.getRoutingId()).stream()
                .filter(one -> one.getRevisionStatus() == RoutingStatus.APPROVED && one.overlaps(draft)).toList();
            if (!overlapping.isEmpty() && !Boolean.TRUE.equals(request.endEarlier())) {
                throw new BusinessException(ErrorCode.CONFLICT, "승인된 " + label(overlapping) + "과(와) 기간이 겹칩니다."
                    + " 앞 판을 끝내고 승인하거나 이 판의 기간을 바꾸세요.");
            }
            overlapping.forEach(one -> endBefore(one, draft, actor));
            draft.setRevisionStatus(RoutingStatus.APPROVED);
            draft.setApprovedBy(actor);
            draft.setApprovedAt(OffsetDateTime.now());
            touch(draft, actor);
            return response(locked.routing, draft);
        });
    }

    /** Takes an approved revision out of use. Work that already follows it keeps it. */
    public RevisionResponse retire(String revisionId, RevisionRetireRequest request) {
        access.requireOwner(projectOf(revisionId));
        String actor = signIn.requireUserId();
        return writing.execute(status -> {
            Locked locked = lock(revisionId);
            RoutingRevision revision = locked.revision;
            requireVersion(revision, request.expectedVersion());
            if (revision.getRevisionStatus() != RoutingStatus.APPROVED) {
                throw new BusinessException(ErrorCode.CONFLICT, "승인된 판만 폐기할 수 있습니다.");
            }
            revision.setRetireReason(Input.required(request.reason(), "폐기하는 까닭", 500));
            revision.setRevisionStatus(RoutingStatus.RETIRED);
            revision.setRetiredBy(actor);
            revision.setRetiredAt(OffsetDateTime.now());
            touch(revision, actor);
            return response(locked.routing, revision);
        });
    }

    private String projectOf(String revisionId) {
        return revisions.findProjectId(revisionId).orElseThrow(RoutingService::notFound);
    }

    private record Locked(Routing routing, RoutingRevision revision) {
    }

    private Locked lock(String revisionId) {
        String routingId = revisions.findRoutingId(revisionId).orElseThrow(RoutingService::notFound);
        Routing routing = routings.lock(routingId).orElseThrow(RoutingService::notFound);
        // Read after the lock; someone may have deleted it while this waited.
        return new Locked(routing, revisions.findById(revisionId).orElseThrow(RoutingService::notFound));
    }

    private static void requireVersion(RoutingRevision revision, Long expected) {
        if (!Objects.equals(expected, revision.getVersion())) {
            throw new BusinessException(ErrorCode.CONFLICT);
        }
    }

    private static void requireDraft(RoutingRevision revision) {
        if (revision.getRevisionStatus() != RoutingStatus.DRAFT) {
            throw new BusinessException(ErrorCode.CONFLICT, revision.getRevisionNo() + "판은 초안이 아니라서 바꿀 수 없습니다. 새 판을 만드세요.");
        }
    }

    private RoutingRevision newDraft(Routing routing, String actor) {
        routing.setLastRevisionNo(routing.getLastRevisionNo() + 1);
        RoutingRevision draft = new RoutingRevision();
        draft.setRoutingRevisionId(ids.generate());
        draft.setRoutingId(routing.getRoutingId());
        draft.setRevisionNo(routing.getLastRevisionNo());
        draft.setRevisionStatus(RoutingStatus.DRAFT);
        draft.setBaseQuantity(BigDecimal.ONE);
        draft.setCreatedBy(actor);
        draft.setCreatedAt(OffsetDateTime.now());
        return revisions.saveAndFlush(draft);
    }

    private void copySteps(RoutingRevision from, RoutingRevision to) {
        List<RoutingStep> source = steps.findAllByRoutingRevisionIdOrderByStepNo(from.getRoutingRevisionId());
        Map<String, List<RoutingStepMaterial>> lines = materialsOf(source);
        Map<String, List<RoutingStepCheck>> looks = checksOf(source);
        for (RoutingStep one : source) {
            RoutingStep step = new RoutingStep();
            step.setRoutingStepId(ids.generate());
            step.setRoutingRevisionId(to.getRoutingRevisionId());
            step.setStepNo(one.getStepNo());
            step.setStepName(one.getStepName());
            step.setWorkCenter(one.getWorkCenter());
            step.setEquipmentId(one.getEquipmentId());
            step.setEquipmentName(one.getEquipmentName());
            step.setSetupMinutes(one.getSetupMinutes());
            step.setRunMinutes(one.getRunMinutes());
            step.setWorkCondition(one.getWorkCondition());
            steps.save(step);
            for (RoutingStepMaterial line : lines.getOrDefault(one.getRoutingStepId(), List.of())) {
                material(step, line.getLineNo(), line.getItemId(), line.getQuantity());
            }
            for (RoutingStepCheck look : looks.getOrDefault(one.getRoutingStepId(), List.of())) {
                check(step, look.getCheckNo(), look.getCheckName(), look.isMeasured(), look.getUnit(), look.getLowerLimit(),
                    look.getUpperLimit(), look.isRequired());
            }
        }
        materials.flush();
        checks.flush();
    }

    private void replaceSteps(Routing routing, RoutingRevision draft, List<RevisionSaveRequest.Step> requested) {
        if (requested.size() > MAX_STEPS) {
            throw Input.bad("단계는 " + MAX_STEPS + "개까지입니다.");
        }
        Map<String, Item> known = itemsById(requested.stream().filter(Objects::nonNull).filter(step -> step.materials() != null)
            .flatMap(step -> step.materials().stream()).filter(Objects::nonNull).map(RevisionSaveRequest.Material::itemId)
            .filter(Objects::nonNull).distinct().toList());
        steps.deleteSteps(draft.getRoutingRevisionId());
        int stepNo = 0;
        for (RevisionSaveRequest.Step one : requested) {
            stepNo++;
            if (one == null) {
                throw Input.bad(stepNo + "단계가 비어 있습니다.");
            }
            String at = stepNo + "단계의 ";
            RoutingStep step = new RoutingStep();
            step.setRoutingStepId(ids.generate());
            step.setRoutingRevisionId(draft.getRoutingRevisionId());
            step.setStepNo(stepNo);
            step.setStepName(Input.required(one.stepName(), at + "이름", 100));
            step.setWorkCenter(Input.optional(one.workCenter(), at + "작업장", 100));
            step.setEquipmentId(Input.optional(one.equipmentId(), at + "설비", 50));
            step.setEquipmentName(step.getEquipmentId() == null ? null : liveEquipment(routing, step.getEquipmentId())
                .orElseThrow(() -> Input.bad(at + "설비를 찾을 수 없습니다.")).getEquipmentName());
            step.setSetupMinutes(Input.notNegative(one.setupMinutes() == null ? BigDecimal.ZERO : one.setupMinutes(), at + "준비 시간"));
            step.setRunMinutes(Input.notNegative(one.runMinutes() == null ? BigDecimal.ZERO : one.runMinutes(), at + "작업 시간"));
            step.setWorkCondition(Input.optional(one.workCondition(), at + "작업 조건", 1000));
            steps.save(step);
            saveMaterials(routing, step, at, one.materials() == null ? List.of() : one.materials(), known);
            saveChecks(step, at, one.checks() == null ? List.of() : one.checks());
        }
        materials.flush();
        checks.flush();
    }

    private void saveChecks(RoutingStep step, String at, List<RevisionSaveRequest.Check> requested) {
        if (requested.size() > MAX_CHECKS) {
            throw Input.bad(at + "확인은 " + MAX_CHECKS + "개까지입니다.");
        }
        Set<String> seen = new HashSet<>();
        int checkNo = 0;
        for (RevisionSaveRequest.Check one : requested) {
            checkNo++;
            if (one == null) {
                throw Input.bad(at + checkNo + "번째 확인이 비어 있습니다.");
            }
            String name = Input.required(one.checkName(), at + checkNo + "번째 확인 이름", 200);
            if (!seen.add(name)) {
                throw Input.bad(at + "확인 " + name + "이(가) 두 번 있습니다.");
            }
            boolean measured = Boolean.TRUE.equals(one.measured());
            String unit = Input.optional(one.unit(), at + "확인 " + name + "의 단위", 30);
            BigDecimal lower = Input.number(one.lowerLimit(), at + "확인 " + name + "의 아래 한계");
            BigDecimal upper = Input.number(one.upperLimit(), at + "확인 " + name + "의 위 한계");
            if (!measured && (unit != null || lower != null || upper != null)) {
                throw Input.bad(at + "확인 " + name + "은(는) 값을 재지 않아 단위와 한계를 둘 수 없습니다.");
            }
            if (lower != null && upper != null && lower.compareTo(upper) > 0) {
                throw Input.bad(at + "확인 " + name + "의 아래 한계가 위 한계보다 큽니다.");
            }
            check(step, checkNo, name, measured, unit, lower, upper, !Boolean.FALSE.equals(one.required()));
        }
    }

    private void check(RoutingStep step, int checkNo, String name, boolean measured, String unit, BigDecimal lower, BigDecimal upper,
                       boolean required) {
        RoutingStepCheck check = new RoutingStepCheck();
        check.setRoutingStepCheckId(ids.generate());
        check.setRoutingStepId(step.getRoutingStepId());
        check.setCheckNo(checkNo);
        check.setCheckName(name);
        check.setMeasured(measured);
        check.setUnit(unit);
        check.setLowerLimit(lower);
        check.setUpperLimit(upper);
        check.setRequired(required);
        checks.save(check);
    }

    private void saveMaterials(Routing routing, RoutingStep step, String at, List<RevisionSaveRequest.Material> requested,
                               Map<String, Item> known) {
        if (requested.size() > MAX_MATERIALS) {
            throw Input.bad(at + "자재는 " + MAX_MATERIALS + "개까지입니다.");
        }
        Set<String> seen = new HashSet<>();
        int lineNo = 0;
        for (RevisionSaveRequest.Material one : requested) {
            lineNo++;
            Item item = one == null || one.itemId() == null ? null : known.get(one.itemId());
            if (item == null || !routing.getProjectId().equals(item.getProjectId())) {
                throw Input.bad(at + lineNo + "번째 자재를 찾을 수 없습니다.");
            }
            if (item.getItemId().equals(routing.getItemId())) {
                throw Input.bad(at + "자재 " + item.getItemCode() + "은(는) 이 공정이 만드는 품목입니다.");
            }
            if (!seen.add(item.getItemId())) {
                throw Input.bad(at + "자재 " + item.getItemCode() + "이(가) 두 번 있습니다.");
            }
            material(step, lineNo, item.getItemId(), Input.positive(one.quantity(), at + "자재 " + item.getItemCode() + "의 수량"));
        }
    }

    private void material(RoutingStep step, int lineNo, String itemId, BigDecimal quantity) {
        RoutingStepMaterial line = new RoutingStepMaterial();
        line.setRoutingStepMaterialId(ids.generate());
        line.setRoutingStepId(step.getRoutingStepId());
        line.setLineNo(lineNo);
        line.setItemId(itemId);
        line.setQuantity(quantity);
        materials.save(line);
    }

    private List<String> problems(Routing routing, RoutingRevision draft) {
        List<String> problems = new ArrayList<>();
        List<RoutingStep> all = steps.findAllByRoutingRevisionIdOrderByStepNo(draft.getRoutingRevisionId());
        List<RoutingStepMaterial> lines = materialsOf(all).values().stream().flatMap(List::stream).toList();
        Set<String> used = lines.stream().map(RoutingStepMaterial::getItemId).collect(Collectors.toCollection(TreeSet::new));
        used.add(routing.getItemId());
        itemsById(used).values().stream().filter(item -> !item.isActive()).map(Item::getItemCode).sorted()
            .forEach(code -> problems.add("품목 " + code + "을(를) 더는 쓰지 않습니다."));
        if (all.isEmpty()) {
            problems.add("단계를 하나 이상 넣으세요.");
        }
        for (RoutingStep step : all) {
            if (step.getWorkCenter() == null && step.getEquipmentId() == null) {
                problems.add(step.getStepNo() + "단계에 작업장이나 설비를 정하세요.");
            }
            if (step.getEquipmentId() != null && liveEquipment(routing, step.getEquipmentId())
                .filter(one -> !"inactive".equals(one.getEquipmentStatus())).isEmpty()) {
                problems.add(step.getStepNo() + "단계의 설비 " + step.getEquipmentName() + "을(를) 더는 쓰지 않습니다.");
            }
            if (step.getRunMinutes().signum() == 0 && step.getSetupMinutes().signum() == 0) {
                problems.add(step.getStepNo() + "단계에 표준 시간을 넣으세요.");
            }
        }
        return problems;
    }

    private Optional<Equipment> liveEquipment(Routing routing, String equipmentId) {
        return equipment.findByEquipmentIdAndDeletedYn(equipmentId, "N")
            .filter(one -> routing.getProjectId().equals(one.getProjectId()));
    }

    /** Ends an approved revision on the day before the new one starts; refuses when that is not a clean hand-over. */
    private void endBefore(RoutingRevision earlier, RoutingRevision next, String actor) {
        LocalDate from = next.getEffectiveFrom();
        boolean startsBefore = from != null && (earlier.getEffectiveFrom() == null || earlier.getEffectiveFrom().isBefore(from));
        boolean endsWithin = next.getEffectiveTo() == null
            || (earlier.getEffectiveTo() != null && !earlier.getEffectiveTo().isAfter(next.getEffectiveTo()));
        if (!startsBefore || !endsWithin) {
            throw new BusinessException(ErrorCode.CONFLICT, from == null ? "시작하는 날이 없어 앞 판을 끝낼 수 없습니다. 시작하는 날을 정하세요."
                : "승인된 " + label(List.of(earlier)) + "은(는) " + from + " 전날에 끝낼 수 없습니다. 이 판의 기간을 바꾸세요.");
        }
        earlier.setEffectiveTo(from.minusDays(1));
        touch(earlier, actor);
    }

    private static String label(List<RoutingRevision> some) {
        return some.stream().map(one -> one.getRevisionNo() + "판(" + one.period() + ")").collect(Collectors.joining(", "));
    }

    private void touch(RoutingRevision revision, String actor) {
        revision.setVersion(revision.getVersion() + 1);
        revision.setUpdatedBy(actor);
        revision.setUpdatedAt(OffsetDateTime.now());
        revisions.saveAndFlush(revision);
    }

    private Map<String, Item> itemsById(Collection<String> itemIds) {
        return items.findAllById(itemIds).stream().collect(Collectors.toMap(Item::getItemId, Function.identity()));
    }

    private Map<String, List<RoutingStepMaterial>> materialsOf(List<RoutingStep> some) {
        return materials.findAllByRoutingStepIdInOrderByLineNo(some.stream().map(RoutingStep::getRoutingStepId).toList()).stream()
            .collect(Collectors.groupingBy(RoutingStepMaterial::getRoutingStepId));
    }

    private Map<String, List<RoutingStepCheck>> checksOf(List<RoutingStep> some) {
        return checks.findAllByRoutingStepIdInOrderByCheckNo(some.stream().map(RoutingStep::getRoutingStepId).toList()).stream()
            .collect(Collectors.groupingBy(RoutingStepCheck::getRoutingStepId));
    }

    private RoutingResponse response(Routing routing) {
        return response(routing, items.findById(routing.getItemId()).orElseThrow(RoutingService::notFound),
            revisions.findAllByRoutingIdOrderByRevisionNoDesc(routing.getRoutingId()));
    }

    private RoutingResponse response(Routing routing, Item item, List<RoutingRevision> all) {
        LocalDate today = LocalDate.now(zone);
        String current = all.stream().filter(one -> one.getRevisionStatus() == RoutingStatus.APPROVED && one.covers(today)).findFirst()
            .map(RoutingRevision::getRoutingRevisionId).orElse(null);
        return new RoutingResponse(routing.getRoutingId(), routing.getProjectId(), item.getItemId(), item.getItemCode(),
            item.getItemName(), item.getUnitCode(), current, all.stream().map(one -> new RoutingResponse.Revision(
                one.getRoutingRevisionId(), one.getRevisionNo(), one.getRevisionStatus().code(), one.getEffectiveFrom(),
                one.getEffectiveTo(), one.getVersion())).toList());
    }

    private RevisionResponse response(Routing routing, RoutingRevision revision) {
        List<RoutingStep> all = steps.findAllByRoutingRevisionIdOrderByStepNo(revision.getRoutingRevisionId());
        Map<String, List<RoutingStepMaterial>> lines = materialsOf(all);
        Map<String, List<RoutingStepCheck>> looks = checksOf(all);
        Set<String> used = lines.values().stream().flatMap(List::stream).map(RoutingStepMaterial::getItemId).collect(Collectors.toSet());
        used.add(routing.getItemId());
        Map<String, Item> byId = itemsById(used);
        Item product = byId.get(routing.getItemId());
        return new RevisionResponse(revision.getRoutingRevisionId(), routing.getRoutingId(), routing.getProjectId(),
            product.getItemId(), product.getItemCode(), product.getItemName(), product.getUnitCode(), revision.getRevisionNo(),
            revision.getRevisionStatus().code(), Input.plain(revision.getBaseQuantity()), revision.getEffectiveFrom(),
            revision.getEffectiveTo(), revision.getNote(), revision.getSourceWorkflowRevisionId(), revision.getCreatedBy(),
            revision.getApprovedBy(), revision.getApprovedAt(), revision.getRetiredBy(), revision.getRetiredAt(),
            revision.getRetireReason(), revision.getVersion(),
            all.stream().map(step -> new RevisionResponse.Step(step.getRoutingStepId(), step.getStepNo(), step.getStepName(),
                step.getWorkCenter(), step.getEquipmentId(), step.getEquipmentName(), Input.plain(step.getSetupMinutes()),
                Input.plain(step.getRunMinutes()), step.getWorkCondition(),
                lines.getOrDefault(step.getRoutingStepId(), List.of()).stream().map(line -> {
                    Item item = byId.get(line.getItemId());
                    return new RevisionResponse.Material(item.getItemId(), item.getItemCode(), item.getItemName(), item.getUnitCode(),
                        item.isLotManaged(), Input.plain(line.getQuantity()));
                }).toList(),
                looks.getOrDefault(step.getRoutingStepId(), List.of()).stream().map(one -> new RevisionResponse.Check(one.getCheckName(),
                    one.isMeasured(), one.getUnit(), Input.plain(one.getLowerLimit()), Input.plain(one.getUpperLimit()), one.isRequired()))
                    .toList())).toList());
    }

    private static BusinessException notFound() {
        return new BusinessException(ErrorCode.NOT_FOUND);
    }

    private static BusinessException noneInForce(LocalDate day) {
        return new BusinessException(ErrorCode.NOT_FOUND, day + "에 쓸 승인된 공정 순서가 없습니다.");
    }
}
