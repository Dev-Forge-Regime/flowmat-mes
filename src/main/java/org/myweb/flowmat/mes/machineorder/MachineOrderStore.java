package org.myweb.flowmat.mes.machineorder;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Set;
import java.util.HashSet;
import lombok.RequiredArgsConstructor;
import org.myweb.flowmat.mes.global.Input;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
class MachineOrderStore {
    private final JdbcClient db;

    /** A step still to do, with its place in the newest order of its machine, if it has one. */
    record Row(String equipmentId, String equipmentName, Integer version, String changedBy, OffsetDateTime changedAt, Integer position,
               String jobStepId, int jobNo, String itemName, String stepName, String status, LocalDate workDate, BigDecimal target, String unit) {
    }

    /** Every change to a machine's order takes this lock first and holds it until the transaction ends. */
    void lock(String equipmentId) {
        db.sql("select 1 from pg_advisory_xact_lock(hashtext('machine-order|' || ?))").param(equipmentId).query(Integer.class).single();
    }

    /** What is not done on the project's machines, of open jobs planned up to the day: each machine's in order. */
    List<Row> find(String projectId, LocalDate upTo) {
        return db.sql("""
            select e.equipment_id, e.equipment_name, o.version_no, o.changed_by, o.changed_at, p.position, s.job_step_id, j.job_no, i.item_name,
                   t.step_name, s.step_status, j.work_date, j.target_quantity, i.unit_code
            from job j
            join job_step s on s.job_id = j.job_id
            join routing_step t on t.routing_step_id = s.routing_step_id
            join equipment e on e.equipment_id = t.equipment_id
            join item i on i.item_id = j.item_id
            left join machine_order o on o.equipment_id = e.equipment_id
              and o.version_no = (select max(n.version_no) from machine_order n where n.equipment_id = e.equipment_id)
            left join machine_order_step p on p.order_id = o.order_id and p.job_step_id = s.job_step_id
            where j.project_id = :project and j.job_status = 'open' and j.work_date <= :day and s.step_status <> 'done' and e.deleted_yn = 'N'
            order by e.equipment_name, e.equipment_id, p.position nulls last, j.work_date, j.job_no, s.step_no""")
            .param("project", projectId).param("day", upTo)
            .query((row, number) -> new Row(row.getString("equipment_id"), row.getString("equipment_name"), row.getObject("version_no", Integer.class),
                row.getString("changed_by"), row.getObject("changed_at", OffsetDateTime.class), row.getObject("position", Integer.class),
                row.getString("job_step_id"), row.getInt("job_no"), row.getString("item_name"), row.getString("step_name"),
                row.getString("step_status"), row.getObject("work_date", LocalDate.class), Input.plain(row.getBigDecimal("target_quantity")),
                row.getString("unit_code"))).list();
    }

    int version(String equipmentId) {
        return db.sql("select coalesce(max(version_no), 0) from machine_order where equipment_id = ?").param(equipmentId).query(Integer.class).single();
    }

    /** The machine's steps among the ids, whatever became of them. */
    Set<String> stepsOf(String equipmentId, List<String> jobStepIds) {
        if (jobStepIds.isEmpty()) {
            return Set.of();
        }
        return new HashSet<>(db.sql("""
            select s.job_step_id from job_step s join routing_step t on t.routing_step_id = s.routing_step_id
            where t.equipment_id = :equipment and s.job_step_id in (:ids)""").param("equipment", equipmentId).param("ids", jobStepIds)
            .query(String.class).list());
    }

    void add(String orderId, String projectId, String equipmentId, int version, String actor, OffsetDateTime now, List<String> jobStepIds) {
        db.sql("insert into machine_order(order_id, project_id, equipment_id, version_no, changed_by, changed_at) values (?, ?, ?, ?, ?, ?)")
            .params(orderId, projectId, equipmentId, version, actor, now).update();
        for (int i = 0; i < jobStepIds.size(); i++) {
            db.sql("insert into machine_order_step(order_id, position, job_step_id) values (?, ?, ?)").params(orderId, i + 1, jobStepIds.get(i)).update();
        }
    }
}
