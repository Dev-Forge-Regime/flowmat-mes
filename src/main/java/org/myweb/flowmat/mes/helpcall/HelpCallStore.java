package org.myweb.flowmat.mes.helpcall;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.myweb.flowmat.mes.helpcall.HelpCalls.Call;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
class HelpCallStore {
    private static final String CALLS = """
        select c.*, coalesce(e.equipment_name, c.work_center) as place, j.job_no, i.item_name, t.step_name
        from help_call c
        left join equipment e on e.equipment_id = c.equipment_id
        left join job_step s on s.job_step_id = c.job_step_id
        left join job j on j.job_id = s.job_id
        left join item i on i.item_id = j.item_id
        left join routing_step t on t.routing_step_id = s.routing_step_id
        where\s""";

    private final JdbcClient db;

    /** Where a call is made from: a machine, or a work center without one. */
    record Place(String projectId, String equipmentId, String workCenter) {
    }

    Optional<Place> placeOfStep(String jobStepId) {
        return db.sql("""
            select j.project_id, t.equipment_id, case when t.equipment_id is null then t.work_center end as work_center
            from job_step s join job j on j.job_id = s.job_id join routing_step t on t.routing_step_id = s.routing_step_id
            where s.job_step_id = ?""").param(jobStepId)
            .query((row, number) -> new Place(row.getString(1), row.getString(2), row.getString(3))).optional();
    }

    Optional<String> projectOf(String callId) {
        return db.sql("select project_id from help_call where call_id = ?").param(callId).query(String.class).optional();
    }

    /** Calls for the same thing at the same place take turns until the transaction ends. */
    void lock(Place place, String kind) {
        db.sql("select 1 from pg_advisory_xact_lock(hashtext(?))")
            .param("help-call|" + place.projectId() + "|" + place.equipmentId() + "|" + place.workCenter() + "|" + kind).query(Integer.class).single();
    }

    /** Whoever takes, closes or withdraws the call next waits for this transaction. */
    void lock(String callId) {
        db.sql("select 1 from help_call where call_id = ? for update").param(callId).query(Integer.class).single();
    }

    Call call(String callId, ZoneId zone) {
        return calls("c.call_id = :id", Map.of("id", callId), zone).getFirst();
    }

    Optional<Call> ofRequest(String projectId, String requestId, ZoneId zone) {
        return calls("c.project_id = :project and c.request_id = :request", Map.of("project", projectId, "request", requestId), zone).stream().findFirst();
    }

    Optional<Call> open(Place place, String kind, ZoneId zone) {
        return calls("c.project_id = :project and c.call_kind = :kind and c.closed_at is null and c.withdrawn_at is null and "
                + (place.equipmentId() == null ? "c.work_center = :place" : "c.equipment_id = :place"),
            Map.of("project", place.projectId(), "kind", kind, "place", place.equipmentId() == null ? place.workCenter() : place.equipmentId()), zone)
            .stream().findFirst();
    }

    /** Those nobody has closed or withdrawn, whatever day they are from, the longest wait first. */
    List<Call> open(String projectId, ZoneId zone) {
        return calls("c.project_id = :project and c.closed_at is null and c.withdrawn_at is null", Map.of("project", projectId), zone);
    }

    /** Those made since then and not withdrawn. */
    List<Call> since(String projectId, OffsetDateTime from, ZoneId zone) {
        return calls("c.project_id = :project and c.called_at >= :from and c.withdrawn_at is null", Map.of("project", projectId, "from", from), zone);
    }

    private List<Call> calls(String which, Map<String, ?> params, ZoneId zone) {
        return db.sql(CALLS + which + " order by c.called_at, c.call_id").params(params).query((row, number) -> call(row, zone)).list();
    }

    private static Call call(ResultSet row, ZoneId zone) throws SQLException {
        OffsetDateTime called = row.getObject("called_at", OffsetDateTime.class);
        String state = row.getString("closed_by") != null ? "closed" : row.getString("withdrawn_by") != null ? "withdrawn"
            : row.getString("taken_by") != null ? "taken" : "waiting";
        return new Call(row.getString("call_id"), row.getString("call_kind"), state, row.getString("equipment_id"), row.getString("place"),
            row.getString("job_step_id"), row.getObject("job_no", Integer.class), row.getString("item_name"), row.getString("step_name"),
            row.getString("note"), row.getString("called_by"), called, called.atZoneSameInstant(zone).toLocalDate(), row.getString("taken_by"),
            row.getObject("taken_at", OffsetDateTime.class), row.getString("closed_by"), row.getObject("closed_at", OffsetDateTime.class),
            row.getString("done"));
    }

    void add(String callId, Place place, String kind, String jobStepId, String note, String requestId, String actor, OffsetDateTime now) {
        db.sql("""
            insert into help_call(call_id, project_id, call_kind, equipment_id, work_center, job_step_id, note, request_id, called_by, called_at)
            values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""")
            .params(Arrays.asList(callId, place.projectId(), kind, place.equipmentId(), place.workCenter(), jobStepId, note, requestId, actor, now)).update();
    }

    void take(String callId, String actor, OffsetDateTime now) {
        db.sql("update help_call set taken_by = ?, taken_at = ? where call_id = ?").params(actor, now, callId).update();
    }

    void close(String callId, String done, String actor, OffsetDateTime now) {
        db.sql("update help_call set closed_by = ?, closed_at = ?, done = ? where call_id = ?").params(actor, now, done, callId).update();
    }

    void withdraw(String callId, String actor, OffsetDateTime now) {
        db.sql("update help_call set withdrawn_by = ?, withdrawn_at = ? where call_id = ?").params(actor, now, callId).update();
    }
}
