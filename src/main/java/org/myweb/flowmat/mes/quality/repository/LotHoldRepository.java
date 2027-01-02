package org.myweb.flowmat.mes.quality.repository;

import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.myweb.flowmat.mes.quality.domain.entity.LotHold;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface LotHoldRepository extends JpaRepository<LotHold, String> {

    List<LotHold> findAllByInspectionIdIn(Collection<String> inspectionIds);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select h from LotHold h where h.holdId = :holdId")
    Optional<LotHold> lock(String holdId);

    /** What is not held yet, oldest first. */
    List<LotHold> findAllByProjectIdAndHoldStatusNotOrderByRequestedAt(String projectId, String holdStatus);
}
