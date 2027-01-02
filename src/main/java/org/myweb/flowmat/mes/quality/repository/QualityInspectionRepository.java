package org.myweb.flowmat.mes.quality.repository;

import java.util.List;
import java.util.Optional;
import org.myweb.flowmat.mes.quality.domain.entity.QualityInspection;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface QualityInspectionRepository extends JpaRepository<QualityInspection, String>, JpaSpecificationExecutor<QualityInspection> {

    List<QualityInspection> findAllByJobIdOrderByInspectedAtDesc(String jobId);



    Optional<QualityInspection> findByProjectIdAndRequestId(String projectId, String requestId);
}
