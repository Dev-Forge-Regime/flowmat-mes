package org.myweb.flowmat.mes.quality.application;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.myweb.flowmat.mes.identity.ProjectAccess;
import org.myweb.flowmat.mes.identity.SignIn;
import org.myweb.flowmat.mes.lot.LotSource;
import org.myweb.flowmat.mes.lot.LotSource.Lot;
import org.myweb.flowmat.mes.quality.api.dto.request.DefectCreateRequest;
import org.myweb.flowmat.mes.quality.api.dto.request.DefectResolveRequest;
import org.myweb.flowmat.mes.quality.api.dto.request.QualityInspectionCreateRequest;
import org.myweb.flowmat.mes.quality.api.dto.response.DefectResponse;
import org.myweb.flowmat.mes.quality.api.dto.response.LotHoldResponse;
import org.myweb.flowmat.mes.quality.api.dto.response.QualityInspectionResponse;
import org.myweb.flowmat.mes.quality.domain.entity.DefectLog;
import org.myweb.flowmat.mes.quality.domain.entity.InspectionStandard;
import org.myweb.flowmat.mes.quality.domain.entity.LotHold;
import org.myweb.flowmat.mes.quality.domain.entity.QualityInspection;
import org.myweb.flowmat.mes.quality.repository.DefectLogRepository;
import org.myweb.flowmat.mes.quality.repository.LotHoldRepository;
import org.myweb.flowmat.mes.quality.repository.QualityInspectionRepository;
import org.myweb.flowmat.mes.global.BusinessException;
import org.myweb.flowmat.mes.global.ErrorCode;
import org.myweb.flowmat.mes.global.IdGenerator;
import org.myweb.flowmat.mes.global.util.InBatches;
import org.myweb.flowmat.mes.global.paging.ListPredicates;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Inspections and defects (docs/quality.md). Records only: holding a LOT is FlowMat's, and {@link LotHoldService} asks for it. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class QualityService {

    private static final Set<String> SEVERITIES = Set.of("minor", "major", "critical");

    private final QualityInspectionRepository inspectionRepository;
    private final DefectLogRepository defectLogRepository;
    private final ProjectAccess projectAccessService;
    private final SignIn signIn;
    private final QualityJobs jobs;
    private final LotSource lotSource;
    private final QualityItems items;
    private final IdGenerator idGenerator;
    private final InspectionStandardService inspectionStandardService;
    private final QualityRequests requests;
    private final LotHoldRepository holds;

    public List<QualityInspectionResponse> listInspections(String projectId, String jobId, String lotId, String itemId) {
        projectAccessService.requireRead(projectId);
        Map<String, String> wanted = about(projectId, jobId, lotId, itemId);
        return inspectionResponses(inspectionRepository.findAll((root, query, cb) -> ListPredicates.equal(cb, root, wanted),
            Sort.by(Sort.Direction.DESC, "inspectedAt")));
    }

    private static Map<String, String> about(String projectId, String jobId, String lotId, String itemId) {
        Map<String, String> wanted = new LinkedHashMap<>();
        wanted.put("projectId", projectId);
        wanted.put("jobId", trimToNull(jobId));
        wanted.put("lotId", trimToNull(lotId));
        wanted.put("itemId", trimToNull(itemId));
        return wanted;
    }

    List<QualityInspectionResponse> inspectionResponses(List<QualityInspection> inspections) {
        Names names = names(
            inspections.stream().map(QualityInspection::getJobId),
            inspections.stream().map(QualityInspection::getItemId));
        Map<String, LotHold> held = InBatches.of(inspections.stream().map(QualityInspection::getInspectionId).toList(), holds::findAllByInspectionIdIn)
            .stream().collect(Collectors.toMap(LotHold::getInspectionId, Function.identity()));
        return inspections.stream().map(inspection -> toResponse(inspection, names, held.get(inspection.getInspectionId()))).toList();
    }

    /** Saved with the inspection; {@link LotHoldService} sends it once both are. */
    private void hold(QualityInspection inspection) {
        LotHold hold = new LotHold();
        hold.setHoldId(idGenerator.generate());
        hold.setProjectId(inspection.getProjectId());
        hold.setInspectionId(inspection.getInspectionId());
        hold.setLotId(inspection.getLotId());
        hold.setLotNo(inspection.getLotNo());
        hold.setItemId(inspection.getItemId());
        hold.setHoldStatus(LotHold.WAITING);
        hold.setRequestedBy(inspection.getInspectedBy());
        hold.setRequestedAt(inspection.getInspectedAt());
        holds.saveAndFlush(hold);
    }

    @Transactional
    public QualityInspectionResponse recordInspection(QualityInspectionCreateRequest request) {
        String projectId = request.projectId().trim();
        projectAccessService.requireWrite(projectId);
        String actor = signIn.requireUserId();
        String requestId = requests.take(projectId, request.requestId());
        QualityInspection earlier = requestId == null ? null : inspectionRepository.findByProjectIdAndRequestId(projectId, requestId).orElse(null);
        if (earlier != null) {
            QualityRequests.requireSame(actor.equals(earlier.getInspectedBy())
                && earlier.getInspectionType().equalsIgnoreCase(request.inspectionType().trim())
                && QualityRequests.same(earlier.getMeasuredValue(), request.measuredValue())
                && QualityRequests.same(earlier.getLotId(), request.lotId()) && QualityRequests.same(earlier.getJobId(), request.jobId()));
            return inspectionResponses(List.of(earlier)).getFirst();
        }
        // A standard sets the check, its limits and unit, and names the item when nothing else does
        // (docs/domain/inspection-standard.md).
        InspectionStandard standard = trimToNull(request.standardId()) == null ? null
            : inspectionStandardService.requireUsable(projectId, request.standardId().trim());
        String itemId = standard != null && trimToNull(request.lotId()) == null && trimToNull(request.itemId()) == null
            ? standard.getItemId() : request.itemId();
        Target target = resolveTarget(projectId, request.jobId(), request.lotId(), itemId);
        if (target.job() == null && target.lot() == null && target.item() == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "Pick what was inspected: a LOT, a job or an item.");
        }
        if (standard != null) {
            if (target.item() == null || !standard.getItemId().equals(target.item().itemId())) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "This standard is for a different item.");
            }
            request = InspectionStandardService.applyTo(standard, request);
        }
        BigDecimal measuredValue = QualityNumbers.requireStorable(request.measuredValue(), "measuredValue");
        BigDecimal standardMin = QualityNumbers.requireStorable(request.standardMin(), "standardMin");
        BigDecimal standardMax = QualityNumbers.requireStorable(request.standardMax(), "standardMax");
        String result = decideResult(request);
        boolean quarantine = Boolean.TRUE.equals(request.quarantineLot());
        if (quarantine && !QualityInspection.FAIL.equals(result)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "Only a failed inspection quarantines its LOT.");
        }
        if (quarantine && target.lot() == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "Pick the LOT to quarantine.");
        }
        QualityInspection inspection = new QualityInspection();
        inspection.setInspectionId(idGenerator.generate());
        inspection.setProjectId(projectId);
        inspection.setRequestId(requestId);
        inspection.setJobId(target.job() == null ? null : target.job().jobId());
        inspection.setItemId(target.item() == null ? null : target.item().itemId());
        inspection.setLotId(target.lot() == null ? null : target.lot().lotId());
        inspection.setLotNo(target.lot() == null ? null : target.lot().lotNo());
        inspection.setInspectionType(request.inspectionType().trim());
        inspection.setResultStatus(result);
        inspection.setMeasuredValue(measuredValue);
        inspection.setStandardMin(standardMin);
        inspection.setStandardMax(standardMax);
        inspection.setUnit(trimToNull(request.unit()));
        inspection.setNote(trimToNull(request.note()));
        inspection.setInspectedBy(actor);
        inspection.setInspectedAt(OffsetDateTime.now());
        inspection.setStandardId(standard == null ? null : standard.getStandardId());
        QualityInspection saved = inspectionRepository.saveAndFlush(inspection);
        if (quarantine) {
            hold(saved);
        }
        return inspectionResponses(List.of(saved)).getFirst();
    }

    public List<DefectResponse> listDefects(String projectId, String jobId, String lotId, String itemId, boolean openOnly) {
        projectAccessService.requireRead(projectId);
        Map<String, String> wanted = about(projectId, jobId, lotId, itemId);
        return defectResponses(defectLogRepository.findAll((root, query, cb) -> openOnly
            // As DefectLog.isResolved says it.
            ? cb.and(ListPredicates.equal(cb, root, wanted), cb.or(cb.isNull(root.get("resolvedYn")), cb.notEqual(root.get("resolvedYn"), "Y")))
            : ListPredicates.equal(cb, root, wanted), Sort.by(Sort.Direction.DESC, "loggedAt")));
    }

    List<DefectResponse> defectResponses(List<DefectLog> defects) {
        Names names = names(
            defects.stream().map(DefectLog::getJobId),
            defects.stream().map(DefectLog::getItemId));
        return defects.stream().map(defect -> toResponse(defect, names)).toList();
    }

    @Transactional
    public DefectResponse logDefect(DefectCreateRequest request) {
        String projectId = request.projectId().trim();
        projectAccessService.requireWrite(projectId);
        String actor = signIn.requireUserId();
        String requestId = requests.take(projectId, request.requestId());
        DefectLog earlier = requestId == null ? null : defectLogRepository.findByProjectIdAndRequestId(projectId, requestId).orElse(null);
        if (earlier != null) {
            QualityRequests.requireSame(actor.equals(earlier.getLoggedBy()) && earlier.getDefectType().equals(request.defectType().trim())
                && QualityRequests.same(earlier.getQuantity(), request.quantity())
                && QualityRequests.same(earlier.getInspectionId(), request.inspectionId()));
            return defectResponses(List.of(earlier)).getFirst();
        }
        QualityInspection inspection = null;
        if (trimToNull(request.inspectionId()) != null) {
            inspection = inspectionRepository.findById(request.inspectionId().trim())
                .filter(found -> projectId.equals(found.getProjectId()))
                .orElseThrow(() -> new BusinessException(ErrorCode.BAD_REQUEST, "The inspection was not found in this project."));
        }
        Target target = resolveTarget(projectId,
            inherit("job", request.jobId(), inspection == null ? null : inspection.getJobId()),
            inherit("LOT", request.lotId(), inspection == null ? null : inspection.getLotId()),
            inherit("item", request.itemId(), inspection == null ? null : inspection.getItemId()));
        if (target.item() == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "Pick the item or LOT the defect was found in.");
        }
        BigDecimal quantity = QualityNumbers.requireStorable(request.quantity(), "quantity");
        if (quantity == null || quantity.signum() <= 0) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "The defective quantity must be more than 0.");
        }
        String severity = trimToNull(request.severity()) == null ? "minor" : request.severity().trim().toLowerCase(Locale.ROOT);
        if (!SEVERITIES.contains(severity)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "Severity must be minor, major or critical.");
        }

        OffsetDateTime now = OffsetDateTime.now();
        DefectLog defect = new DefectLog();
        defect.setDefectLogId(idGenerator.generate());
        defect.setProjectId(projectId);
        defect.setRequestId(requestId);
        defect.setInspectionId(inspection == null ? null : inspection.getInspectionId());
        defect.setJobId(target.job() == null ? null : target.job().jobId());
        defect.setItemId(target.item().itemId());
        defect.setLotId(target.lot() == null ? null : target.lot().lotId());
        defect.setLotNo(target.lot() == null ? null : target.lot().lotNo());
        defect.setDefectType(request.defectType().trim());
        defect.setQuantity(quantity);
        defect.setSeverity(severity);
        defect.setReason(trimToNull(request.reason()));
        defect.setResolvedYn("N");
        defect.setDetectedAt(now);
        defect.setLoggedAt(now);
        defect.setLoggedBy(actor);
        DefectLog saved = defectLogRepository.save(defect);
        return toResponse(saved, names(
            Stream.of(saved.getJobId()), Stream.of(saved.getItemId())));
    }

    @Transactional
    public DefectResponse resolveDefect(String defectLogId, DefectResolveRequest request) {
        DefectLog defect = defectLogRepository.findForUpdate(defectLogId)
            .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        projectAccessService.requireWrite(defect.getProjectId());
        if (defect.isResolved()) {
            throw new BusinessException(ErrorCode.CONFLICT, "This defect was already resolved.");
        }
        String actionTaken = trimToNull(request.actionTaken());
        if (actionTaken == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "Say what was done about the defect.");
        }
        defect.setActionTaken(actionTaken);
        defect.setResolvedYn("Y");
        defect.setResolvedAt(OffsetDateTime.now());
        defect.setResolvedBy(signIn.requireUserId());
        DefectLog saved = defectLogRepository.save(defect);
        return toResponse(saved, names(
            Stream.of(saved.getJobId()), Stream.of(saved.getItemId())));
    }

    // ---- target ----

    private record Target(JobView job, Lot lot, ItemView item) {
    }

    /** Checks that the job, LOT and item are in the project and fit together; the item follows from the LOT. */
    private Target resolveTarget(String projectId, String jobId, String lotId, String itemId) {
        JobView job = null;
        if (trimToNull(jobId) != null) {
            job = jobs.findProjectJob(projectId, jobId.trim())
                .orElseThrow(() -> new BusinessException(ErrorCode.BAD_REQUEST, "The job was not found in this project."));
        }
        Lot lot = null;
        if (trimToNull(lotId) != null) {
            lot = lotSource.findProjectLot(projectId, lotId.trim())
                .orElseThrow(() -> new BusinessException(ErrorCode.BAD_REQUEST, "The LOT was not found in this project."));
        }
        String requestedItemId = trimToNull(itemId);
        if (lot != null && requestedItemId != null && !requestedItemId.equals(lot.itemId())) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "LOT " + lot.lotNo() + " is a LOT of a different item.");
        }
        String effectiveItemId = requestedItemId != null ? requestedItemId : lot == null ? null : lot.itemId();
        ItemView item = null;
        if (effectiveItemId != null) {
            item = items.findProjectItem(projectId, effectiveItemId)
                .orElseThrow(() -> new BusinessException(ErrorCode.BAD_REQUEST, "The item was not found in this project."));
        }
        if (job != null && item != null && !jobs.concerns(job, item.itemId())) {
            throw new BusinessException(ErrorCode.BAD_REQUEST,
                "Item " + item.itemCode() + " is neither made nor used by job " + job.jobNo() + ".");
        }
        return new Target(job, lot, item);
    }

    /** A defect found by an inspection is about what that inspection looked at; a different value is a mistake. */
    private static String inherit(String what, String requested, String fromInspection) {
        String value = trimToNull(requested);
        if (value != null && fromInspection != null && !value.equals(fromInspection)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "The " + what + " differs from the inspection's " + what + ".");
        }
        return value != null ? value : fromInspection;
    }

    // ---- result ----

    /** A measured value with a limit decides the result; otherwise the inspector gives it. */
    private static String decideResult(QualityInspectionCreateRequest request) {
        BigDecimal value = request.measuredValue();
        BigDecimal min = request.standardMin();
        BigDecimal max = request.standardMax();
        if (min != null && max != null && min.compareTo(max) > 0) {
            throw new BusinessException(ErrorCode.BAD_REQUEST,
                "The lower limit " + plain(min) + " is above the upper limit " + plain(max) + ".");
        }
        String requested = trimToNull(request.result()) == null ? null : request.result().trim().toLowerCase(Locale.ROOT);
        if (requested != null && !QualityInspection.PASS.equals(requested) && !QualityInspection.FAIL.equals(requested)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "The result must be pass or fail.");
        }
        if (value != null && (min != null || max != null)) {
            boolean within = (min == null || value.compareTo(min) >= 0) && (max == null || value.compareTo(max) <= 0);
            String measured = within ? QualityInspection.PASS : QualityInspection.FAIL;
            if (requested != null && !requested.equals(measured)) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "The measured value " + plain(value)
                    + (within ? " is within" : " is outside") + " the limits, so the result is " + measured + ".");
            }
            return measured;
        }
        if (requested == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "Give the result (pass or fail), or a measured value with a limit.");
        }
        return requested;
    }

    // ---- responses ----

    private record Names(
        Map<String, JobView> jobs,
        Map<String, ItemView> items
    ) {
    }

    private Names names(Stream<String> jobIds, Stream<String> itemIds) {
        Map<String, JobView> jobViews = jobs.findJobs(distinct(jobIds));
        Map<String, ItemView> itemViews = items.findItems(distinct(itemIds));
        return new Names(jobViews, itemViews);
    }

    private QualityInspectionResponse toResponse(QualityInspection inspection, Names names, LotHold hold) {
        JobView job = names.jobs().get(inspection.getJobId());
        ItemView item = names.items().get(inspection.getItemId());
        return new QualityInspectionResponse(
            inspection.getInspectionId(),
            inspection.getProjectId(),
            inspection.getJobId(),
            job == null ? null : job.jobNo(),
            inspection.getItemId(),
            item == null ? null : item.itemCode(),
            item == null ? null : item.itemName(),
            inspection.getLotId(),
            inspection.getLotNo(),
            inspection.getInspectionType(),
            inspection.getResultStatus(),
            inspection.getMeasuredValue(),
            inspection.getStandardMin(),
            inspection.getStandardMax(),
            inspection.getUnit(),
            inspection.getNote(),
            inspection.getInspectedBy(),
            inspection.getInspectedAt(),
            inspection.getStandardId(),
            hold == null ? null : LotHoldResponse.of(hold)
        );
    }

    private DefectResponse toResponse(DefectLog defect, Names names) {
        JobView job = names.jobs().get(defect.getJobId());
        ItemView item = names.items().get(defect.getItemId());
        return new DefectResponse(
            defect.getDefectLogId(),
            defect.getProjectId(),
            defect.getInspectionId(),
            defect.getJobId(),
            job == null ? null : job.jobNo(),
            defect.getItemId(),
            item == null ? null : item.itemCode(),
            item == null ? null : item.itemName(),
            defect.getLotId(),
            defect.getLotNo(),
            defect.getDefectType(),
            defect.getQuantity(),
            item == null ? null : item.unitCode(),
            defect.getSeverity(),
            defect.getReason(),
            defect.isResolved(),
            defect.getActionTaken(),
            defect.getLoggedBy(),
            defect.getLoggedAt(),
            defect.getResolvedBy(),
            defect.getResolvedAt()
        );
    }

    private static Collection<String> distinct(Stream<String> ids) {
        return ids.filter(Objects::nonNull).collect(Collectors.toSet());
    }

    private static String plain(BigDecimal value) {
        return value.stripTrailingZeros().toPlainString();
    }

    private static String trimToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
