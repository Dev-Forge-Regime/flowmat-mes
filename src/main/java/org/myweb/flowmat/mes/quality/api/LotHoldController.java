package org.myweb.flowmat.mes.quality.api;

import java.util.List;
import lombok.RequiredArgsConstructor;
import org.myweb.flowmat.mes.global.ApiResponse;
import org.myweb.flowmat.mes.quality.api.dto.response.LotHoldResponse;
import org.myweb.flowmat.mes.quality.application.LotHoldService;
import org.myweb.flowmat.mes.quality.application.QualityAccess;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** LOTs that failed inspections want held and that are not known to be (docs/quality.md "Holding a LOT"). */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/lot-holds")
public class LotHoldController {
    private final LotHoldService holds;
    private final QualityAccess prepare;

    @GetMapping
    public ApiResponse<List<LotHoldResponse>> open(@RequestParam("projectId") String projectId) {
        prepare.project(projectId);
        return ApiResponse.ok(holds.open(projectId));
    }

    @PostMapping("/{holdId}/send")
    public ApiResponse<LotHoldResponse> send(@PathVariable("holdId") String holdId) {
        prepare.hold(holdId);
        return ApiResponse.ok(holds.send(holdId));
    }
}
