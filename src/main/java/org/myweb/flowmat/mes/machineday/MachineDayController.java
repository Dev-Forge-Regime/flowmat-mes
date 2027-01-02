package org.myweb.flowmat.mes.machineday;

import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.myweb.flowmat.mes.global.ApiResponse;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/machine-days")
@RequiredArgsConstructor
public class MachineDayController {
    private final MachineDayService machineDays;

    @GetMapping
    public ApiResponse<MachineDaysResponse> list(@RequestParam("projectId") String projectId,
        @RequestParam(value = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
        @RequestParam(value = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return ApiResponse.ok(machineDays.list(projectId, from, to));
    }
}
