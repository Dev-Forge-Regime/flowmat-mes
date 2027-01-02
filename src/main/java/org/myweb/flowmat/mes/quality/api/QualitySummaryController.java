package org.myweb.flowmat.mes.quality.api;

import java.time.OffsetDateTime;
import lombok.RequiredArgsConstructor;
import org.myweb.flowmat.mes.quality.api.dto.response.QualitySummaryResponse;
import org.myweb.flowmat.mes.quality.application.QualitySummaryService;
import org.myweb.flowmat.mes.global.ApiResponse;
import org.myweb.flowmat.mes.quality.application.QualityAccess;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The project's quality at a glance (docs/domain/quality-inspection.md "요약"). */
@RestController
@RequiredArgsConstructor
public class QualitySummaryController {

    private final QualityAccess prepare;
    private final QualitySummaryService qualitySummaryService;

    @GetMapping("/api/quality/summary")
    public ApiResponse<QualitySummaryResponse> summary(
        @RequestParam("projectId") String projectId,
        @RequestParam(value = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime from,
        @RequestParam(value = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime to
    ) {
        prepare.project(projectId);
        return ApiResponse.ok(qualitySummaryService.summary(projectId, from, to));
    }
}
