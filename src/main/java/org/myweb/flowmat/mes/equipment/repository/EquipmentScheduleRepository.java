package org.myweb.flowmat.mes.equipment.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.myweb.flowmat.mes.equipment.domain.entity.EquipmentSchedule;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EquipmentScheduleRepository extends JpaRepository<EquipmentSchedule, String> {
    List<EquipmentSchedule> findAllByEquipmentId(String equipmentId);

    List<EquipmentSchedule> findAllByEquipmentIdIn(Collection<String> equipmentIds);
    Optional<EquipmentSchedule> findByScheduleIdAndEquipmentId(String scheduleId, String equipmentId);
}
