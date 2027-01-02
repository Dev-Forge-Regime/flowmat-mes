package org.myweb.flowmat.mes.stop;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.myweb.flowmat.mes.support.IntegrationTestSupport;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;

class EquipmentStopTest extends IntegrationTestSupport {
    /** A Monday that is over, and the Friday before it. */
    private static final LocalDate MONDAY = LocalDate.now(ZoneId.of("Asia/Seoul")).with(TemporalAdjusters.previous(DayOfWeek.MONDAY));
    private static final LocalDate FRIDAY = MONDAY.minusDays(3);
    private static final List<Map<String, Object>> DAY_WITH_LUNCH = List.of(
        Map.of("shiftStart", "09:00", "shiftEnd", "12:00", "workDays", List.of(1, 2, 3, 4, 5)),
        Map.of("shiftStart", "13:00", "shiftEnd", "18:00", "workDays", List.of(1, 2, 3, 4, 5)));

    @Autowired
    private JdbcTemplate db;
    private String press;

    @BeforeEach
    void aPress() {
        press = machine("Press");
    }

    private String machine(String name) {
        return post("lee", "/api/equipments", Map.of("projectId", project, "equipmentName", name, "equipmentType", "machine")).data()
            .path("equipmentId").asString();
    }

    private static String at(LocalDate day, String time) {
        return day + "T" + time + ":00+09:00";
    }

    private Answer stop(String user, String machine, String requestId, String from, String to, String reasonId) {
        Map<String, Object> body = new HashMap<>(Map.of("requestId", requestId, "equipmentId", machine));
        body.put("startedAt", from);
        body.put("endedAt", to);
        body.put("reasonId", reasonId);
        return post(user, "/api/equipment-stops", body);
    }

    private Answer stop(String from, String to) {
        return stop("lee", press, UUID.randomUUID().toString(), from, to, null);
    }

    private Answer end(String user, JsonNode stop, String at) {
        Map<String, Object> body = new HashMap<>();
        body.put("endedAt", at);
        return post(user, "/api/equipment-stops/" + stop.path("stopId").asString() + "/end", body);
    }

    private JsonNode stops(String query) {
        return get("park", "/api/equipment-stops?projectId=" + project + query).data();
    }

    private String reason(String kind, String name) {
        return put("lee", "/api/reasons", Map.of("projectId", project, "kind", kind, "name", name)).data().path("reasonId").asString();
    }

    /** The machine's shifts, as if they had always been so. */
    private void shifts(String machine) {
        assertThat(put("lee", "/api/equipments/" + machine + "/calendar", Map.of("shifts", DAY_WITH_LUNCH)).message()).isEmpty();
        db.update("update equipment_schedule set effective_from = null where equipment_id = ?", machine);
    }

    @Test
    void aForgottenStopIsEndedLaterAtTheRightTimeAndKeepsWhoSaidSo() {
        JsonNode open = stop("lee", press, "s", at(FRIDAY, "10:00"), null, reason("stop", "고장")).data();
        assertThat(open.path("endedAt").isNull()).isTrue();
        // Long open, it is listed whatever days are asked for.
        assertThat(stops("&from=2020-01-01&to=2020-01-02").path("stops")).hasSize(1);
        assertThat(end("park", open, at(FRIDAY, "11:30")).status()).isEqualTo(403);
        assertThat(end(null, open, null).status()).isEqualTo(401);
        assertThat(end("lee", open, at(FRIDAY, "10:00")).status()).isEqualTo(400);
        assertThat(end("lee", open, OffsetDateTime.now().plusHours(1).toString()).status()).isEqualTo(400);

        JsonNode ended = end("kim", open, at(FRIDAY, "11:30")).data();
        assertThat(ended.path("startedBy").asString()).isEqualTo("lee");
        assertThat(ended.path("endedBy").asString()).isEqualTo("kim");
        assertThat(OffsetDateTime.parse(ended.path("endedAt").asString()).isEqual(OffsetDateTime.parse(at(FRIDAY, "11:30")))).isTrue();
        assertThat(OffsetDateTime.parse(ended.path("endRecordedAt").asString())).isAfter(OffsetDateTime.now().minusMinutes(1));
        assertThat(ended.path("minutes").asInt()).isEqualTo(90);
        // The same again is no second end; another time or person is refused.
        assertThat(end("kim", open, at(FRIDAY, "11:30")).status()).isEqualTo(200);
        assertThat(end("kim", open, at(FRIDAY, "11:40")).status()).isEqualTo(409);
        assertThat(end("lee", open, at(FRIDAY, "11:30")).status()).isEqualTo(409);

        assertThat(post("lee", "/api/equipment-stops/" + open.path("stopId").asString() + "/cancel", Map.of()).status()).isEqualTo(400);
        assertThat(post("lee", "/api/equipment-stops/" + open.path("stopId").asString() + "/cancel", Map.of("reason", "다른 설비")).data()
            .path("minutes").asInt()).isZero();
        assertThat(stops("&from=" + FRIDAY + "&to=" + FRIDAY).path("machines")).isEmpty();
        // Out of the way, so the time is free again.
        assertThat(stop(at(FRIDAY, "10:30"), at(FRIDAY, "11:00")).status()).isEqualTo(200);
    }

    @Test
    void stopsOfOneMachineNeverOverlap() throws Exception {
        assertThat(stop(at(FRIDAY, "10:00"), at(FRIDAY, "11:00")).status()).isEqualTo(200);
        assertThat(stop(at(FRIDAY, "10:59"), at(FRIDAY, "12:00")).status()).isEqualTo(409);
        assertThat(stop(at(FRIDAY, "09:00"), null).status()).isEqualTo(409);
        // Touching is not overlapping, and another machine stops when it likes.
        assertThat(stop(at(FRIDAY, "11:00"), at(FRIDAY, "12:00")).status()).isEqualTo(200);
        assertThat(stop("lee", machine("Saw"), "other", at(FRIDAY, "10:30"), null, null).status()).isEqualTo(200);

        // Two people press at once: one stop.
        try (var people = Executors.newFixedThreadPool(8)) {
            List<Callable<Integer>> presses = java.util.stream.IntStream.range(0, 8)
                .<Callable<Integer>>mapToObj(i -> () -> stop("lee", press, "p" + i, null, null, null).status()).toList();
            List<Integer> answers = new java.util.ArrayList<>();
            for (var one : people.invokeAll(presses)) {
                answers.add(one.get());
            }
            assertThat(answers).containsOnlyOnce(200).containsOnly(200, 409);
        }
        JsonNode open = stops("").path("stops").get(0);
        assertThat(open.path("endedAt").isNull()).isTrue();
        assertThat(stop(null, null).message()).contains("이미 정지해 있는");
        assertThat(end("lee", open, null).status()).isEqualTo(200);
        assertThat(stop(null, null).status()).isEqualTo(200);
    }

    @Test
    void theSamePressSentAgainCountsOnceAndWrongOnesAreRefused() {
        String fault = reason("stop", "고장");
        JsonNode first = stop("lee", press, "same", null, null, fault).data();
        assertThat(stop("lee", press, "same", null, null, fault).data().path("stopId")).isEqualTo(first.path("stopId"));
        assertThat(stop("lee", press, "same", null, null, null).status()).isEqualTo(409);
        String saw = machine("Saw");
        assertThat(stop("lee", saw, "a", null, null, reason("pause", "고장")).status()).isEqualTo(400);
        assertThat(stop("park", saw, "b", null, null, null).status()).isEqualTo(403);
        assertThat(stop(null, "none", "c", null, null, null).status()).isEqualTo(401);
        assertThat(stop("lee", "none", "d", null, null, null).status()).isEqualTo(404);
        assertThat(stop("lee", saw, "e", at(FRIDAY, "10:00"), at(FRIDAY, "09:00"), null).status()).isEqualTo(400);
        assertThat(get("stranger", "/api/equipment-stops?projectId=" + project).status()).isEqualTo(403);
    }

    @Test
    void nightsBreaksAndHolidaysAreLeftOutAndSaidSo() {
        shifts(press);
        String fault = reason("stop", "고장");
        assertThat(stop("lee", press, "w", at(FRIDAY, "16:00"), at(MONDAY, "14:00"), fault).status()).isEqualTo(200);
        String days = "&from=" + FRIDAY + "&to=" + MONDAY;
        // Friday 16-18, Monday 9-12 and 13-14: 6 hours of 70.
        JsonNode machine = stops(days).path("machines").get(0);
        assertThat(machine.path("minutes").asInt()).isEqualTo(360);
        assertThat(machine.path("leftOutMinutes").asInt()).isEqualTo(64 * 60);
        assertThat(machine.path("byClock").asInt()).isZero();
        // Only what falls into the days asked for.
        assertThat(stops("&from=" + MONDAY + "&to=" + MONDAY).path("machines").get(0).path("minutes").asInt()).isEqualTo(240);
        JsonNode total = get("park", "/api/reasons/totals?projectId=" + project + days).data().path("stops").get(0);
        assertThat(total.path("name").asString()).isEqualTo("고장");
        assertThat(total.path("amount").asInt()).isEqualTo(360);
        assertThat(total.path("leftOut").asInt()).isEqualTo(64 * 60);

        flowMat.holiday(project, MONDAY.toString(), true);
        assertThat(stops(days).path("machines").get(0).path("minutes").asInt()).isEqualTo(120);

        // Without shifts nothing can be left out, and the answer says that too.
        assertThat(stop("lee", machine("Saw"), "x", at(FRIDAY, "16:00"), at(MONDAY, "14:00"), null).status()).isEqualTo(200);
        JsonNode saw = stops(days).path("machines").get(0);
        assertThat(saw.path("minutes").asInt()).isEqualTo(70 * 60);
        assertThat(saw.path("byClock").asInt()).isEqualTo(1);
    }

    @Test
    void aPauseCountsInTheMachinesShiftsOrElseInThePersons() {
        String parts = reason("pause", "자재 없음");
        String withPress = pausedStep(press, parts);
        String byHand = pausedStep(null, parts);
        String days = "&from=" + FRIDAY + "&to=" + FRIDAY;
        // Nobody's shifts are known: 70 hours each.
        JsonNode total = get("park", "/api/reasons/totals?projectId=" + project + days).data().path("pauses").get(0);
        assertThat(total.path("amount").asInt()).isEqualTo(2 * 70 * 60);
        assertThat(total.path("byClock").asInt()).isEqualTo(2);

        shifts(press);
        total = get("park", "/api/reasons/totals?projectId=" + project + days).data().path("pauses").get(0);
        assertThat(total.path("amount").asInt()).isEqualTo(360 + 70 * 60);
        assertThat(total.path("byClock").asInt()).isEqualTo(1);

        // The person who paused works mornings only.
        assertThat(put("lee", "/api/projects/" + project + "/workers/lee/shifts", Map.of("shifts",
            List.of(Map.of("shiftStart", "09:00", "shiftEnd", "13:00", "workDays", List.of(1, 2, 3, 4, 5))))).message()).isEmpty();
        db.update("update worker_schedule set effective_from = null where project_id = ?", project);
        total = get("park", "/api/reasons/totals?projectId=" + project + days).data().path("pauses").get(0);
        assertThat(total.path("amount").asInt()).isEqualTo(360 + 240);
        assertThat(total.path("leftOut").asInt()).isEqualTo(2 * 70 * 60 - 600);
        assertThat(total.path("byClock").asInt()).isZero();
        assertThat(withPress).isNotEqualTo(byHand);
    }

    /** A step paused from Friday 16:00 to Monday 14:00. */
    private String pausedStep(String machine, String reasonId) {
        String item = item("P-" + UUID.randomUUID().toString().substring(0, 8));
        String revision = post("lee", "/api/routings", Map.of("projectId", project, "itemId", item)).data().path("revisions").get(0)
            .path("routingRevisionId").asString();
        Map<String, Object> cut = new HashMap<>(Map.of("stepName", "절단", "workCenter", "1라인", "runMinutes", 1));
        cut.put("equipmentId", machine);
        put("lee", "/api/routing-revisions/" + revision, Map.of("expectedVersion", 0, "baseQuantity", 1, "steps", List.of(cut)));
        post("kim", "/api/routing-revisions/" + revision + "/approve", Map.of("expectedVersion", 1));
        String step = post("lee", "/api/jobs", Map.of("projectId", project, "requestId", item, "itemId", item, "targetQuantity", 1)).data()
            .path("steps").get(0).path("jobStepId").asString();
        for (String kind : List.of("start", "pause", "start")) {
            Map<String, Object> body = new HashMap<>(Map.of("requestId", UUID.randomUUID().toString(), "kind", kind));
            body.put("reasonId", "pause".equals(kind) ? reasonId : null);
            assertThat(post("lee", "/api/job-steps/" + step + "/events", body).message()).isEmpty();
        }
        db.update("update job_step_event set happened_at = ?::timestamptz where job_step_id = ? and event_kind = 'pause'", at(FRIDAY, "16:00"), step);
        db.update("update job_step_event set happened_at = ?::timestamptz where job_step_id = ? and job_step_event_id ="
            + " (select max(job_step_event_id) from job_step_event where job_step_id = ?)", at(MONDAY, "14:00"), step, step);
        return step;
    }
}
