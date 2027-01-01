package org.myweb.flowmat.mes.job;

import jakarta.persistence.LockModeType;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface JobRepository extends JpaRepository<Job, String> {

    Optional<Job> findByProjectIdAndRequestId(String projectId, String requestId);

    /** Every change to a job or its steps takes this lock first. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select j from Job j where j.jobId = :jobId")
    Optional<Job> lock(String jobId);

    @Query("select j.projectId from Job j join JobStep s on s.jobId = j.jobId where s.jobStepId = :jobStepId")
    Optional<String> findProjectIdOfStep(String jobStepId);

    /** Jobs still open and planned up to the day, and jobs finished from {@code since} on, in the order they are to be done. */
    @Query("""
        select j from Job j where j.projectId = :projectId
          and ((j.jobStatus = 'open' and j.workDate <= :upTo) or (j.jobStatus = 'done' and j.finishedAt >= :since))
        order by j.workDate, j.jobNo""")
    List<Job> findBoard(String projectId, LocalDate upTo, OffsetDateTime since);

    /** The project's next job number. Counting locks the project's row, so numbers do not repeat. */
    @Query(value = """
        insert into job_counter(project_id, last_no) values (:projectId, 1)
        on conflict (project_id) do update set last_no = job_counter.last_no + 1 returning last_no""", nativeQuery = true)
    int nextNumber(String projectId);
}
