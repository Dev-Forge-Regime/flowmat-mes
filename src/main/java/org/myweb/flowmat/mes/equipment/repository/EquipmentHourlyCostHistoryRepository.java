package org.myweb.flowmat.mes.equipment.repository;

import java.util.List;
import org.myweb.flowmat.mes.equipment.domain.entity.EquipmentHourlyCostHistory;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EquipmentHourlyCostHistoryRepository extends JpaRepository<EquipmentHourlyCostHistory, String> {
    List<EquipmentHourlyCostHistory> findAllByEquipmentIdOrderByChangedAtDescEquipmentHourlyCostHistoryIdDesc(String equipmentId);
}
