package org.myweb.flowmat.mes.equipment.repository;

import java.util.Collection;
import java.util.List;
import org.myweb.flowmat.mes.equipment.domain.entity.EquipmentStatusHistory;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EquipmentStatusHistoryRepository extends JpaRepository<EquipmentStatusHistory, String> {

    List<EquipmentStatusHistory> findAllByEquipmentIdOrderByChangedAtDesc(String equipmentId);

    List<EquipmentStatusHistory> findAllByEquipmentIdInOrderByChangedAt(Collection<String> equipmentIds);
}
