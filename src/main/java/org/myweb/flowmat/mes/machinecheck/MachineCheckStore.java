package org.myweb.flowmat.mes.machinecheck;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.myweb.flowmat.mes.global.Input;
import org.myweb.flowmat.mes.machinecheck.MachineCheckViews.Answer;
import org.myweb.flowmat.mes.machinecheck.MachineCheckViews.CheckList;
import org.myweb.flowmat.mes.machinecheck.MachineCheckViews.Fix;
import org.myweb.flowmat.mes.machinecheck.MachineCheckViews.Item;
import org.myweb.flowmat.mes.machinecheck.MachineCheckViews.Sheet;
import org.myweb.flowmat.mes.machinecheck.MachineCheckViews.Wrong;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** The tables of V11. Rows are only ever added. */
@Repository
@RequiredArgsConstructor
class MachineCheckStore {
    private final JdbcClient db;

    /** A sheet's or an answer's place: which machine of which project it is about. */
    record Place(String projectId, String equipmentId, String sheetId) {
    }

    /** Every change to a machine's checks takes this lock first and holds it until the transaction ends. */
    void lock(String equipmentId) {
        db.sql("select 1 from pg_advisory_xact_lock(hashtext('machine-check|' || :id))").param("id", equipmentId).query(Integer.class).single();
    }

    /** Every version of the machines' lists, earliest first, by machine. */
    Map<String, List<CheckList>> lists(Collection<String> equipmentIds) {
        if (equipmentIds.isEmpty()) {
            return Map.of();
        }
        Map<String, List<Item>> items = new LinkedHashMap<>();
        db.sql("""
            select i.* from machine_check_item i join machine_check_list l on l.list_id = i.list_id
            where l.equipment_id in (:ids) order by i.list_id, i.item_no""").param("ids", equipmentIds)
            .query((row, number) -> items.computeIfAbsent(row.getString("list_id"), id -> new java.util.ArrayList<>()).add(new Item(row.getString("item_id"),
                row.getInt("item_no"), row.getString("question"), row.getBoolean("measured"), row.getString("unit"),
                Input.plain(row.getBigDecimal("lower_limit")), Input.plain(row.getBigDecimal("upper_limit"))))).list();
        record Row(String equipmentId, CheckList list) {
        }
        return db.sql("select * from machine_check_list where equipment_id in (:ids) order by equipment_id, version_no").param("ids", equipmentIds)
            .query((row, number) -> new Row(row.getString("equipment_id"), new CheckList(row.getString("list_id"), row.getInt("version_no"),
                row.getObject("effective_from", LocalDate.class), row.getString("created_by"), items.getOrDefault(row.getString("list_id"), List.of()))))
            .list().stream().collect(Collectors.groupingBy(Row::equipmentId, Collectors.mapping(Row::list, Collectors.toList())));
    }

    void add(String projectId, String equipmentId, CheckList list, OffsetDateTime now) {
        db.sql("""
            insert into machine_check_list(list_id, project_id, equipment_id, version_no, effective_from, created_by, created_at)
            values (:id, :project, :equipment, :version, :from, :by, :at)""")
            .param("id", list.listId()).param("project", projectId).param("equipment", equipmentId).param("version", list.versionNo())
            .param("from", list.effectiveFrom()).param("by", list.createdBy()).param("at", now).update();
        for (Item one : list.items()) {
            db.sql("""
                insert into machine_check_item(item_id, list_id, item_no, question, measured, unit, lower_limit, upper_limit)
                values (?, ?, ?, ?, ?, ?, ?, ?)""")
                .params(java.util.Arrays.asList(one.itemId(), list.listId(), one.itemNo(), one.question(), one.measured(), one.unit(), one.lowerLimit(), one.upperLimit()))
                .update();
        }
    }

    /** The sheets of the machines on the days, both included. */
    List<Sheet> sheets(Collection<String> equipmentIds, LocalDate from, LocalDate to) {
        if (equipmentIds.isEmpty()) {
            return List.of();
        }
        return sheets("s.equipment_id in (:ids) and s.check_date between :from and :to", Map.of("ids", equipmentIds, "from", from, "to", to));
    }

    Optional<Sheet> sheet(String sheetId) {
        return sheets("s.sheet_id = :id", Map.of("id", sheetId)).stream().findFirst();
    }

    Optional<Sheet> sheetOfRequest(String projectId, String requestId) {
        return sheets("s.project_id = :project and s.request_id = :request", Map.of("project", projectId, "request", requestId)).stream().findFirst();
    }

    private List<Sheet> sheets(String which, Map<String, ?> params) {
        Map<String, List<Answer>> answers = new LinkedHashMap<>();
        db.sql("""
            select a.*, f.done, f.done_by, f.done_at, exists (select 1 from machine_check_answer b where b.replaces_id = a.answer_id) as replaced
            from machine_check_answer a join machine_check_sheet s on s.sheet_id = a.sheet_id join machine_check_item i on i.item_id = a.item_id
            left join machine_check_fix f on f.answer_id = a.answer_id
            where\s""" + which + " order by a.answered_at, i.item_no").params(params)
            .query((row, number) -> answers.computeIfAbsent(row.getString("sheet_id"), id -> new java.util.ArrayList<>()).add(answer(row))).list();
        return db.sql("select s.* from machine_check_sheet s where " + which + " order by s.check_date").params(params)
            .query((row, number) -> new Sheet(row.getString("sheet_id"), row.getString("equipment_id"), row.getObject("check_date", LocalDate.class),
                row.getString("list_id"), row.getString("checked_by"), row.getObject("checked_at", OffsetDateTime.class),
                answers.getOrDefault(row.getString("sheet_id"), List.of()))).list();
    }

    private static Answer answer(ResultSet row) throws SQLException {
        String done = row.getString("done");
        return new Answer(row.getString("answer_id"), row.getString("item_id"), Input.plain(row.getBigDecimal("measured_value")), row.getBoolean("passed"),
            row.getString("note"), row.getString("answered_by"), row.getObject("answered_at", OffsetDateTime.class), row.getString("replaces_id"),
            row.getString("replace_reason"), row.getBoolean("replaced"),
            done == null ? null : new Fix(done, row.getString("done_by"), row.getObject("done_at", OffsetDateTime.class)));
    }

    void add(String projectId, Sheet sheet, String requestId) {
        db.sql("""
            insert into machine_check_sheet(sheet_id, project_id, equipment_id, list_id, check_date, request_id, checked_by, checked_at)
            values (?, ?, ?, ?, ?, ?, ?, ?)""")
            .params(sheet.sheetId(), projectId, sheet.equipmentId(), sheet.listId(), sheet.day(), requestId, sheet.checkedBy(), sheet.checkedAt()).update();
        sheet.answers().forEach(one -> add(sheet.sheetId(), one, requestId));
    }

    void add(String sheetId, Answer one, String requestId) {
        db.sql("""
            insert into machine_check_answer(answer_id, sheet_id, item_id, measured_value, passed, note, answered_by, answered_at, replaces_id,
                                             replace_reason, request_id)
            values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""")
            .params(java.util.Arrays.asList(one.answerId(), sheetId, one.itemId(), one.value(), one.passed(), one.note(), one.answeredBy(), one.answeredAt(),
                one.replacesId(), one.replaceReason(), requestId)).update();
    }

    /** Whether the request id was the one that brought the answer. */
    boolean broughtBy(String answerId, String requestId) {
        return db.sql("select request_id from machine_check_answer where answer_id = ?").param(answerId).query(String.class).single().equals(requestId);
    }

    Optional<Place> placeOf(String answerId) {
        return db.sql("""
            select s.project_id, s.equipment_id, s.sheet_id from machine_check_answer a join machine_check_sheet s on s.sheet_id = a.sheet_id
            where a.answer_id = ?""").param(answerId)
            .query((row, number) -> new Place(row.getString(1), row.getString(2), row.getString(3))).optional();
    }

    void add(String answerId, Fix fix) {
        db.sql("insert into machine_check_fix(answer_id, done, done_by, done_at) values (?, ?, ?, ?)")
            .params(answerId, fix.done(), fix.doneBy(), fix.doneAt()).update();
    }

    /** What is wrong on the project's machines, whenever it was found, until something was done about it or the answer was corrected. */
    List<Wrong> wrong(String projectId) {
        return db.sql("""
            select a.*, s.check_date, e.equipment_id, e.equipment_name, i.question, i.unit, i.lower_limit, i.upper_limit
            from machine_check_answer a
            join machine_check_sheet s on s.sheet_id = a.sheet_id
            join machine_check_item i on i.item_id = a.item_id
            join equipment e on e.equipment_id = s.equipment_id
            where s.project_id = :project and not a.passed and e.deleted_yn = 'N'
              and not exists (select 1 from machine_check_answer b where b.replaces_id = a.answer_id)
              and not exists (select 1 from machine_check_fix f where f.answer_id = a.answer_id)
            order by s.check_date, e.equipment_name, i.item_no""").param("project", projectId)
            .query((row, number) -> {
                BigDecimal value = Input.plain(row.getBigDecimal("measured_value"));
                return new Wrong(row.getString("answer_id"), row.getString("equipment_id"), row.getString("equipment_name"),
                    row.getObject("check_date", LocalDate.class), row.getString("question"), value, row.getString("unit"),
                    Input.plain(row.getBigDecimal("lower_limit")), Input.plain(row.getBigDecimal("upper_limit")), row.getString("note"),
                    row.getString("answered_by"), row.getObject("answered_at", OffsetDateTime.class));
            }).list();
    }
}
