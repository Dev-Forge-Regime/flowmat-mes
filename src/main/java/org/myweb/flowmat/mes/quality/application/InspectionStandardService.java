package org.myweb.flowmat.mes.quality.application;

import java.math.BigDecimal;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.myweb.flowmat.mes.identity.ProjectAccess;
import org.myweb.flowmat.mes.identity.SignIn;
import org.myweb.flowmat.mes.quality.api.dto.request.InspectionStandardRequest;
import org.myweb.flowmat.mes.quality.api.dto.request.QualityInspectionCreateRequest;
import org.myweb.flowmat.mes.quality.api.dto.response.InspectionStandardResponse;
import org.myweb.flowmat.mes.quality.api.dto.response.JobQualityChecklistResponse;
import org.myweb.flowmat.mes.quality.domain.entity.InspectionStandard;
import org.myweb.flowmat.mes.quality.domain.entity.QualityInspection;
import org.myweb.flowmat.mes.quality.repository.InspectionStandardRepository;
import org.myweb.flowmat.mes.quality.repository.QualityInspectionRepository;
import org.myweb.flowmat.mes.global.BusinessException;
import org.myweb.flowmat.mes.global.ErrorCode;
import org.myweb.flowmat.mes.global.IdGenerator;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Inspection standards (docs/domain/inspection-standard.md, benchmark FM-MFG-004): per item, which checks to run, with
 * what limits, and whether every job of the item must record them. An inspection that names a standard
 * takes its check, limits and unit from it; a job's checklist shows which of its items' checks are done.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class InspectionStandardService {

    public static final List<String> STAGES = List.of("receipt", "production", "any");
    private static final String NOT_DELETED = "N";
    private static final String DELETED = "Y";

    private final InspectionStandardRepository standardRepository;
    private final QualityInspectionRepository inspectionRepository;
    private final QualityItems items;
    private final QualityJobs jobs;
    private final ProjectAccess projectAccessService;
    private final SignIn signIn;
    private final IdGenerator idGenerator;

    /** The project's standards, or one item's, by item code and then check. */
    public List<InspectionStandardResponse> list(String projectId, String itemId) {
        String project = required(projectId, "projectId");
        projectAccessService.requireRead(project);
        String item = trimToNull(itemId);
        List<InspectionStandard> standards = standardRepository.findAllByProjectIdAndDeletedYn(project, NOT_DELETED).stream()
            .filter(standard -> item == null || item.equals(standard.getItemId()))
            .toList();
        Map<String, ItemView> views = items(standards.stream().map(InspectionStandard::getItemId).collect(Collectors.toSet()));
        return standards.stream()
            .sorted(Comparator.comparing((InspectionStandard standard) -> code(views.get(standard.getItemId())))
                .thenComparing(standard -> standard.getInspectionType().toLowerCase(Locale.ROOT))
                .thenComparing(standard -> STAGES.indexOf(standard.getStage())))
            .map(standard -> toResponse(standard, views.get(standard.getItemId())))
            .toList();
    }

    @Transactional
    public InspectionStandardResponse create(InspectionStandardRequest request) {
        String projectId = required(request.projectId(), "projectId");
        projectAccessService.requireWrite(projectId);
        ItemView item = items.findProjectItem(projectId, required(request.itemId(), "itemId"))
            .orElseThrow(() -> new BusinessException(ErrorCode.BAD_REQUEST, "The item was not found in this project."));
        InspectionStandard standard = new InspectionStandard();
        standard.setStandardId(idGenerator.generate());
        standard.setProjectId(projectId);
        standard.setItemId(item.itemId());
        standard.setActiveYn("Y");
        standard.setDeletedYn(NOT_DELETED);
        apply(standard, request);
        requireNoOverlap(standard, item);
        standard.setCreatedBy(signIn.requireUserId());
        return toResponse(standardRepository.saveAndFlush(standard), item);
    }

    @Transactional
    public InspectionStandardResponse update(String standardId, InspectionStandardRequest request) {
        InspectionStandard standard = findLive(standardId);
        projectAccessService.requireWrite(standard.getProjectId());
        if (trimToNull(request.itemId()) != null && !request.itemId().trim().equals(standard.getItemId())) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "A standard keeps its item; add a new one for the other item.");
        }
        apply(standard, request);
        if (request.active() != null) {
            standard.setActiveYn(request.active() ? "Y" : "N");
        }
        ItemView item = items.findItems(List.of(standard.getItemId())).get(standard.getItemId());
        requireNoOverlap(standard, item);
        standard.setUpdatedBy(signIn.requireUserId());
        return toResponse(standardRepository.saveAndFlush(standard), item);
    }

    /** Inspections that followed the standard keep pointing at it; it only stops being offered and checked. */
    @Transactional
    public void delete(String standardId) {
        InspectionStandard standard = findLive(standardId);
        projectAccessService.requireWrite(standard.getProjectId());
        standard.setDeletedYn(DELETED);
        standard.setUpdatedBy(signIn.requireUserId());
        standardRepository.save(standard);
    }

    /**
     * The active production checks of the item this job makes, each with the latest inspection of the job that followed the standard
     * or recorded the same check on the same item. Required checks first.
     */
    public JobQualityChecklistResponse checklist(String jobId) {
        JobView job = jobs.findJob(required(jobId, "jobId"))
            .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        projectAccessService.requireRead(job.projectId());
        Set<String> outputs = Set.of(job.targetItemId());
        List<InspectionStandard> standards = standardRepository.findAllByItemIdInAndDeletedYn(outputs, NOT_DELETED).stream()
                .filter(standard -> "Y".equals(standard.getActiveYn()) && !"receipt".equals(standard.getStage()))
                .toList();
        List<QualityInspection> inspections = inspectionRepository.findAllByJobIdOrderByInspectedAtDesc(job.jobId());
        Map<String, ItemView> views = items(outputs);
        List<JobQualityChecklistResponse.Line> lines = standards.stream()
            .sorted(Comparator.comparing((InspectionStandard standard) -> !"Y".equals(standard.getRequiredYn()))
                .thenComparing(standard -> code(views.get(standard.getItemId())))
                .thenComparing(standard -> standard.getInspectionType().toLowerCase(Locale.ROOT)))
            .map(standard -> line(standard, views.get(standard.getItemId()), latest(standard, inspections)))
            .toList();
        int required = (int) lines.stream().filter(JobQualityChecklistResponse.Line::required).count();
        int requiredPassed = (int) lines.stream().filter(line -> line.required() && QualityInspection.PASS.equals(line.status())).count();
        int requiredMissing = (int) lines.stream().filter(line -> line.required() && "missing".equals(line.status())).count();
        int failed = (int) lines.stream().filter(line -> QualityInspection.FAIL.equals(line.status())).count();
        return new JobQualityChecklistResponse(job.jobId(), required, requiredPassed, requiredMissing, failed, lines);
    }

    /** The standard an inspection names: live, active and in the project. */
    InspectionStandard requireUsable(String projectId, String standardId) {
        InspectionStandard standard = standardRepository.findByStandardIdAndDeletedYn(standardId, NOT_DELETED)
            .filter(found -> projectId.equals(found.getProjectId()))
            .orElseThrow(() -> new BusinessException(ErrorCode.BAD_REQUEST, "The inspection standard was not found in this project."));
        if (!"Y".equals(standard.getActiveYn())) {
            throw new BusinessException(ErrorCode.CONFLICT, "The " + standard.getInspectionType() + " standard is inactive.");
        }
        return standard;
    }

    /**
     * The request with the standard's check, limits and unit, and the standard named. A request that sends a different
     * check, other limits or another unit is refused rather than quietly overridden.
     */
    static QualityInspectionCreateRequest applyTo(InspectionStandard standard, QualityInspectionCreateRequest request) {
        if (!standard.getInspectionType().equalsIgnoreCase(request.inspectionType().trim())) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "This standard is for " + standard.getInspectionType()
                + "; record that check or leave the standard out.");
        }
        if (differs(request.standardMin(), standard.getStandardMin()) || differs(request.standardMax(), standard.getStandardMax())) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "The standard sets the limits; leave them empty or send the same.");
        }
        String unit = trimToNull(request.unit());
        if (unit != null && standard.getUnit() != null && !unit.equalsIgnoreCase(standard.getUnit())) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "The standard measures in " + standard.getUnit() + ".");
        }
        return new QualityInspectionCreateRequest(
            request.projectId(), request.jobId(), request.lotId(), request.itemId(),
            standard.getInspectionType(), request.result(), request.measuredValue(),
            standard.getStandardMin(), standard.getStandardMax(),
            standard.getUnit() != null ? standard.getUnit() : unit,
            request.note(), request.quarantineLot(), standard.getStandardId(), request.requestId());
    }

    private void apply(InspectionStandard standard, InspectionStandardRequest request) {
        standard.setInspectionType(required(request.inspectionType(), "inspectionType"));
        String stage = trimToNull(request.stage()) == null ? "production" : request.stage().trim().toLowerCase(Locale.ROOT);
        if (!STAGES.contains(stage)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "stage must be one of " + String.join(", ", STAGES) + ".");
        }
        standard.setStage(stage);
        BigDecimal standardMin = QualityNumbers.requireStorable(request.standardMin(), "standardMin");
        BigDecimal standardMax = QualityNumbers.requireStorable(request.standardMax(), "standardMax");
        if (standardMin != null && standardMax != null && standardMin.compareTo(standardMax) > 0) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "The lower limit is above the upper limit.");
        }
        standard.setStandardMin(standardMin);
        standard.setStandardMax(standardMax);
        standard.setUnit(trimToNull(request.unit()));
        standard.setRequiredYn(Boolean.TRUE.equals(request.required()) ? "Y" : "N");
        standard.setNote(trimToNull(request.note()));
    }

    /** One standard per item and check at a time: two stages overlap when they are equal or either is "any". */
    private void requireNoOverlap(InspectionStandard candidate, ItemView item) {
        for (InspectionStandard other : standardRepository.findAllByItemIdAndDeletedYn(candidate.getItemId(), NOT_DELETED)) {
            boolean overlaps = other.getStage().equals(candidate.getStage())
                || "any".equals(other.getStage()) || "any".equals(candidate.getStage());
            if (!other.getStandardId().equals(candidate.getStandardId())
                && other.getInspectionType().equalsIgnoreCase(candidate.getInspectionType()) && overlaps) {
                throw new BusinessException(ErrorCode.CONFLICT, code(item) + " already has a " + other.getInspectionType()
                    + " standard for " + other.getStage() + ".");
            }
        }
    }

    private static QualityInspection latest(InspectionStandard standard, List<QualityInspection> newestFirst) {
        return newestFirst.stream()
            .filter(inspection -> standard.getStandardId().equals(inspection.getStandardId())
                || (inspection.getStandardId() == null && standard.getItemId().equals(inspection.getItemId())
                    && standard.getInspectionType().equalsIgnoreCase(inspection.getInspectionType())))
            .findFirst()
            .orElse(null);
    }

    private static JobQualityChecklistResponse.Line line(InspectionStandard standard, ItemView item, QualityInspection inspection) {
        return new JobQualityChecklistResponse.Line(
            standard.getStandardId(),
            standard.getItemId(),
            item == null ? null : item.itemCode(),
            item == null ? null : item.itemName(),
            standard.getInspectionType(),
            standard.getStage(),
            standard.getStandardMin(),
            standard.getStandardMax(),
            standard.getUnit(),
            "Y".equals(standard.getRequiredYn()),
            inspection == null ? "missing" : inspection.getResultStatus(),
            inspection == null ? null : inspection.getInspectionId(),
            inspection == null ? null : inspection.getMeasuredValue(),
            inspection == null ? null : inspection.getInspectedAt()
        );
    }

    private static InspectionStandardResponse toResponse(InspectionStandard standard, ItemView item) {
        return new InspectionStandardResponse(
            standard.getStandardId(),
            standard.getProjectId(),
            standard.getItemId(),
            item == null ? null : item.itemCode(),
            item == null ? null : item.itemName(),
            standard.getInspectionType(),
            standard.getStage(),
            standard.getStandardMin(),
            standard.getStandardMax(),
            standard.getUnit(),
            "Y".equals(standard.getRequiredYn()),
            "Y".equals(standard.getActiveYn()),
            standard.getNote()
        );
    }

    private Map<String, ItemView> items(Set<String> itemIds) {
        return items.findItems(itemIds);
    }

    private InspectionStandard findLive(String standardId) {
        return standardRepository.findByStandardIdAndDeletedYn(required(standardId, "standardId"), NOT_DELETED)
            .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    }

    private static String code(ItemView item) {
        return item == null ? "" : item.itemCode();
    }

    private static boolean differs(BigDecimal sent, BigDecimal standard) {
        return sent != null && (standard == null || sent.compareTo(standard) != 0);
    }

    private static String required(String value, String field) {
        String text = trimToNull(value);
        if (text == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, field + " is required.");
        }
        return text;
    }

    private static String trimToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
