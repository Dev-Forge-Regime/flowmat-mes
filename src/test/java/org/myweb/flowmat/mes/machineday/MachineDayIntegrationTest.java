package org.myweb.flowmat.mes.machineday;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.myweb.flowmat.mes.support.IntegrationTestSupport;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;

/** From the presses, stops and calendars in the database to the answer. How time is counted is in {@link MachineTimeTest}. */
class MachineDayIntegrationTest extends IntegrationTestSupport {
    /** A Monday that is over, and the Friday before it. */
    private static final LocalDate MONDAY = LocalDate.now(ZoneId.of("Asia/Seoul")).with(TemporalAdjusters.previous(DayOfWeek.MONDAY));
    private static final LocalDate FRIDAY = MONDAY.minusDays(3);

    @Autowired
    private JdbcTemplate db;

    private String machine(String name, boolean shifts) {
        String id = post("lee", "/api/equipments", Map.of("projectId", project, "equipmentName", name, "equipmentType", "machine")).data()
            .path("equipmentId").asString();
        if (shifts) {
            assertThat(put("lee", "/api/equipments/" + id + "/calendar", Map.of("shifts", List.of(
                Map.of("shiftStart", "09:00", "shiftEnd", "12:00", "workDays", List.of(1, 2, 3, 4, 5)),
                Map.of("shiftStart", "13:00", "shiftEnd", "18:00", "workDays", List.of(1, 2, 3, 4, 5))))).message()).isEmpty();
            db.update("update equipment_schedule set effective_from = null where equipment_id = ?", id);
        }
        return id;
    }

    private static String at(LocalDate day, String time) {
        return day + "T" + time + ":00+09:00";
    }

    /** A job of one step at two minutes a piece. */
    private String step(String machine) {
        String item = item("P-" + UUID.randomUUID().toString().substring(0, 8));
        String revision = post("lee", "/api/routings", Map.of("projectId", project, "itemId", item)).data().path("revisions").get(0)
            .path("routingRevisionId").asString();
        Map<String, Object> cut = new HashMap<>(Map.of("stepName", "절단", "workCenter", "1라인", "runMinutes", 20));
        cut.put("equipmentId", machine);
        put("lee", "/api/routing-revisions/" + revision, Map.of("expectedVersion", 0, "baseQuantity", 10, "steps", List.of(cut)));
        post("kim", "/api/routing-revisions/" + revision + "/approve", Map.of("expectedVersion", 1));
        return post("lee", "/api/jobs", Map.of("projectId", project, "requestId", item, "itemId", item, "targetQuantity", 100)).data()
            .path("steps").get(0).path("jobStepId").asString();
    }

    private void press(String step, String kind, String at, int good, int defect, String reasonId) {
        Map<String, Object> body = new HashMap<>(Map.of("requestId", UUID.randomUUID().toString(), "kind", kind, "goodQuantity", good, "defectQuantity", defect));
        body.put("reasonId", reasonId);
        assertThat(post("lee", "/api/job-steps/" + step + "/events", body).message()).isEmpty();
        db.update("update job_step_event set happened_at = ?::timestamptz where job_step_event_id ="
            + " (select max(job_step_event_id) from job_step_event where job_step_id = ?)", at, step);
    }

    private void stop(String machine, String from, String to, String reasonId) {
        Map<String, Object> body = new HashMap<>(Map.of("requestId", UUID.randomUUID().toString(), "equipmentId", machine, "startedAt", from, "endedAt", to));
        body.put("reasonId", reasonId);
        assertThat(post("lee", "/api/equipment-stops", body).message()).isEmpty();
    }

    private String reason(String kind, String name) {
        return put("lee", "/api/reasons", Map.of("projectId", project, "kind", kind, "name", name)).data().path("reasonId").asString();
    }

    private JsonNode days(LocalDate from, LocalDate to) {
        Answer answer = get("park", "/api/machine-days?projectId=" + project + "&from=" + from + "&to=" + to);
        assertThat(answer.message()).isEmpty();
        return answer.data();
    }

    @Test
    void onlyMembersReadAndOnlyTheirOwnProject() {
        String path = "/api/machine-days?projectId=" + project;
        assertThat(get(null, path).status()).isEqualTo(401);
        assertThat(get("stranger", path).status()).isEqualTo(403);
        assertThat(get("park", "/api/machine-days?projectId=none").status()).isEqualTo(404);
        String press = machine("Press", true);
        stop(press, at(FRIDAY, "10:00"), at(FRIDAY, "11:00"), null);
        flowMat.member("other", "park", "viewer");
        assertThat(get("park", path).data().path("machines")).hasSize(1);
        assertThat(get("park", "/api/machine-days?projectId=other&from=" + FRIDAY).data().path("machines")).isEmpty();
        assertThat(get("park", path + "&from=2026-02-02&to=2026-02-01").status()).isEqualTo(400);
        assertThat(get("park", path + "&from=2026-01-01&to=2026-04-03").status()).isEqualTo(400);
        assertThat(get("park", path + "&from=2026-01-01&to=2026-04-02").status()).isEqualTo(200);
    }

    @Test
    void theDaysOfAWeekAddUpAndWhatCostTheMostComesFirst() {
        String press = machine("Press", true);
        String saw = machine("Saw", false);
        String step = step(press);
        press(step, "start", at(FRIDAY, "09:00"), 0, 0, null);
        press(step, "pause", at(FRIDAY, "15:00"), 0, 0, reason("pause", "자재 없음"));
        press(step, "report", at(FRIDAY, "15:00"), 90, 10, null);
        press(step, "start", at(MONDAY, "10:00"), 0, 0, null);
        press(step, "finish", at(MONDAY, "18:00"), 50, 0, null);
        stop(press, at(FRIDAY, "10:00"), at(FRIDAY, "10:30"), reason("stop", "고장"));
        JsonNode all = days(FRIDAY, MONDAY);

        JsonNode machine = all.path("machines").get(0);
        assertThat(machine.path("equipmentName").asString()).isEqualTo("Press");
        JsonNode friday = machine.path("days").get(0).path("figures");
        assertThat(friday.path("plannedMinutes").asInt()).isEqualTo(480);
        assertThat(friday.path("runMinutes").asInt()).isEqualTo(270);
        assertThat(friday.path("unconfirmedMinutes").asInt()).isEqualTo(60);
        assertThat(friday.path("standardMinutes").asInt()).isEqualTo(200);
        assertThat(friday.path("performance").asDouble()).isEqualTo(0.7407);
        assertThat(friday.path("quality").asDouble()).isEqualTo(0.9);
        assertThat(machine.path("days").get(1).path("figures").path("missing").get(0).path("kind").asString()).isEqualTo("day_off");
        JsonNode total = machine.path("total");
        assertThat(total.path("plannedMinutes").asInt()).isEqualTo(960);
        assertThat(total.path("runMinutes").asInt()).isEqualTo(270 + 420);
        // Without shifts nothing is known of the saw, and nothing is made up.
        JsonNode other = all.path("machines").get(1).path("total");
        assertThat(all.path("machines").get(1).path("equipmentId").asString()).isEqualTo(saw);
        assertThat(other.path("plannedMinutes").isNull()).isTrue();
        assertThat(other.path("oee").isNull()).isTrue();
        assertThat(other.path("datesWithoutShifts").asInt()).isEqualTo(4);

        // 690 minutes for 300 of standard, then the pause of Friday 15-18 and Monday 9-10, of which the weekend is no part.
        JsonNode losses = all.path("losses");
        assertThat(losses.get(0).path("kind").asString()).isEqualTo("slow");
        assertThat(losses.get(0).path("minutes").asDouble()).isBetween(389.9, 390.1);
        assertThat(losses.get(1).path("reason").asString()).isEqualTo("자재 없음");
        assertThat(losses.get(1).path("minutes").asInt()).isEqualTo(240);
        assertThat(losses.get(1).path("times").asInt()).isEqualTo(1);
        assertThat(losses.get(2).path("reason").asString()).isEqualTo("고장");

        flowMat.holiday(project, MONDAY.toString(), true);
        JsonNode holiday = days(MONDAY, MONDAY).path("machines").get(0).path("total");
        assertThat(holiday.path("plannedMinutes").asInt()).isZero();
        // Somebody began and ended it on the holiday.
        assertThat(holiday.path("outsideMinutes").asInt()).isEqualTo(480);
    }

    @Test
    void aStepBegunBeforeTheDaysIsReadAndCancelledOnesAreNot() {
        String press = machine("Press", true);
        String step = step(press);
        press(step, "start", at(FRIDAY, "09:00"), 0, 0, null);
        // Still running: the weekend is not work, and Monday counts in full.
        JsonNode monday = days(MONDAY, MONDAY).path("machines").get(0).path("total");
        assertThat(monday.path("runMinutes").asInt()).isEqualTo(480);
        assertThat(monday.path("outsideMinutes").asInt()).isZero();
        assertThat(monday.path("performance").isNull()).isTrue();
        assertThat(monday.path("missing").get(1).path("steps").get(0).asString()).isEqualTo("1번 절단");

        stop(press, at(FRIDAY, "10:00"), at(FRIDAY, "11:00"), null);
        db.update("update equipment_stop set cancelled_by = 'lee', cancelled_at = now(), cancel_reason = 'x' where equipment_id = ?", press);
        assertThat(days(FRIDAY, FRIDAY).path("machines").get(0).path("total").path("standing")).isEmpty();
    }

    @Test
    void workWithoutAMachineIsSaidAndAMachineOutOfUseIsShownOnlyWhenItWorked() {
        String step = step(null);
        press(step, "start", at(FRIDAY, "09:00"), 0, 0, null);
        press(step, "finish", at(FRIDAY, "10:00"), 10, 0, null);
        String press = machine("Press", true);
        stop(press, at(FRIDAY, "10:00"), at(FRIDAY, "11:00"), null);
        db.update("update equipment set equipment_status = 'inactive' where equipment_id = ?", press);
        assertThat(days(FRIDAY, FRIDAY).path("withoutMachine").asInt()).isEqualTo(1);
        assertThat(days(FRIDAY, FRIDAY).path("machines")).hasSize(1);
        assertThat(days(MONDAY, MONDAY).path("withoutMachine").asInt()).isZero();
        assertThat(days(MONDAY, MONDAY).path("machines")).isEmpty();
    }
}
