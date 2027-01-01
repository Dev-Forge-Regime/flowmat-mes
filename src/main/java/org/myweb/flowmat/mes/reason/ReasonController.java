package org.myweb.flowmat.mes.reason;

import java.time.LocalDate;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.myweb.flowmat.mes.global.ApiResponse;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/reasons")
@RequiredArgsConstructor
public class ReasonController {
    private final ReasonService reasons;

    @GetMapping
    public ApiResponse<List<ReasonResponse>> list(@RequestParam("projectId") String projectId) {
        return ApiResponse.ok(reasons.list(projectId));
    }

    @PutMapping
    public ApiResponse<ReasonResponse> put(@RequestBody ReasonRequest request) {
        return ApiResponse.ok(reasons.put(request));
    }

    @GetMapping("/totals")
    public ApiResponse<ReasonTotalsResponse> totals(@RequestParam("projectId") String projectId,
        @RequestParam(value = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
        @RequestParam(value = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return ApiResponse.ok(reasons.totals(projectId, from, to));
    }
}
