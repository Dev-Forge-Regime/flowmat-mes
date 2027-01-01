package org.myweb.flowmat.mes.equipment.application;

import java.util.List;
import org.myweb.flowmat.mes.equipment.api.dto.request.EquipmentCreateRequest;
import org.myweb.flowmat.mes.equipment.api.dto.request.EquipmentUpdateRequest;
import org.myweb.flowmat.mes.equipment.api.dto.response.EquipmentResponse;
import org.myweb.flowmat.mes.equipment.api.dto.response.EquipmentStatusChangeResponse;

public interface EquipmentService {
    List<EquipmentResponse> listEquipment(String projectId);
    EquipmentResponse getEquipment(String equipmentId);
    EquipmentResponse createEquipment(EquipmentCreateRequest request);
    EquipmentResponse updateEquipment(String equipmentId, EquipmentUpdateRequest request);
    void deleteEquipment(String equipmentId);
    /** Its status changes, newest first (docs/domain/equipment.md "상태 이력"). */
    List<EquipmentStatusChangeResponse> statusHistory(String equipmentId);
}
