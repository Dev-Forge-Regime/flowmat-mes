package org.myweb.flowmat.mes.quality;

import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.myweb.flowmat.mes.support.ServiceTestSupport;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/** The project, the owner, items, LOTs and jobs that FlowMat's quality tests, moved here with their numbers unchanged, rely on. */
abstract class QualityTestSupport extends ServiceTestSupport {
    static final String DEMO_PROJECT = "demo-quality-project";
    static final String DEMO_OWNER = "demo-owner";

    @Autowired
    JdbcTemplate db;

    @BeforeEach
    void openDemoProject() {
        flowMat.member(DEMO_PROJECT, DEMO_OWNER, "owner");
    }

    /** An item in kg, its code the id in capitals. */
    String newItem() {
        String id = "itm-" + UUID.randomUUID().toString().substring(0, 18);
        db.update("insert into item(item_id, project_id, item_code, item_name, unit_code, lot_managed, active, source, version, created_by, created_at)"
            + " values (?, ?, ?, ?, 'kg', true, true, 'local', 0, ?, now())", id, DEMO_PROJECT, id.toUpperCase(), id, DEMO_OWNER);
        return id;
    }

    String newLot(String itemId) {
        String id = UUID.randomUUID().toString();
        flowMat.lot(DEMO_PROJECT, id, itemId, "QA-" + id.substring(0, 8));
        return id;
    }

    /** A job that makes the product out of the material. */
    String newJob(String product, String material) {
        String id = UUID.randomUUID().toString();
        db.update("insert into routing(routing_id, project_id, item_id, last_revision_no, created_by, created_at) values (?, ?, ?, 1, ?, now())",
            id, DEMO_PROJECT, product, DEMO_OWNER);
        db.update("insert into routing_revision(routing_revision_id, routing_id, revision_no, revision_status, base_quantity, approved_by, approved_at,"
            + " version, created_by, created_at) values (?, ?, 1, 'approved', 1, ?, now(), 0, ?, now())", id, id, DEMO_OWNER, DEMO_OWNER);
        db.update("insert into routing_step(routing_step_id, routing_revision_id, step_no, step_name, setup_minutes, run_minutes) values (?, ?, 1, 'Mix', 0, 1)", id, id);
        db.update("insert into routing_step_material(routing_step_material_id, routing_step_id, line_no, item_id, quantity) values (?, ?, 1, ?, 1)", id, id, material);
        db.update("insert into job(job_id, project_id, job_no, item_id, routing_revision_id, target_quantity, work_date, job_status, request_id, created_by, created_at)"
            + " values (?, ?, (select coalesce(max(job_no), 0) + 1 from job where project_id = ?), ?, ?, 4, current_date, 'open', ?, ?, now())",
            id, DEMO_PROJECT, DEMO_PROJECT, product, id, id, DEMO_OWNER);
        return id;
    }

    int jobNo(String jobId) {
        return db.queryForObject("select job_no from job where job_id = ?", Integer.class, jobId);
    }
}
