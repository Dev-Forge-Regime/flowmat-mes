package org.myweb.flowmat.mes.quality.api;

import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.myweb.flowmat.mes.quality.api.dto.request.InspectionStandardRequest;
import org.myweb.flowmat.mes.quality.api.dto.response.InspectionStandardResponse;
import org.myweb.flowmat.mes.quality.api.dto.response.JobQualityChecklistResponse;
import org.myweb.flowmat.mes.quality.application.InspectionStandardService;
import org.myweb.flowmat.mes.global.ApiResponse;
import org.myweb.flowmat.mes.quality.application.QualityAccess;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Inspection standards and a job's quality checklist (docs/domain/inspection-standard.md). */
@RestController
@RequiredArgsConstructor
public class InspectionStandardController {

    private final QualityAccess prepare;
    private final InspectionStandardService inspectionStandardService;

    @GetMapping("/api/inspection-standards")
    public ApiResponse<List<InspectionStandardResponse>> list(
        @RequestParam String projectId,
        @RequestParam(required = false) String itemId
    ) {
        prepare.project(projectId);
        return ApiResponse.ok(inspectionStandardService.list(projectId, itemId));
    }

    @PostMapping("/api/inspection-standards")
    public ApiResponse<InspectionStandardResponse> create(@Valid @RequestBody InspectionStandardRequest request) {
        prepare.project(request.projectId());
        return ApiResponse.ok(inspectionStandardService.create(request));
    }

    @PutMapping("/api/inspection-standards/{standardId}")
    public ApiResponse<InspectionStandardResponse> update(
        @PathVariable String standardId,
        @Valid @RequestBody InspectionStandardRequest request
    ) {
        prepare.standard(standardId);
        return ApiResponse.ok(inspectionStandardService.update(standardId, request));
    }

    @DeleteMapping("/api/inspection-standards/{standardId}")
    public ApiResponse<Void> delete(@PathVariable String standardId) {
        prepare.standard(standardId);
        inspectionStandardService.delete(standardId);
        return ApiResponse.ok(null);
    }

    @GetMapping("/api/jobs/{jobId}/quality-checklist")
    public ApiResponse<JobQualityChecklistResponse> checklist(@PathVariable String jobId) {
        prepare.job(jobId);
        return ApiResponse.ok(inspectionStandardService.checklist(jobId));
    }
}
