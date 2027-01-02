package org.myweb.flowmat.mes.job;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface JobStepRepository extends JpaRepository<JobStep, String> {

    List<JobStep> findAllByJobIdInOrderByStepNo(Collection<String> jobIds);

    /** Only the id, so the row itself is read after the job's lock is held. */
    @Query("select s.jobId from JobStep s where s.jobStepId = :jobStepId")
    Optional<String> findJobId(String jobStepId);
}
