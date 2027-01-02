package org.myweb.flowmat.mes.quality.api;

import jakarta.validation.Valid;
import java.time.OffsetDateTime;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.myweb.flowmat.mes.quality.api.dto.request.QualityInspectionCreateRequest;
import org.myweb.flowmat.mes.quality.api.dto.response.QualityInspectionPageResponse;
import org.myweb.flowmat.mes.quality.api.dto.response.QualityInspectionResponse;
import org.myweb.flowmat.mes.quality.application.QualitySearchService;
import org.myweb.flowmat.mes.quality.application.QualityService;
import org.myweb.flowmat.mes.global.ApiResponse;
import org.myweb.flowmat.mes.quality.application.LotHoldService;
import org.myweb.flowmat.mes.quality.application.QualityAccess;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Inspections (docs/domain/quality-inspection.md). They are never edited or deleted; a new one follows a wrong one. */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/quality-inspections")
public class QualityInspectionController {

    private final QualityAccess prepare;
    private final LotHoldService holds;
    private final QualityService qualityService;
    private final QualitySearchService searchService;

    @GetMapping
    public ApiResponse<List<QualityInspectionResponse>> listInspections(
        @RequestParam("projectId") String projectId,
        @RequestParam(value = "jobId", required = false) String jobId,
        @RequestParam(value = "lotId", required = false) String lotId,
        @RequestParam(value = "itemId", required = false) String itemId
    ) {
        prepare.project(projectId);
        return ApiResponse.ok(qualityService.listInspections(projectId, jobId, lotId, itemId));
    }

    /** A page of the inspections made since a time, newest first (docs/architecture/adr/ADR-103-list-paging.md). */
    @GetMapping("/search")
    public ApiResponse<QualityInspectionPageResponse> search(
        @RequestParam(value = "projectId", required = false) String projectId,
        @RequestParam(value = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime from,
        @RequestParam(value = "limit", required = false) Integer limit,
        @RequestParam(value = "cursor", required = false) String cursor
    ) {
        prepare.project(projectId);
        return ApiResponse.ok(searchService.searchInspections(projectId, from, limit, cursor));
    }

    @PostMapping
    public ApiResponse<QualityInspectionResponse> recordInspection(@Valid @RequestBody QualityInspectionCreateRequest request) {
        prepare.projectAndLot(request.projectId(), request.lotId());
        QualityInspectionResponse recorded = qualityService.recordInspection(request);
        // After the inspection is saved, so that it stays whatever FlowMat answers. Sent again, a hold that still waits goes again too.
        return ApiResponse.ok(recorded.hold() == null ? recorded : recorded.withHold(holds.send(recorded.hold().holdId())));
    }
}
