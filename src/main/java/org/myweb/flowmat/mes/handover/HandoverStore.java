package org.myweb.flowmat.mes.handover;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.myweb.flowmat.mes.handover.Handovers.Handover;
import org.myweb.flowmat.mes.handover.Handovers.Line;
import org.myweb.flowmat.mes.handover.Handovers.Note;
import org.myweb.flowmat.mes.handover.ShiftTimes.Time;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

@Repository
@RequiredArgsConstructor
class HandoverStore {
    private final JdbcClient db;
    private final JsonMapper json;

    record Row(String projectId, String requestId, Time time, Handover handover) {
    }

    /** Handing over a project's shifts takes turns until the transaction ends. */
    void lock(String projectId) {
        db.sql("select 1 from pg_advisory_xact_lock(hashtext('handover|' || ?))").param(projectId).query(Integer.class).single();
    }

    Optional<Row> find(String handoverId, boolean lock) {
        return db.sql("select * from handover where handover_id = ?" + (lock ? " for update" : "")).param(handoverId).query(this::row).optional();
    }

    Optional<Row> ofRequest(String projectId, String requestId) {
        return db.sql("select * from handover where project_id = ? and request_id = ?").params(projectId, requestId).query(this::row).optional();
    }

    List<Row> of(String projectId, LocalDate first, LocalDate last) {
        return db.sql("select * from handover where project_id = ? and shift_date between ? and ? order by shift_start").params(projectId, first, last)
            .query(this::row).list();
    }

    private Row row(java.sql.ResultSet row, int number) throws java.sql.SQLException {
        String id = row.getString("handover_id");
        List<Note> notes = db.sql("select * from handover_note where handover_id = ? order by added_at, note_id").param(id)
            .query((one, index) -> new Note(one.getString("note_id"), one.getString("note"), one.getString("added_by"),
                one.getObject("added_at", OffsetDateTime.class))).list();
        return new Row(row.getString("project_id"), row.getString("request_id"), new Time(row.getObject("shift_date", LocalDate.class),
            row.getObject("shift_start", OffsetDateTime.class).toInstant(), row.getObject("shift_end", OffsetDateTime.class).toInstant(),
            row.getBoolean("whole_day")), new Handover(id, row.getString("handed_by"), row.getObject("handed_at", OffsetDateTime.class),
            row.getString("note"), json.readValue(row.getString("lines"), new TypeReference<List<Line>>() { }), notes, row.getString("confirmed_by"),
            row.getObject("confirmed_at", OffsetDateTime.class)));
    }

    void add(String id, String projectId, Time time, List<Line> lines, String note, String requestId, String actor, OffsetDateTime at) {
        db.sql("""
            insert into handover(handover_id, project_id, shift_date, shift_start, shift_end, whole_day, lines, note, request_id, handed_by, handed_at)
            values (?, ?, ?, ?, ?, ?, ?::jsonb, ?, ?, ?, ?)""")
            .params(Arrays.asList(id, projectId, time.day(), time.start().atOffset(java.time.ZoneOffset.UTC), time.end().atOffset(java.time.ZoneOffset.UTC),
                time.wholeDay(), json.writeValueAsString(lines), note, requestId, actor, at)).update();
    }

    void confirm(String handoverId, String actor, OffsetDateTime at) {
        db.sql("update handover set confirmed_by = ?, confirmed_at = ? where handover_id = ?").params(actor, at, handoverId).update();
    }

    /** The note a request id brought: its words and who wrote it. */
    Optional<Note> noteOfRequest(String handoverId, String requestId) {
        return db.sql("select * from handover_note where handover_id = ? and request_id = ?").params(handoverId, requestId)
            .query((one, index) -> new Note(one.getString("note_id"), one.getString("note"), one.getString("added_by"),
                one.getObject("added_at", OffsetDateTime.class))).optional();
    }

    void addNote(String noteId, String handoverId, String note, String requestId, String actor, OffsetDateTime at) {
        db.sql("insert into handover_note(note_id, handover_id, note, request_id, added_by, added_at) values (?, ?, ?, ?, ?, ?)")
            .params(noteId, handoverId, note, requestId, actor, at).update();
    }
}
