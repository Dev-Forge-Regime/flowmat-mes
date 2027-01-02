package org.myweb.flowmat.mes.machineday;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** The presses on job steps that bear on some days. */
@Repository
@RequiredArgsConstructor
class StepPresses {
    private final JdbcClient db;

    /** One press with the step it was on. */
    record Press(String jobStepId, int jobNo, String stepName, String unit, String equipmentId, BigDecimal setupMinutes, BigDecimal runMinutes,
                 BigDecimal baseQuantity, OffsetDateTime cancelledAt, String kind, BigDecimal good, BigDecimal defect, String reasonId,
                 String reasonName, OffsetDateTime at) {
    }

    /** Every press, in order, of the steps that were pressed in [from, to), or begun before and not over by then. */
    List<Press> find(String projectId, OffsetDateTime from, OffsetDateTime to) {
        return db.sql("""
            select s.job_step_id, j.job_no, t.step_name, i.unit_code, t.equipment_id, t.setup_minutes, t.run_minutes, v.base_quantity,
                   j.cancelled_at, e.event_kind, e.good_quantity, e.defect_quantity, e.reason_id, r.reason_name, e.happened_at
            from job j
            join job_step s on s.job_id = j.job_id
            join item i on i.item_id = j.item_id
            join routing_revision v on v.routing_revision_id = j.routing_revision_id
            join routing_step t on t.routing_step_id = s.routing_step_id
            join job_step_event e on e.job_step_id = s.job_step_id
            left join reason r on r.reason_id = e.reason_id
            where j.project_id = :project
              and exists (select 1 from job_step_event b where b.job_step_id = s.job_step_id and b.happened_at < :to)
              and ((s.step_status in ('running', 'paused') and (j.cancelled_at is null or j.cancelled_at > :from))
                or exists (select 1 from job_step_event a where a.job_step_id = s.job_step_id and a.happened_at >= :from))
            order by s.job_step_id, e.job_step_event_id""")
            .param("project", projectId).param("from", from).param("to", to)
            .query((row, number) -> new Press(row.getString("job_step_id"), row.getInt("job_no"), row.getString("step_name"),
                row.getString("unit_code"), row.getString("equipment_id"), row.getBigDecimal("setup_minutes"), row.getBigDecimal("run_minutes"),
                row.getBigDecimal("base_quantity"), row.getObject("cancelled_at", OffsetDateTime.class), row.getString("event_kind"),
                row.getBigDecimal("good_quantity"), row.getBigDecimal("defect_quantity"), row.getString("reason_id"), row.getString("reason_name"),
                row.getObject("happened_at", OffsetDateTime.class)))
            .list();
    }
}
