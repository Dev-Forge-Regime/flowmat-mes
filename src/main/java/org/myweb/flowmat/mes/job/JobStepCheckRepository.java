package org.myweb.flowmat.mes.job;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface JobStepCheckRepository extends JpaRepository<JobStepCheck, Long> {

    Optional<JobStepCheck> findByJobStepIdAndRequestId(String jobStepId, String requestId);

    /** The last result of each check on each of the steps. */
    @Query("""
        select c from JobStepCheck c where c.jobStepCheckId in
        (select max(l.jobStepCheckId) from JobStepCheck l where l.jobStepId in :stepIds group by l.jobStepId, l.routingStepCheckId)
        """)
    List<JobStepCheck> findLatest(Collection<String> stepIds);
}
