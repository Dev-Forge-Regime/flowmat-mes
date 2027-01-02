package org.myweb.flowmat.mes.equipment.repository;

import java.util.Optional;
import org.myweb.flowmat.mes.equipment.domain.entity.EquipmentDayHistory;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.repository.Repository;

/** Search-only access; the latest-100 list keeps its own repository (as the version history search). */
public interface EquipmentDayHistorySearchRepository extends Repository<EquipmentDayHistory, String>, JpaSpecificationExecutor<EquipmentDayHistory> {
    Optional<EquipmentDayHistory> findByHistoryIdAndEquipmentId(String historyId, String equipmentId);
}
