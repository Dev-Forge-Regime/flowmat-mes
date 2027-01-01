package org.myweb.flowmat.mes.reason;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.myweb.flowmat.mes.support.IntegrationTestSupport;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;

class ReasonIntegrationTest extends IntegrationTestSupport {
    @Autowired
    private JdbcTemplate db;

    private String reason(String kind, String name) {
        return put("lee", "/api/reasons", Map.of("projectId", project, "kind", kind, "name", name)).data().path("reasonId").asString();
    }

    private String step() {
        String item = item("P-1");
        String revision = post("lee", "/api/routings", Map.of("projectId", project, "itemId", item)).data().path("revisions").get(0)
            .path("routingRevisionId").asString();
        put("lee", "/api/routing-revisions/" + revision, Map.of("expectedVersion", 0, "baseQuantity", 1,
            "steps", List.of(Map.of("stepName", "절단", "workCenter", "1라인", "runMinutes", 1))));
        post("kim", "/api/routing-revisions/" + revision + "/approve", Map.of("expectedVersion", 1));
        return post("lee", "/api/jobs", Map.of("projectId", project, "requestId", "r", "itemId", item, "targetQuantity", 10)).data()
            .path("steps").get(0).path("jobStepId").asString();
    }

    private Answer press(String step, String kind, Object defect, String reasonId) {
        return press(step, UUID.randomUUID().toString(), kind, defect, reasonId);
    }

    private Answer press(String step, String requestId, String kind, Object defect, String reasonId) {
        Map<String, Object> body = new HashMap<>(Map.of("requestId", requestId, "kind", kind));
        body.put("defectQuantity", defect);
        body.put("reasonId", reasonId);
        return post("lee", "/api/job-steps/" + step + "/events", body);
    }

    private JsonNode totals() {
        return get("park", "/api/reasons/totals?projectId=" + project).data();
    }

    @Test
    void theListIsKeptByNameAndSwitchedOff() {
        String id = reason("pause", "자재 없음");
        assertThat(reason("pause", "자재 없음")).isEqualTo(id);
        reason("defect", "자재 없음");
        put("lee", "/api/reasons", Map.of("projectId", project, "kind", "pause", "name", "자재 없음", "active", false));
        JsonNode list = get("park", "/api/reasons?projectId=" + project).data();
        assertThat(list).hasSize(2);
        assertThat(list.get(0).path("active").asBoolean()).isFalse();
        assertThat(put("park", "/api/reasons", Map.of("projectId", project, "kind", "pause", "name", "x")).status()).isEqualTo(403);
        assertThat(put("lee", "/api/reasons", Map.of("projectId", project, "kind", "lunch", "name", "x")).status()).isEqualTo(400);
    }

    @Test
    void pausesAndDefectsAddUpByReasonLargestFirst() {
        String parts = reason("pause", "자재 없음");
        String fault = reason("pause", "고장");
        String scratch = reason("defect", "긁힘");
        String step = step();
        press(step, "start", null, null);
        pause(step, parts, 30);
        press(step, "start", null, null);
        pause(step, fault, 50);
        press(step, "start", null, null);
        press(step, "pause", null, null);
        press(step, "report", 3, scratch);
        press(step, "report", 1, null);
        // Put right by the foreman under the same reason.
        press(step, "correct", -1, scratch);

        JsonNode totals = totals();
        assertThat(totals.path("pauses")).hasSize(3);
        assertThat(totals.path("pauses").get(0).path("name").asString()).isEqualTo("고장");
        assertThat(totals.path("pauses").get(0).path("amount").asInt()).isBetween(50, 51);
        assertThat(totals.path("pauses").get(1).path("amount").asInt()).isBetween(30, 31);
        assertThat(totals.path("pauses").get(2).path("name").isNull()).isTrue();
        assertThat(totals.path("defects").get(0).path("amount").asInt()).isEqualTo(2);
        assertThat(totals.path("defects").get(1).path("amount").asInt()).isEqualTo(1);
        assertThat(get("stranger", "/api/reasons/totals?projectId=" + project).status()).isEqualTo(403);
        assertThat(get("park", "/api/reasons/totals?projectId=" + project + "&from=2027-02-01&to=2027-01-01").status()).isEqualTo(400);
    }

    @Test
    void cancellingTheJobEndsItsPause() {
        String parts = reason("pause", "자재 없음");
        String step = step();
        press(step, "start", null, null);
        pause(step, parts, 60);
        String job = db.queryForObject("select job_id from job_step where job_step_id = ?", String.class, step);
        assertThat(post("lee", "/api/jobs/" + job + "/cancel", Map.of("reason", "주문 취소")).status()).isEqualTo(200);
        db.update("update job set cancelled_at = cancelled_at - interval '40 minutes' where job_id = ?", job);
        assertThat(totals().path("pauses").get(0).path("amount").asInt()).isBetween(20, 21);
    }

    /** A pause that began some minutes ago. */
    private void pause(String step, String reason, int minutes) {
        assertThat(press(step, "pause", null, reason).message()).isEmpty();
        db.update("update job_step_event set happened_at = happened_at - make_interval(mins => ?) where reason_id = ?", minutes, reason);
    }

    @Test
    void aReasonMustFitThePress() {
        String parts = reason("pause", "자재 없음");
        String scratch = reason("defect", "긁힘");
        String step = step();
        assertThat(press(step, "start", null, parts).message()).contains("사유를 받지");
        press(step, "start", null, null);
        assertThat(press(step, "report", 1, parts).message()).contains("목록에 없는");
        assertThat(press(step, "pause", null, scratch).status()).isEqualTo(400);
        assertThat(press(step, "pause", null, "nowhere").status()).isEqualTo(400);
        assertThat(press(step, "p", "pause", null, parts).status()).isEqualTo(200);
        assertThat(press(step, "p", "pause", null, parts).status()).isEqualTo(200);
        assertThat(press(step, "p", "pause", null, null).status()).isEqualTo(409);
    }
}
