package org.myweb.flowmat.mes.reason;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface ReasonRepository extends JpaRepository<Reason, String> {

    List<Reason> findAllByProjectIdOrderByCreatedAt(String projectId);

    Optional<Reason> findByProjectIdAndReasonKindAndReasonName(String projectId, String reasonKind, String reasonName);

    interface Total {
        String getReasonId();

        String getReasonName();

        long getTimes();

        BigDecimal getAmount();
    }

    /** Pauses begun in [from, to): how often and how many minutes until the step's next start or finish,
     * until the job was cancelled, or until now. */
    @Query(value = """
        select r.reason_id as "reasonId", r.reason_name as "reasonName", count(*) as "times",
               round(sum(extract(epoch from coalesce(e.ended_at, j.cancelled_at, now()) - e.happened_at)) / 60, 1) as "amount"
        from (select e.*, (
                select min(n.happened_at) from job_step_event n
                where n.job_step_id = e.job_step_id and n.job_step_event_id > e.job_step_event_id and n.event_kind in ('start', 'finish')) ended_at
              from job_step_event e) e
        join job_step s on s.job_step_id = e.job_step_id join job j on j.job_id = s.job_id left join reason r on r.reason_id = e.reason_id
        where j.project_id = :projectId and e.event_kind = 'pause' and e.happened_at >= :from and e.happened_at < :to
        group by r.reason_id, r.reason_name order by 4 desc, 2""", nativeQuery = true)
    List<Total> pauses(String projectId, OffsetDateTime from, OffsetDateTime to);

    /** Defective pieces recorded in [from, to). */
    @Query(value = """
        select r.reason_id as "reasonId", r.reason_name as "reasonName", count(*) as "times", sum(e.defect_quantity) as "amount"
        from job_step_event e
        join job_step s on s.job_step_id = e.job_step_id join job j on j.job_id = s.job_id left join reason r on r.reason_id = e.reason_id
        where j.project_id = :projectId and e.defect_quantity <> 0 and e.happened_at >= :from and e.happened_at < :to
        group by r.reason_id, r.reason_name order by 4 desc, 2""", nativeQuery = true)
    List<Total> defects(String projectId, OffsetDateTime from, OffsetDateTime to);
}
