package org.myweb.flowmat.mes.handover;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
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

class HandoverIntegrationTest extends IntegrationTestSupport {
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    @Autowired
    private JdbcTemplate db;
    private String press;

    @BeforeEach
    void aPress() {
        press = post("lee", "/api/equipments", Map.of("projectId", project, "equipmentName", "Press", "equipmentType", "machine")).data()
            .path("equipmentId").asString();
    }

    private JsonNode page() {
        Answer answer = get("park", "/api/handovers?projectId=" + project);
        assertThat(answer.message()).isEmpty();
        return answer.data();
    }

    private Answer hand(String user, String requestId, String start, String note) {
        Map<String, Object> body = new HashMap<>(Map.of("projectId", project, "requestId", requestId, "start", start));
        body.put("note", note);
        return post(user, "/api/handovers", body);
    }

    private String start() {
        return page().path("shift").path("start").asString();
    }

    private static List<String> kinds(JsonNode lines) {
        return lines.findValuesAsString("kind");
    }

    private void shifts(String user, String from, String to) {
        assertThat(put("kim", "/api/projects/" + project + "/workers/" + user + "/shifts", Map.of("shifts",
            List.of(Map.of("shiftStart", from, "shiftEnd", to, "workDays", List.of(1, 2, 3, 4, 5, 6, 7))))).message()).isEmpty();
        db.update("update worker_schedule set effective_from = null where project_id = ?", project);
    }

    /** Both at once, each on a connection of its own. */
    private List<Answer> together(Callable<Answer> one, Callable<Answer> other) throws Exception {
        CyclicBarrier start = new CyclicBarrier(2);
        List<Answer> answers = new ArrayList<>();
        try (var people = Executors.newFixedThreadPool(2)) {
            for (var each : people.invokeAll(List.of(one, other).stream().<Callable<Answer>>map(press -> () -> {
                start.await();
                return press.call();
            }).toList())) {
                answers.add(each.get());
            }
        }
        return answers;
    }

    private String startedJob() {
        String item = item("P-" + UUID.randomUUID().toString().substring(0, 8));
        String revision = post("lee", "/api/routings", Map.of("projectId", project, "itemId", item)).data().path("revisions").get(0)
            .path("routingRevisionId").asString();
        put("lee", "/api/routing-revisions/" + revision, Map.of("expectedVersion", 0, "baseQuantity", 1, "steps",
            List.of(Map.of("stepName", "절단", "equipmentId", press, "runMinutes", 1))));
        post("kim", "/api/routing-revisions/" + revision + "/approve", Map.of("expectedVersion", 1));
        JsonNode steps = null;
        for (String number : List.of("waits", "runs")) {
            steps = post("lee", "/api/jobs", Map.of("projectId", project, "requestId", number, "itemId", item, "targetQuantity", 100)).data().path("steps");
        }
        String step = steps.get(0).path("jobStepId").asString();
        press(step, "start", 0);
        press(step, "report", 40);
        return step;
    }

    private void press(String step, String kind, int good) {
        assertThat(post("lee", "/api/job-steps/" + step + "/events", Map.of("requestId", UUID.randomUUID().toString(), "kind", kind, "goodQuantity", good))
            .message()).isEmpty();
    }

    @Test
    void viewersReadAndEditorsHandOverAndNobodyReachesAnotherProject() {
        String read = "/api/handovers?projectId=" + project;
        assertThat(get(null, read).status()).isEqualTo(401);
        assertThat(get("stranger", read).status()).isEqualTo(403);
        assertThat(get("park", read).status()).isEqualTo(200);
        String start = start();
        assertThat(hand(null, "a", start, null).status()).isEqualTo(401);
        assertThat(hand("park", "a", start, null).status()).isEqualTo(403);
        assertThat(hand("stranger", "a", start, null).status()).isEqualTo(403);
        String id = hand("lee", "a", start, null).data().path("handoverId").asString();

        String other = UUID.randomUUID().toString();
        flowMat.member(other, "choi", "owner");
        for (String what : List.of("/confirm", "/notes")) {
            Map<String, Object> body = Map.of("requestId", "n", "note", "x");
            assertThat(post(null, "/api/handovers/none" + what, body).status()).isEqualTo(401);
            assertThat(post("lee", "/api/handovers/none" + what, body).status()).isEqualTo(404);
            for (String who : List.of("park", "stranger", "choi")) {
                assertThat(post(who, "/api/handovers/" + id + what, body).status()).isEqualTo(403);
            }
        }
        assertThat(get("choi", "/api/handovers?projectId=" + other).data().path("handover").isNull()).isTrue();
        assertThat(page().path("handover").path("notes")).isEmpty();
        assertThat(get("park", read + "&start=2020-01-01T00:00:00Z").status()).isEqualTo(404);
    }

    @Test
    void thePageIsMadeFromWhatIsRecordedAndStaysAsItWasHandedOver() {
        String step = startedJob();
        String stop = post("lee", "/api/equipment-stops", Map.of("requestId", "s", "equipmentId", press, "note", "벨트")).data().path("stopId").asString();
        String call = post("lee", "/api/help-calls", Map.of("requestId", "c", "kind", "maintenance", "equipmentId", press)).data().path("call")
            .path("callId").asString();
        put("lee", "/api/machine-checks/" + press + "/list", Map.of("expectedVersion", 0, "items", List.of(Map.of("question", "덮개"))));
        JsonNode live = page().path("live");
        // The job that only waits is not one of them.
        assertThat(kinds(live)).containsExactly("standing", "call", "job", "check_undone");
        assertThat(live.get(0).path("detail").asString()).isEqualTo("사유 없음 · 벨트");
        assertThat(live.get(2).path("detail").asString()).isEqualTo("절단 하는 중 40/100");
        assertThat(page().path("handover").isNull()).isTrue();

        JsonNode handed = hand("lee", "h", start(), "벨트를 주문함").data();
        assertThat(handed.path("lines")).isEqualTo(live);
        assertThat(page().path("changes").path("gone")).isEmpty();

        press(step, "report", 20);
        post("lee", "/api/equipment-stops/" + stop + "/end", Map.of());
        post("kim", "/api/help-calls/" + call + "/take", Map.of());
        JsonNode list = get("park", "/api/machine-checks?projectId=" + project).data().path("machines").get(0).path("list");
        post("lee", "/api/machine-checks/" + press + "/sheets", Map.of("requestId", "k", "day", LocalDate.now(SEOUL).toString(), "listId",
            list.path("listId").asString(), "answers", List.of(Map.of("itemId", list.path("items").get(0).path("itemId").asString(), "passed", false))));
        JsonNode page = page();
        assertThat(page.path("handover").path("lines")).isEqualTo(live);
        assertThat(page.path("handover").path("note").asString()).isEqualTo("벨트를 주문함");
        JsonNode changes = page.path("changes");
        assertThat(kinds(changes.path("gone"))).containsExactly("standing", "check_undone");
        assertThat(kinds(changes.path("added"))).containsExactly("check_wrong");
        assertThat(changes.path("changed").get(0).path("now").path("goes").asString()).isEqualTo("kim");
        assertThat(changes.path("changed").get(1).path("now").path("detail").asString()).isEqualTo("절단 하는 중 60/100");

        // What was wrong in it is put right beside it.
        String id = handed.path("handoverId").asString();
        for (int twice = 0; twice < 2; twice++) {
            assertThat(post("lee", "/api/handovers/" + id + "/notes", Map.of("requestId", "n", "note", "벨트는 내일 옴")).data().path("notes")).hasSize(1);
        }
        assertThat(post("kim", "/api/handovers/" + id + "/notes", Map.of("requestId", "n", "note", "다름")).status()).isEqualTo(409);
        assertThat(post("kim", "/api/handovers/" + id + "/notes", Map.of("requestId", "m", "note", " ")).status()).isEqualTo(400);
        assertThat(page().path("handover").path("note").asString()).isEqualTo("벨트를 주문함");
        assertThat(page().path("handover").path("notes").get(0).path("addedBy").asString()).isEqualTo("lee");
    }

    @Test
    void twoAtOnceEndInOneHandoverAndOneConfirmation() throws Exception {
        String start = start();
        List<Answer> hands = together(() -> hand("lee", "l", start, "a"), () -> hand("kim", "k", start, "b"));
        assertThat(hands.stream().map(Answer::status)).containsExactlyInAnyOrder(200, 409);
        JsonNode one = hands.stream().filter(answer -> answer.status() == 200).findFirst().orElseThrow().data();
        String by = one.path("handedBy").asString();
        assertThat(hands.stream().filter(answer -> answer.status() == 409).findFirst().orElseThrow().message()).contains(by + "이(가) 이미 넘겼습니다");
        // The same press again is that handover, another by the same person is refused.
        String requestId = "lee".equals(by) ? "l" : "k";
        assertThat(hand(by, requestId, start, one.path("note").asString()).data().path("handoverId")).isEqualTo(one.path("handoverId"));
        assertThat(hand(by, "again", start, null).status()).isEqualTo(409);
        assertThat(hand(by, requestId, start, "other").status()).isEqualTo(409);

        String confirm = "/api/handovers/" + one.path("handoverId").asString() + "/confirm";
        List<Answer> reads = together(() -> post("lee", confirm, Map.of()), () -> post("kim", confirm, Map.of()));
        assertThat(reads.stream().map(Answer::status)).containsExactlyInAnyOrder(200, 409);
        String reader = reads.stream().filter(answer -> answer.status() == 200).findFirst().orElseThrow().data().path("confirmedBy").asString();
        assertThat(reads.stream().filter(answer -> answer.status() == 409).findFirst().orElseThrow().message()).contains(reader + "이(가) 먼저");
        JsonNode first = post(reader, confirm, Map.of()).data();
        assertThat(post(reader, confirm, Map.of()).data().path("confirmedAt")).isEqualTo(first.path("confirmedAt"));
        assertThat(db.queryForObject("select count(*) from handover where project_id = ?", Integer.class, project)).isEqualTo(1);
    }

    @Test
    void aFactoryWithOneForemanConfirmsItsOwnAndADayWithoutShiftsIsOne() {
        JsonNode page = page();
        assertThat(page.path("shift").path("wholeDay").asBoolean()).isTrue();
        assertThat(page.path("shift").path("day").asString()).isEqualTo(LocalDate.now(SEOUL).toString());
        assertThat(page.path("shifts")).hasSize(4);
        assertThat(page.path("open").asBoolean()).isTrue();
        // The day before yesterday is over for too long; it stays without one and blocks nothing.
        String old = page.path("shifts").get(2).path("start").asString();
        assertThat(hand("lee", "old", old, null).message()).contains("12시간");
        assertThat(get("park", "/api/handovers?projectId=" + project + "&start=" + old.replace("+", "%2B")).data().path("open").asBoolean()).isFalse();

        String id = hand("lee", "a", start(), null).data().path("handoverId").asString();
        assertThat(post("lee", "/api/handovers/" + id + "/confirm", Map.of()).data().path("confirmedBy").asString()).isEqualTo("lee");
        assertThat(page().path("shift").path("state").asString()).isEqualTo("confirmed");
    }

    @Test
    void aNightShiftCrossesMidnightAndKeepsItsHoursWhenTheShiftsChangeLater() {
        shifts("lee", "23:00", "11:00");
        JsonNode shift = page().path("shift");
        OffsetDateTime start = OffsetDateTime.parse(shift.path("start").asString());
        OffsetDateTime end = OffsetDateTime.parse(shift.path("end").asString());
        assertThat(shift.path("wholeDay").asBoolean()).isFalse();
        assertThat(start.atZoneSameInstant(SEOUL).getHour()).isEqualTo(23);
        assertThat(end.atZoneSameInstant(SEOUL).toLocalDate()).isEqualTo(start.atZoneSameInstant(SEOUL).toLocalDate().plusDays(1));
        assertThat(shift.path("day").asString()).isEqualTo(start.atZoneSameInstant(SEOUL).toLocalDate().toString());
        assertThat(hand("lee", "n", shift.path("start").asString(), null).message()).isEmpty();

        // Half an hour later from now on: the one handed over is no second shift.
        db.update("update worker_shift set shift_start = '23:30', shift_end = '11:30' where project_id = ?", project);
        JsonNode page = page();
        assertThat(page.path("handover").path("handedBy").asString()).isEqualTo("lee");
        assertThat(OffsetDateTime.parse(page.path("shift").path("start").asString())).isEqualTo(start);
        assertThat(page.path("shifts").findValuesAsString("day")).doesNotHaveDuplicates();
        assertThat(hand("kim", "m", start.plusMinutes(30).toString(), null).status()).isEqualTo(409);
    }
}
