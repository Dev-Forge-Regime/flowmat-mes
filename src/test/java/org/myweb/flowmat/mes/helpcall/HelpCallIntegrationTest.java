package org.myweb.flowmat.mes.helpcall;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.myweb.flowmat.mes.support.IntegrationTestSupport;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;

class HelpCallIntegrationTest extends IntegrationTestSupport {
    @Autowired
    private JdbcTemplate db;
    private String press;

    @BeforeEach
    void aPress() {
        press = machine("lee", project, "Press");
    }

    private String machine(String user, String projectId, String name) {
        return post(user, "/api/equipments", Map.of("projectId", projectId, "equipmentName", name, "equipmentType", "machine")).data()
            .path("equipmentId").asString();
    }

    private Answer call(String user, String requestId, String kind, String machine) {
        return post(user, "/api/help-calls", Map.of("requestId", requestId, "kind", kind, "equipmentId", machine));
    }

    private String called(String kind) {
        return call("lee", UUID.randomUUID().toString(), kind, press).data().path("call").path("callId").asString();
    }

    private Answer on(String user, String callId, String what, Map<String, Object> body) {
        return post(user, "/api/help-calls/" + callId + "/" + what, body);
    }

    private JsonNode calls() {
        return get("park", "/api/help-calls?projectId=" + project).data();
    }

    /** A step of a job on the machine, or at work center 1라인 without one. */
    private String step(String machine) {
        String item = item("P-" + UUID.randomUUID().toString().substring(0, 8));
        String revision = post("lee", "/api/routings", Map.of("projectId", project, "itemId", item)).data().path("revisions").get(0)
            .path("routingRevisionId").asString();
        Map<String, Object> cut = new HashMap<>(Map.of("stepName", "절단", "workCenter", "1라인", "runMinutes", 1));
        cut.put("equipmentId", machine);
        put("lee", "/api/routing-revisions/" + revision, Map.of("expectedVersion", 0, "baseQuantity", 1, "steps", List.of(cut)));
        post("kim", "/api/routing-revisions/" + revision + "/approve", Map.of("expectedVersion", 1));
        return post("lee", "/api/jobs", Map.of("projectId", project, "requestId", item, "itemId", item, "targetQuantity", 1)).data()
            .path("steps").get(0).path("jobStepId").asString();
    }

    /** Both at once, each on a connection of its own. */
    private List<Answer> together(List<Callable<Answer>> presses) throws Exception {
        CyclicBarrier start = new CyclicBarrier(presses.size());
        List<Answer> answers = new ArrayList<>();
        try (var people = Executors.newFixedThreadPool(presses.size())) {
            for (var one : people.invokeAll(presses.stream().<Callable<Answer>>map(press -> () -> {
                start.await();
                return press.call();
            }).toList())) {
                answers.add(one.get());
            }
        }
        return answers;
    }

    @Test
    void viewersReadAndEditorsCallAndNobodyReachesAnotherProject() {
        String read = "/api/help-calls?projectId=" + project;
        assertThat(get(null, read).status()).isEqualTo(401);
        assertThat(get("stranger", read).status()).isEqualTo(403);
        assertThat(get("park", read).status()).isEqualTo(200);
        assertThat(call(null, "a", "material", "none").status()).isEqualTo(401);
        assertThat(call("lee", "a", "material", "none").status()).isEqualTo(404);
        assertThat(call("park", "a", "material", press).status()).isEqualTo(403);
        assertThat(call("stranger", "a", "material", press).status()).isEqualTo(403);

        String callId = called("material");
        for (String what : List.of("take", "close", "withdraw")) {
            assertThat(on(null, "none", what, Map.of("done", "x")).status()).isEqualTo(401);
            assertThat(on("lee", "none", what, Map.of("done", "x")).status()).isEqualTo(404);
            assertThat(on("park", callId, what, Map.of("done", "x")).status()).isEqualTo(403);
            assertThat(on("stranger", callId, what, Map.of("done", "x")).status()).isEqualTo(403);
        }
        assertThat(calls().path("open").get(0).path("state").asString()).isEqualTo("waiting");

        // A machine, a step and a call of a project they are not in.
        String other = UUID.randomUUID().toString();
        flowMat.member(other, "choi", "owner");
        String saw = machine("choi", other, "Saw");
        String theirs = call("choi", "b", "quality", saw).data().path("call").path("callId").asString();
        assertThat(call("lee", "c", "material", saw).status()).isEqualTo(403);
        assertThat(on("lee", theirs, "take", Map.of()).status()).isEqualTo(403);
        assertThat(post("choi", "/api/help-calls", Map.of("requestId", "d", "kind", "quality", "jobStepId", step(press))).status()).isEqualTo(403);
        assertThat(calls().path("open")).hasSize(1);
    }

    @Test
    void theSameThingAtOneMachineIsOneCallAlsoFromTwoPeopleAtOnce() throws Exception {
        List<Answer> answers = together(List.of(() -> call("lee", "l", "material", press), () -> call("kim", "k", "material", press)));
        assertThat(answers).allSatisfy(one -> assertThat(one.status()).isEqualTo(200));
        assertThat(answers.stream().map(one -> one.data().path("made").asBoolean())).containsExactlyInAnyOrder(true, false);
        assertThat(answers.get(0).data().path("call").path("callId")).isEqualTo(answers.get(1).data().path("call").path("callId"));
        // A press sent twice at once as well, and another thing or machine is another call.
        together(List.of(() -> call("lee", "q", "quality", press), () -> call("lee", "q", "quality", press)));
        assertThat(calls().path("open")).hasSize(2);
        assertThat(call("lee", "q", "maintenance", press).status()).isEqualTo(409);
        assertThat(call("lee", "s", "material", machine("lee", project, "Saw")).data().path("made").asBoolean()).isTrue();
        assertThat(calls().path("open")).hasSize(3);

        // Sent again when it is long over, it is still that call and no new one.
        String quality = call("lee", "q", "quality", press).data().path("call").path("callId").asString();
        on("kim", quality, "close", Map.of("done", "봄"));
        assertThat(call("lee", "q", "quality", press).data().path("call").path("state").asString()).isEqualTo("closed");
        assertThat(call("lee", "q2", "quality", press).data().path("made").asBoolean()).isTrue();
    }

    @Test
    void oneTakesItAndOneClosesItAndTheOtherIsToldWho() throws Exception {
        String callId = called("maintenance");
        List<Answer> takes = together(List.of(() -> on("lee", callId, "take", Map.of()), () -> on("kim", callId, "take", Map.of())));
        assertThat(takes.stream().map(Answer::status)).containsExactlyInAnyOrder(200, 409);
        String winner = calls().path("open").get(0).path("takenBy").asString();
        assertThat(takes.stream().filter(one -> one.status() == 409).findFirst().orElseThrow().message()).contains(winner + "이(가) 먼저 가고");
        assertThat(on(winner, callId, "take", Map.of()).status()).isEqualTo(200);

        assertThat(on("lee", callId, "close", Map.of("done", " ")).status()).isEqualTo(400);
        List<Answer> closes = together(List.of(() -> on("lee", callId, "close", Map.of("done", "벨트 바꿈")),
            () -> on("kim", callId, "close", Map.of("done", "벨트 조임"))));
        assertThat(closes.stream().map(Answer::status)).containsExactlyInAnyOrder(200, 409);
        JsonNode closed = closes.stream().filter(one -> one.status() == 200).findFirst().orElseThrow().data();
        assertThat(closes.stream().filter(one -> one.status() == 409).findFirst().orElseThrow().message())
            .contains(closed.path("closedBy").asString()).contains(closed.path("done").asString());
        // The same once more after a lost answer changes nothing.
        assertThat(on(closed.path("closedBy").asString(), callId, "close", Map.of("done", closed.path("done").asString())).status()).isEqualTo(200);
        assertThat(on("lee", callId, "withdraw", Map.of()).status()).isEqualTo(409);
        assertThat(calls().path("open")).isEmpty();
    }

    @Test
    void onlyTheCallerWithdrawsAndNothingElseIsTouched() {
        String step = step(press);
        post("lee", "/api/job-steps/" + step + "/events", Map.of("requestId", "go", "kind", "start"));
        JsonNode call = post("lee", "/api/help-calls", Map.of("requestId", "a", "kind", "material", "jobStepId", step, "note", "볼트 떨어짐")).data().path("call");
        assertThat(call.path("place").asString()).isEqualTo("Press");
        assertThat(call.path("stepName").asString()).isEqualTo("절단");
        // From the job or from its machine it is the same call.
        assertThat(call("kim", "b", "material", press).data().path("made").asBoolean()).isFalse();
        String callId = call.path("callId").asString();
        assertThat(on("kim", callId, "withdraw", Map.of()).status()).isEqualTo(403);
        assertThat(on("kim", callId, "take", Map.of()).status()).isEqualTo(200);
        assertThat(on("lee", callId, "withdraw", Map.of()).status()).isEqualTo(200);
        assertThat(on("lee", callId, "withdraw", Map.of()).status()).isEqualTo(200);
        assertThat(on("kim", callId, "close", Map.of("done", "x")).message()).contains("취소했습니다");
        // Withdrawn ones are in no count; the job ran on and the machine has no stop.
        assertThat(calls().path("open")).isEmpty();
        assertThat(calls().path("week")).isEmpty();
        assertThat(get("park", "/api/jobs?projectId=" + project).data().get(0).path("steps").get(0).path("status").asString()).isEqualTo("running");
        assertThat(get("park", "/api/equipment-stops?projectId=" + project).data().path("stops")).isEmpty();

        // A step without a machine calls from its work center.
        assertThat(post("lee", "/api/help-calls", Map.of("requestId", "w", "kind", "quality", "jobStepId", step(null))).data().path("call")
            .path("place").asString()).isEqualTo("1라인");
        assertThat(post("lee", "/api/help-calls", Map.of("requestId", "x", "kind", "quality")).status()).isEqualTo(400);
        assertThat(call("lee", "y", "coffee", press).status()).isEqualTo(400);
    }

    @Test
    void openCallsOutliveTheirDayAndTheLongestWaitComesFirst() {
        called("quality");
        String old = called("material");
        db.update("update help_call set called_at = now() - interval '9 days' where call_id = ?", old);
        JsonNode now = calls();
        assertThat(now.path("open").get(0).path("callId").asString()).isEqualTo(old);
        assertThat(now.path("open").get(0).path("day").asString()).isLessThan(now.path("today").asString());
        assertThat(now.path("open").get(1).path("day").asString()).isEqualTo(now.path("today").asString());
        // It was not made this week.
        assertThat(now.path("week")).hasSize(1);
    }

    @Test
    void theWeekIsCountedByKindAndPlaceAndAFewAnswersMakeNoAverage() {
        for (int i = 0; i < 5; i++) {
            if (i == 4) {
                JsonNode few = calls().path("week").get(0);
                assertThat(few.path("calls").asInt()).isEqualTo(4);
                assertThat(few.path("averageMinutes").isNull()).isTrue();
            }
            String callId = called("material");
            on(i % 2 == 0 ? "kim" : "lee", callId, i == 0 ? "close" : "take", Map.of("done", "줌"));
            on("kim", callId, "close", Map.of("done", "줌"));
            // Answered after 10 minutes, whether someone said so before or only closed it.
            db.update("update help_call set taken_at = case when taken_at is null then null else called_at + interval '10 minutes' end,"
                + " closed_at = called_at + interval '10 minutes' where call_id = ?", callId);
        }
        called("material");
        JsonNode week = calls().path("week");
        assertThat(week).hasSize(1);
        assertThat(week.get(0).path("calls").asInt()).isEqualTo(6);
        assertThat(week.get(0).path("answered").asInt()).isEqualTo(5);
        assertThat(week.get(0).path("averageMinutes").asInt()).isEqualTo(10);
        // Nobody is named.
        assertThat(week.toString()).doesNotContain("kim").doesNotContain("lee");
    }
}
