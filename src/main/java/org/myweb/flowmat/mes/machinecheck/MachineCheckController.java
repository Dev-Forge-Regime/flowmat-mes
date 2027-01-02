package org.myweb.flowmat.mes.machinecheck;

import lombok.RequiredArgsConstructor;
import org.myweb.flowmat.mes.global.ApiResponse;
import org.myweb.flowmat.mes.machinecheck.MachineCheckViews.CheckList;
import org.myweb.flowmat.mes.machinecheck.MachineCheckViews.CorrectionRequest;
import org.myweb.flowmat.mes.machinecheck.MachineCheckViews.FixRequest;
import org.myweb.flowmat.mes.machinecheck.MachineCheckViews.ListRequest;
import org.myweb.flowmat.mes.machinecheck.MachineCheckViews.Month;
import org.myweb.flowmat.mes.machinecheck.MachineCheckViews.Sheet;
import org.myweb.flowmat.mes.machinecheck.MachineCheckViews.SheetRequest;
import org.myweb.flowmat.mes.machinecheck.MachineCheckViews.Today;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class MachineCheckController {
    private final MachineCheckService checks;

    @GetMapping("/machine-checks")
    public ApiResponse<Today> today(@RequestParam("projectId") String projectId) {
        return ApiResponse.ok(checks.today(projectId));
    }

    @GetMapping("/machine-checks/{equipmentId}/month")
    public ApiResponse<Month> month(@PathVariable("equipmentId") String equipmentId, @RequestParam(value = "month", required = false) String month) {
        return ApiResponse.ok(checks.month(equipmentId, month));
    }

    @PutMapping("/machine-checks/{equipmentId}/list")
    public ApiResponse<CheckList> saveList(@PathVariable("equipmentId") String equipmentId, @RequestBody ListRequest request) {
        return ApiResponse.ok(checks.saveList(equipmentId, request));
    }

    @PostMapping("/machine-checks/{equipmentId}/sheets")
    public ApiResponse<Sheet> check(@PathVariable("equipmentId") String equipmentId, @RequestBody SheetRequest request) {
        return ApiResponse.ok(checks.check(equipmentId, request));
    }

    @PostMapping("/machine-check-answers/{answerId}/corrections")
    public ApiResponse<Sheet> correct(@PathVariable("answerId") String answerId, @RequestBody CorrectionRequest request) {
        return ApiResponse.ok(checks.correct(answerId, request));
    }

    @PostMapping("/machine-check-answers/{answerId}/fix")
    public ApiResponse<Sheet> fix(@PathVariable("answerId") String answerId, @RequestBody FixRequest request) {
        return ApiResponse.ok(checks.fix(answerId, request.done()));
    }
}
