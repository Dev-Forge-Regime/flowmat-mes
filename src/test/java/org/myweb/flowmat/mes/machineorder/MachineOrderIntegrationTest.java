package org.myweb.flowmat.mes.machineorder;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.myweb.flowmat.mes.support.IntegrationTestSupport;
import tools.jackson.databind.JsonNode;

class MachineOrderIntegrationTest extends IntegrationTestSupport {
    private static final LocalDate TODAY = LocalDate.now(ZoneId.of("Asia/Seoul"));
    private String press;
    private String item;
    private String a;
    private String b;
    private String c;

    @BeforeEach
    void threeJobsOnAPress() {
        press = machine("Press");
        item = routed(press);
        a = job(item, TODAY);
        b = job(item, TODAY);
        c = job(item, TODAY);
    }

    private String machine(String name) {
        return post("lee", "/api/equipments", Map.of("projectId", project, "equipmentName", name, "equipmentType", "machine")).data()
            .path("equipmentId").asString();
    }

    /** An item made in one step on the machine, or on none. */
    private String routed(String machine) {
        String made = item("P-" + UUID.randomUUID().toString().substring(0, 8));
        String revision = post("lee", "/api/routings", Map.of("projectId", project, "itemId", made)).data().path("revisions").get(0)
            .path("routingRevisionId").asString();
        Map<String, Object> cut = new HashMap<>(Map.of("stepName", "절단", "workCenter", "1라인", "runMinutes", 1));
        cut.put("equipmentId", machine);
        put("lee", "/api/routing-revisions/" + revision, Map.of("expectedVersion", 0, "baseQuantity", 1, "steps", List.of(cut)));
        post("kim", "/api/routing-revisions/" + revision + "/approve", Map.of("expectedVersion", 1));
        return made;
    }

    /** The job's only step. */
    private String job(String itemId, LocalDate day) {
        Answer made = post("lee", "/api/jobs", Map.of("projectId", project, "requestId", UUID.randomUUID().toString(), "itemId", itemId, "targetQuantity", 1,
            "workDate", day.toString()));
        assertThat(made.message()).isEmpty();
        return made.data().path("steps").get(0).path("jobStepId").asString();
    }

    private Answer save(String user, int version, String... steps) {
        return put(user, "/api/machine-orders/" + press, Map.of("expectedVersion", version, "jobStepIds", List.of(steps)));
    }

    private void press(String step, String kind) {
        assertThat(post("lee", "/api/job-steps/" + step + "/events", Map.of("requestId", UUID.randomUUID().toString(), "kind", kind,
            "goodQuantity", "finish".equals(kind) ? 1 : 0)).message()).isEmpty();
    }

    private JsonNode order() {
        return get("park", "/api/machine-orders?projectId=" + project).data().get(0);
    }

    private static List<String> steps(JsonNode order) {
        return order.path("steps").findValuesAsString("jobStepId");
    }

    @Test
    void viewersReadAndEditorsOrderAndStrangersSeeNothing() {
        String read = "/api/machine-orders?projectId=" + project;
        assertThat(get(null, read).status()).isEqualTo(401);
        assertThat(get("stranger", read).status()).isEqualTo(403);
        assertThat(get("park", read).status()).isEqualTo(200);
        assertThat(put(null, "/api/machine-orders/none", Map.of()).status()).isEqualTo(401);
        assertThat(put("lee", "/api/machine-orders/none", Map.of()).status()).isEqualTo(404);
        assertThat(save("park", 0, b).status()).isEqualTo(403);
        assertThat(save("stranger", 0, b).status()).isEqualTo(403);
        assertThat(save("lee", 0, b).status()).isEqualTo(200);
        flowMat.member("else", "park", "viewer");
        assertThat(get("park", "/api/machine-orders?projectId=else").data()).isEmpty();
    }

    @Test
    void jobsWithoutAPlaceFollowAndNoneIsLost() {
        assertThat(steps(order())).containsExactly(a, b, c);
        assertThat(order().path("version").asInt()).isZero();
        JsonNode saved = save("lee", 0, c, a).data();
        assertThat(steps(saved)).containsExactly(c, a, b);
        assertThat(saved.path("steps").findValuesAsString("ordered")).containsExactly("true", "true", "false");
        assertThat(saved.path("changedBy").asString()).isEqualTo("lee");

        // A late job by its day, one for tomorrow not yet, and one on no machine nowhere.
        String late = job(item, TODAY);
        job(item, TODAY.plusDays(1));
        job(routed(null), TODAY);
        assertThat(steps(order())).containsExactly(c, a, b, late);
        // What was made from a list without the late one keeps it, behind.
        assertThat(steps(save("lee", 1, b, c, a).data())).containsExactly(b, c, a, late);

        // Done and cancelled ones leave, and an order that still names one is no mistake.
        press(c, "start");
        press(c, "finish");
        assertThat(steps(order())).containsExactly(b, a, late);
        assertThat(steps(save("lee", 2, late, c, b, a).data())).containsExactly(late, b, a);

        assertThat(save("lee", 3, a, a).status()).isEqualTo(400);
        assertThat(save("lee", 3, a, "none").status()).isEqualTo(400);
        String other = job(routed(machine("Saw")), TODAY);
        assertThat(save("lee", 3, a, other).status()).isEqualTo(400);
    }

    @Test
    void twoPeopleAtOnceNeverUndoEachOther() throws Exception {
        try (var people = Executors.newFixedThreadPool(6)) {
            List<List<String>> orders = List.of(List.of(c, b, a), List.of(c, a, b), List.of(b, a, c), List.of(b, c, a), List.of(a, c, b), List.of(a, b, c));
            List<Callable<Integer>> saves = orders.stream().<Callable<Integer>>map(one -> () -> save("lee", 0, one.toArray(String[]::new)).status()).toList();
            List<Integer> answers = new ArrayList<>();
            for (var one : people.invokeAll(saves)) {
                answers.add(one.get());
            }
            assertThat(answers).containsOnlyOnce(200).containsOnly(200, 409);
        }
        JsonNode now = order();
        assertThat(now.path("version").asInt()).isEqualTo(1);
        assertThat(steps(now)).containsExactlyInAnyOrder(a, b, c);
        String[] same = steps(now).toArray(String[]::new);
        assertThat(save("kim", 0, same[2], same[1], same[0]).message()).contains("먼저 순서를 바꿨습니다");
        // The order as it is, sent again after a lost answer, is no change.
        assertThat(save("lee", 0, same).data().path("version").asInt()).isEqualTo(1);
    }

    @Test
    void anotherJobMayBeTakenAndItShows() {
        save("lee", 0, a, b, c);
        press(b, "start");
        JsonNode now = order();
        assertThat(steps(now)).containsExactly(a, b, c);
        assertThat(now.path("steps").findValuesAsString("skips")).containsExactly("false", "true", "false");
        // Once the one before it has begun nothing is skipped any more.
        press(a, "start");
        assertThat(order().path("steps").findValuesAsString("skips")).containsExactly("false", "false", "false");
    }

    @Test
    void withoutAnOrderNothingIsSkipped() {
        press(c, "start");
        assertThat(order().path("steps").findValuesAsString("skips")).containsOnly("false");
    }
}
