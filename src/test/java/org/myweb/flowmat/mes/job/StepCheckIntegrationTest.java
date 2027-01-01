package org.myweb.flowmat.mes.job;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.myweb.flowmat.mes.support.IntegrationTestSupport;
import tools.jackson.databind.JsonNode;

class StepCheckIntegrationTest extends IntegrationTestSupport {
    private static final Map<String, Object> PRESSURE = Map.of("checkName", "압력", "measured", true, "unit", "bar", "lowerLimit", -0.5, "upperLimit", 6);
    private static final Map<String, Object> LOOKS = Map.of("checkName", "외관", "measured", false);
    private static final Map<String, Object> CLEAN = Map.of("checkName", "청소", "required", false);

    private String revision;

    private Answer save(int version, Object... checks) {
        return put("lee", "/api/routing-revisions/" + revision, Map.of("expectedVersion", version, "baseQuantity", 1,
            "steps", List.of(Map.of("stepName", "절단", "workCenter", "1라인", "runMinutes", 1, "checks", List.of(checks)))));
    }

    private String routing(String item) {
        JsonNode routing = post("lee", "/api/routings", Map.of("projectId", project, "itemId", item)).data();
        revision = routing.path("revisions").get(0).path("routingRevisionId").asString();
        return routing.path("routingId").asString();
    }

    /** The only step of a new job whose routing has the three checks. */
    private JsonNode step() {
        String item = item("P-1");
        String routing = routing(item);
        assertThat(save(0, PRESSURE, LOOKS, CLEAN).message()).isEmpty();
        assertThat(post("kim", "/api/routing-revisions/" + revision + "/approve", Map.of("expectedVersion", 1)).message()).isEmpty();
        // The next draft starts with them too.
        assertThat(post("lee", "/api/routings/" + routing + "/revisions", Map.of("copyFromRevisionId", revision)).data().path("steps").get(0)
            .path("checks")).hasSize(3);
        return post("lee", "/api/jobs", Map.of("projectId", project, "requestId", "r", "itemId", item, "targetQuantity", 5)).data()
            .path("steps").get(0);
    }

    private Answer press(JsonNode step, String kind, Object good) {
        return post("lee", "/api/job-steps/" + step.path("jobStepId").asString() + "/events",
            Map.of("requestId", UUID.randomUUID().toString(), "kind", kind, "goodQuantity", good));
    }

    private Answer check(String user, JsonNode step, int index, String requestId, Object value, Boolean passed) {
        Map<String, Object> body = new HashMap<>(Map.of("requestId", requestId, "checkId", step.path("checks").get(index).path("checkId").asString()));
        body.put("value", value);
        body.put("passed", passed);
        return post(user, "/api/job-steps/" + step.path("jobStepId").asString() + "/checks", body);
    }

    private Answer check(JsonNode step, int index, Object value, Boolean passed) {
        return check("lee", step, index, UUID.randomUUID().toString(), value, passed);
    }

    private static JsonNode result(Answer answer, int index) {
        assertThat(answer.message()).isEmpty();
        return answer.data().path("steps").get(0).path("checks").get(index);
    }

    @Test
    void aStepIsFinishedOnlyWithItsRequiredChecks() {
        JsonNode step = step();
        press(step, "start", 0);
        Answer early = press(step, "finish", 5);
        assertThat(early.status()).isEqualTo(409);
        assertThat(early.message()).endsWith("압력, 외관");
        // The refused press changed nothing.
        assertThat(press(step, "pause", 0).data().path("steps").get(0).path("goodQuantity").decimalValue()).isZero();

        // Outside the limits it is recorded as such, and measuring again replaces it.
        assertThat(result(check(step, 0, 6.1, null), 0).path("passed").asBoolean()).isFalse();
        JsonNode right = result(check(step, 0, -0.5, null), 0);
        assertThat(right.path("passed").asBoolean()).isTrue();
        assertThat(right.path("value").decimalValue()).isEqualByComparingTo("-0.5");
        assertThat(right.path("checkedBy").asString()).isEqualTo("lee");
        assertThat(press(step, "finish", 5).message()).endsWith(": 외관");
        // Not right is checked all the same.
        assertThat(result(check(step, 1, null, false), 1).path("passed").asBoolean()).isFalse();
        assertThat(press(step, "finish", 5).data().path("status").asString()).isEqualTo("done");

        assertThat(check(step, 1, null, true).status()).isEqualTo(409);
        assertThat(get("park", "/api/jobs?projectId=" + project).data().get(0).path("steps").get(0).path("checks").get(1).path("passed").asBoolean()).isFalse();
    }

    @Test
    void theSameResultSentAgainCountsOnce() {
        JsonNode step = step();
        check("lee", step, 0, "one", 1, null);
        check("lee", step, 0, "two", 2, null);
        // The late copy of the first does not become the last.
        assertThat(result(check("lee", step, 0, "one", 1.0, null), 0).path("value").decimalValue()).isEqualByComparingTo("2");
        assertThat(check("lee", step, 0, "one", 3, null).status()).isEqualTo(409);
    }

    @Test
    void whatDoesNotFitIsRefused() {
        JsonNode step = step();
        assertThat(check(step, 0, null, null).status()).isEqualTo(400);
        assertThat(check(step, 0, 1, true).status()).isEqualTo(400);
        assertThat(check(step, 1, 1, true).status()).isEqualTo(400);
        assertThat(check(step, 1, null, null).status()).isEqualTo(400);
        assertThat(check("park", step, 1, "v", null, true).status()).isEqualTo(403);
        assertThat(check(null, step, 1, "v", null, true).status()).isEqualTo(401);
        assertThat(post("lee", "/api/job-steps/" + step.path("jobStepId").asString() + "/checks",
            Map.of("requestId", "x", "checkId", "none", "passed", true)).status()).isEqualTo(404);

        routing(item("P-2"));
        assertThat(save(0, LOOKS, LOOKS).status()).isEqualTo(400);
        assertThat(save(0, Map.of("checkName", "외관", "unit", "bar")).status()).isEqualTo(400);
        assertThat(save(0, Map.of("checkName", "압력", "measured", true, "lowerLimit", 2, "upperLimit", 1)).status()).isEqualTo(400);
        assertThat(save(0, Map.of("checkName", " ")).status()).isEqualTo(400);
        assertThat(save(0, LOOKS).status()).isEqualTo(200);
    }
}
