package org.myweb.flowmat.mes.job;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;
import org.myweb.flowmat.mes.support.IntegrationTestSupport;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;

class JobIntegrationTest extends IntegrationTestSupport {
    private static final LocalDate TODAY = LocalDate.now(ZoneId.of("Asia/Seoul"));

    @Autowired
    private JdbcTemplate db;

    /** An item whose approved routing has two steps; the first takes 10 minutes of setup and 30 of work for 100. */
    private String product(String code) {
        String item = item(code);
        String revision = post("lee", "/api/routings", Map.of("projectId", project, "itemId", item)).data().path("revisions").get(0)
            .path("routingRevisionId").asString();
        Map<String, Object> cut = Map.of("stepName", "절단", "workCenter", "1라인", "setupMinutes", 10, "runMinutes", 30);
        Map<String, Object> join = Map.of("stepName", "조립", "workCenter", "2라인", "runMinutes", 60);
        put("lee", "/api/routing-revisions/" + revision, Map.of("expectedVersion", 0, "baseQuantity", 100, "steps", List.of(cut, join)));
        assertThat(post("kim", "/api/routing-revisions/" + revision + "/approve", Map.of("expectedVersion", 1)).status()).isEqualTo(200);
        return item;
    }

    private Answer make(String item, String requestId, Object quantity, LocalDate day) {
        return post("lee", "/api/jobs", Map.of("projectId", project, "requestId", requestId, "itemId", item, "targetQuantity", quantity,
            "workDate", day.toString()));
    }

    private JsonNode job(String item, LocalDate day) {
        Answer made = make(item, UUID.randomUUID().toString(), 250, day);
        assertThat(made.message()).isEmpty();
        return made.data();
    }

    private static String step(JsonNode job, int index) {
        return job.path("steps").get(index).path("jobStepId").asString();
    }

    private Answer press(String step, String kind, Object good, Object defect) {
        return press(step, UUID.randomUUID().toString(), kind, good, defect);
    }

    private Answer press(String step, String requestId, String kind, Object good, Object defect) {
        Map<String, Object> body = new HashMap<>(Map.of("requestId", requestId, "kind", kind));
        body.put("goodQuantity", good);
        body.put("defectQuantity", defect);
        return post("lee", "/api/job-steps/" + step + "/events", body);
    }

    private JsonNode board(String upTo) {
        return get("park", "/api/jobs?projectId=" + project + (upTo == null ? "" : "&upTo=" + upTo)).data();
    }

    @Test
    void aJobIsWorkedFromStartToFinish() {
        JsonNode job = job(product("P-1"), TODAY);
        assertThat(job.path("jobNo").asInt()).isEqualTo(1);
        assertThat(job.path("steps").get(0).path("standardMinutes").decimalValue()).isEqualByComparingTo("85");
        String cut = step(job, 0);
        assertThat(press(cut, "start", null, null).data().path("steps").get(0).path("status").asString()).isEqualTo("running");
        db.update("update job_step set running_since = running_since - interval '90 seconds' where job_step_id = ?", cut);
        assertThat(press(cut, "report", 100, 2.5).data().path("steps").get(0).path("workedSeconds").asInt()).isBetween(90, 100);
        assertThat(press(cut, "pause", null, null).data().path("steps").get(0).path("status").asString()).isEqualTo("paused");
        assertThat(press(cut, "start", null, null).status()).isEqualTo(200);
        JsonNode finished = press(cut, "finish", 150, 0).data();
        assertThat(finished.path("status").asString()).isEqualTo("open");
        assertThat(finished.path("steps").get(0).path("goodQuantity").decimalValue()).isEqualByComparingTo("250");
        assertThat(finished.path("steps").get(0).path("defectQuantity").decimalValue()).isEqualByComparingTo("2.5");
        assertThat(finished.path("steps").get(0).path("workedSeconds").asInt()).isBetween(90, 100);
        assertThat(finished.path("steps").get(0).path("lastUserId").asString()).isEqualTo("lee");

        press(step(job, 1), "start", null, null);
        assertThat(press(step(job, 1), "finish", 250, 0).data().path("status").asString()).isEqualTo("done");
        assertThat(board(null)).hasSize(1);
        assertThat(press(cut, "reopen", null, null).data().path("status").asString()).isEqualTo("open");
    }

    @Test
    void aPressSentAgainCountsOnce() {
        String step = step(job(product("P-1"), TODAY), 0);
        press(step, "start", null, null);
        assertThat(press(step, "r1", "report", 10, 1).status()).isEqualTo(200);
        assertThat(press(step, "r1", "report", 10, 1).data().path("steps").get(0).path("goodQuantity").asInt()).isEqualTo(10);
        assertThat(press(step, "r1", "report", 11, 1).status()).isEqualTo(409);
        assertThat(press(step, "r1", "finish", 10, 1).status()).isEqualTo(409);
        assertThat(db.queryForObject("select count(*) from job_step_event where job_step_id = ?", Integer.class, step)).isEqualTo(2);
    }

    @Test
    void aButtonThatDoesNotFitIsRefused() {
        String step = step(job(product("P-1"), TODAY), 0);
        assertThat(press(step, "pause", null, null).message()).contains("아직 시작하지");
        assertThat(press(step, "finish", 1, 0).status()).isEqualTo(409);
        press(step, "start", null, null);
        assertThat(press(step, "start", null, null).message()).contains("이미 하고 있는");
        assertThat(press(step, "start", 1, 0).message()).contains("수량을 받지");
        assertThat(press(step, "report", 0, 0).message()).contains("수량을 넣으세요");
        assertThat(press(step, "finish", null, null).message()).contains("만든 수량");
        assertThat(press(step, "report", -1, 0).status()).isEqualTo(400);
        assertThat(press(step, "dance", null, null).status()).isEqualTo(400);
        press(step, "finish", 5, 0);
        assertThat(press(step, "start", null, null).message()).contains("이미 끝난");
        assertThat(press("nowhere", "start", null, null).status()).isEqualTo(404);
    }

    @Test
    void aWrongQuantityIsCorrectedButNotBelowZero() {
        String step = step(job(product("P-1"), TODAY), 0);
        press(step, "start", null, null);
        press(step, "finish", 100, 3);
        assertThat(press(step, "correct", -10, 1).data().path("steps").get(0).path("goodQuantity").asInt()).isEqualTo(90);
        assertThat(press(step, "correct", -91, 0).message()).contains("많이 뺄 수");
    }

    @Test
    void theBoardShowsLateAndTodayAndMoreWhenAsked() {
        String item = product("P-1");
        job(item, TODAY.minusDays(1));
        job(item, TODAY);
        job(item, TODAY.plusDays(3));
        JsonNode board = board(null);
        assertThat(board).hasSize(2);
        assertThat(board.get(0).path("late").asBoolean()).isTrue();
        assertThat(board.get(1).path("late").asBoolean()).isFalse();
        assertThat(board(TODAY.plusDays(7).toString())).hasSize(3);
    }

    @Test
    void aJobKeepsItsRevision() {
        String item = product("P-1");
        JsonNode job = job(item, TODAY);
        post("kim", "/api/routing-revisions/" + job.path("routingRevisionId").asString() + "/retire",
            Map.of("expectedVersion", 2, "reason", "바꿈"));
        assertThat(press(step(job, 0), "start", null, null).status()).isEqualTo(200);
        assertThat(make(item, "later", 1, TODAY).message()).contains("승인된 공정 순서가 없습니다");
    }

    @Test
    void cancellingNeedsAReasonAndNobodyWorking() {
        JsonNode job = job(product("P-1"), TODAY);
        String path = "/api/jobs/" + job.path("jobId").asString() + "/cancel";
        press(step(job, 0), "start", null, null);
        assertThat(post("lee", path, Map.of("reason", "주문 취소")).message()).contains("먼저 멈추세요");
        press(step(job, 0), "pause", null, null);
        assertThat(post("lee", path, Map.of()).status()).isEqualTo(400);
        assertThat(post("park", path, Map.of("reason", "주문 취소")).status()).isEqualTo(403);
        assertThat(post("lee", path, Map.of("reason", "주문 취소")).data().path("status").asString()).isEqualTo("cancelled");
        assertThat(press(step(job, 0), "start", null, null).message()).contains("취소한 작업");
        assertThat(post("lee", path, Map.of("reason", "주문 취소")).status()).isEqualTo(409);
        assertThat(board(null)).isEmpty();
    }

    @Test
    void sentManyTimesAtOnceAJobIsMadeOnceAndAPressCountsOnce() throws Exception {
        String item = product("P-1");
        assertThat(together(() -> make(item, "same", 5, TODAY).data().path("jobNo").asInt())).containsOnly(1);
        assertThat(make(item, "same", 6, TODAY).status()).isEqualTo(409);
        String step = step(board(null).get(0), 0);
        assertThat(together(() -> press(step, "start", null, null).status())).containsOnlyOnce(200).containsOnly(200, 409);
        assertThat(together(() -> press(step, "one", "report", 5, 0).status())).containsOnly(200);
        assertThat(board(null).get(0).path("steps").get(0).path("goodQuantity").asInt()).isEqualTo(5);
        assertThat(together(() -> make(item, UUID.randomUUID().toString(), 1, TODAY).data().path("jobNo").asInt()))
            .containsExactlyInAnyOrder(2, 3, 4, 5, 6, 7);
    }

    private static List<Integer> together(Callable<Integer> call) throws Exception {
        try (ExecutorService pool = Executors.newFixedThreadPool(6)) {
            List<Integer> answers = new ArrayList<>();
            for (var one : pool.invokeAll(Collections.nCopies(6, call))) {
                answers.add(one.get());
            }
            return answers;
        }
    }
}
