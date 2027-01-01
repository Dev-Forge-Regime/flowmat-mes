package org.myweb.flowmat.mes.job;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface JobStepEventRepository extends JpaRepository<JobStepEvent, Long> {

    Optional<JobStepEvent> findByJobStepIdAndRequestId(String jobStepId, String requestId);
}
