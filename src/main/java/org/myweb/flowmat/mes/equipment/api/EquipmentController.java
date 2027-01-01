package org.myweb.flowmat.mes.equipment.api;

import lombok.RequiredArgsConstructor;
import jakarta.validation.Valid;
import java.util.List;
import tools.jackson.databind.DatabindException;
import org.myweb.flowmat.mes.equipment.api.dto.request.EquipmentCreateRequest;
import org.myweb.flowmat.mes.equipment.api.dto.request.EquipmentDetails;
import org.myweb.flowmat.mes.equipment.api.dto.request.EquipmentUpdateRequest;
import org.myweb.flowmat.mes.equipment.api.dto.response.EquipmentResponse;
import org.myweb.flowmat.mes.equipment.api.dto.response.EquipmentStatusChangeResponse;
import org.myweb.flowmat.mes.equipment.api.dto.response.EquipmentTodayResponse;
import org.myweb.flowmat.mes.equipment.application.EquipmentService;
import org.myweb.flowmat.mes.equipment.application.EquipmentTodayService;
import org.myweb.flowmat.mes.global.ApiResponse;
import org.myweb.flowmat.mes.identity.ProjectAccess;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/equipments")
public class EquipmentController {

    private final EquipmentService equipmentService;
    private final EquipmentTodayService equipmentToday;
    private final ProjectAccess access;

    @GetMapping
    public ApiResponse<List<EquipmentResponse>> list(@RequestParam String projectId) {
        access.prepare(projectId);
        return ApiResponse.ok(equipmentService.listEquipment(projectId));
    }

    /** Hours today and through Sunday, and the downtime, of all the project's equipment. */
    @GetMapping("/today")
    public ApiResponse<List<EquipmentTodayResponse>> today(@RequestParam String projectId) {
        return ApiResponse.ok(equipmentToday.today(projectId));
    }

    @GetMapping("/{equipmentId}")
    public ApiResponse<EquipmentResponse> get(@PathVariable String equipmentId) {
        return ApiResponse.ok(equipmentService.getEquipment(equipmentId));
    }

    /** Its status changes, newest first (docs/domain/equipment.md "상태 이력"). */
    @GetMapping("/{equipmentId}/status-history")
    public ApiResponse<List<EquipmentStatusChangeResponse>> statusHistory(@PathVariable String equipmentId) {
        return ApiResponse.ok(equipmentService.statusHistory(equipmentId));
    }

    @PostMapping
    public ApiResponse<EquipmentResponse> create(@Valid @RequestBody EquipmentCreateRequest request) {
        // Before the service's transaction, as EquipmentAccessInterceptor does for the other requests.
        access.prepare(request.projectId());
        return ApiResponse.ok(equipmentService.createEquipment(request));
    }

    @PutMapping("/{equipmentId}")
    public ApiResponse<EquipmentResponse> update(@PathVariable String equipmentId, @Valid @RequestBody EquipmentUpdateRequest request) {
        return ApiResponse.ok(equipmentService.updateEquipment(equipmentId, request));
    }

    @DeleteMapping("/{equipmentId}")
    public ApiResponse<Void> delete(@PathVariable String equipmentId) {
        equipmentService.deleteEquipment(equipmentId);
        return ApiResponse.ok(null);
    }

    /**
     * A body that is not JSON, or a value of the wrong kind such as concurrentWorkOrders "yes" (E12); a concurrentLimit that
     * is not a whole number says so (E16).
     */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiResponse<Void>> unreadable(HttpMessageNotReadableException exception) {
        for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
            if (cause instanceof DatabindException mapping
                && EquipmentDetails.WholeLimit.MESSAGE.equals(mapping.getOriginalMessage())) {
                return ResponseEntity.badRequest().body(ApiResponse.error(EquipmentDetails.WholeLimit.MESSAGE));
            }
        }
        return ResponseEntity.badRequest().body(ApiResponse.error(
            "Send the equipment as JSON, with numbers as numbers and concurrentWorkOrders as true or false."));
    }
}
