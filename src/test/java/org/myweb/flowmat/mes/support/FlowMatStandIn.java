package org.myweb.flowmat.mes.support;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.myweb.flowmat.mes.global.ApiResponse;
import org.myweb.flowmat.mes.identity.SignIn;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The few FlowMat requests that its own workforce tests make to set up a project, its time zone and its holidays, answered from
 * {@link FakeFlowMat} so that those tests can stay as they were. Only in tests; the service has none of these paths.
 */
@RestController
@RequestMapping("/api")
class FlowMatStandIn {
    private final FakeFlowMat flowMat;
    private final SignIn signIn;

    FlowMatStandIn(FakeFlowMat flowMat, SignIn signIn) {
        this.flowMat = flowMat;
        this.signIn = signIn;
    }

    @PostMapping("/projects")
    ApiResponse<Map<String, String>> open() {
        String projectId = UUID.randomUUID().toString();
        flowMat.member(projectId, signIn.requireUserId(), "owner");
        return ApiResponse.ok(Map.of("projectId", projectId));
    }

    @DeleteMapping("/projects/{projectId}")
    ApiResponse<Void> close(@PathVariable String projectId) {
        flowMat.forget(projectId);
        return ApiResponse.ok(null);
    }

    @GetMapping("/projects/{projectId}/time-zone")
    ApiResponse<Map<String, Object>> zone(@PathVariable String projectId) {
        return ApiResponse.ok(Map.of("timeZone", flowMat.zone(projectId).getId(), "version", 0));
    }

    @PutMapping("/projects/{projectId}/time-zone")
    ApiResponse<Map<String, Object>> zone(@PathVariable String projectId, @RequestBody Map<String, Object> body) {
        flowMat.zone(projectId, (String) body.get("timeZone"));
        return zone(projectId);
    }

    @PostMapping("/holidays")
    ApiResponse<List<Map<String, String>>> holiday(@RequestBody Map<String, String> body) {
        flowMat.holiday(body.get("projectId"), body.get("date"), true);
        return ApiResponse.ok(List.of(Map.of("date", body.get("date"), "holidayId", body.get("projectId") + "_" + body.get("date"))));
    }

    @DeleteMapping("/holidays/{holidayId}")
    ApiResponse<Void> workday(@PathVariable String holidayId) {
        int cut = holidayId.lastIndexOf('_');
        flowMat.holiday(holidayId.substring(0, cut), holidayId.substring(cut + 1), false);
        return ApiResponse.ok(null);
    }
}
