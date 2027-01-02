package org.myweb.flowmat.mes.reason;

import java.math.BigDecimal;
import java.time.Instant;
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

    interface Pause {
        String getReasonId();

        String getReasonName();

        String getUserId();

        String getEquipmentId();

        Instant getStartedAt();

        Instant getEndedAt();
    }

    /** Pauses begun in [from, to), each until the step's next start or finish, until the job was cancelled, or null while it lasts. */
    @Query(value = """
        select r.reason_id as "reasonId", r.reason_name as "reasonName", e.user_id as "userId", t.equipment_id as "equipmentId",
               e.happened_at as "startedAt", coalesce((
                 select min(n.happened_at) from job_step_event n
                 where n.job_step_id = e.job_step_id and n.job_step_event_id > e.job_step_event_id and n.event_kind in ('start', 'finish')),
                 j.cancelled_at) as "endedAt"
        from job_step_event e
        join job_step s on s.job_step_id = e.job_step_id join job j on j.job_id = s.job_id
        join routing_step t on t.routing_step_id = s.routing_step_id left join reason r on r.reason_id = e.reason_id
        where j.project_id = :projectId and e.event_kind = 'pause' and e.happened_at >= :from and e.happened_at < :to""", nativeQuery = true)
    List<Pause> pauses(String projectId, OffsetDateTime from, OffsetDateTime to);

    /** Defective pieces recorded in [from, to). */
    @Query(value = """
        select r.reason_id as "reasonId", r.reason_name as "reasonName", count(*) as "times", sum(e.defect_quantity) as "amount"
        from job_step_event e
        join job_step s on s.job_step_id = e.job_step_id join job j on j.job_id = s.job_id left join reason r on r.reason_id = e.reason_id
        where j.project_id = :projectId and e.defect_quantity <> 0 and e.happened_at >= :from and e.happened_at < :to
        group by r.reason_id, r.reason_name order by 4 desc, 2""", nativeQuery = true)
    List<Total> defects(String projectId, OffsetDateTime from, OffsetDateTime to);
}
