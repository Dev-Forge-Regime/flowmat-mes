package org.myweb.flowmat.mes.equipment.repository;

import org.myweb.flowmat.mes.equipment.domain.entity.EquipmentHourlyCost;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EquipmentHourlyCostRepository extends JpaRepository<EquipmentHourlyCost, String> {
}
