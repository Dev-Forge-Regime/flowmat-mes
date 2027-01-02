package org.myweb.flowmat.mes.machineorder;

import java.util.List;
import lombok.RequiredArgsConstructor;
import org.myweb.flowmat.mes.global.ApiResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/machine-orders")
@RequiredArgsConstructor
public class MachineOrderController {
    private final MachineOrderService orders;

    @GetMapping
    public ApiResponse<List<MachineOrder>> list(@RequestParam("projectId") String projectId) {
        return ApiResponse.ok(orders.list(projectId));
    }

    @PutMapping("/{equipmentId}")
    public ApiResponse<MachineOrder> save(@PathVariable("equipmentId") String equipmentId, @RequestBody MachineOrder.Request request) {
        return ApiResponse.ok(orders.save(equipmentId, request));
    }
}
