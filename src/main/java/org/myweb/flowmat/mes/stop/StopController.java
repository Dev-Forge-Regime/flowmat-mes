package org.myweb.flowmat.mes.stop;

import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.myweb.flowmat.mes.global.ApiResponse;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/equipment-stops")
@RequiredArgsConstructor
public class StopController {
    private final StopService stops;

    @GetMapping
    public ApiResponse<StopsResponse> list(@RequestParam("projectId") String projectId,
        @RequestParam(value = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
        @RequestParam(value = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return ApiResponse.ok(stops.list(projectId, from, to));
    }

    @PostMapping
    public ApiResponse<StopResponse> start(@RequestBody StopRequest request) {
        return ApiResponse.ok(stops.start(request));
    }

    @PostMapping("/{stopId}/end")
    public ApiResponse<StopResponse> end(@PathVariable("stopId") String stopId, @RequestBody StopEndRequest request) {
        return ApiResponse.ok(stops.end(stopId, request));
    }

    @PostMapping("/{stopId}/cancel")
    public ApiResponse<StopResponse> cancel(@PathVariable("stopId") String stopId, @RequestBody StopCancelRequest request) {
        return ApiResponse.ok(stops.cancel(stopId, request));
    }
}
