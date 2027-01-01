package org.myweb.flowmat.mes.routing;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.myweb.flowmat.mes.support.IntegrationTestSupport;
import tools.jackson.databind.JsonNode;

class RoutingIntegrationTest extends IntegrationTestSupport {

    private static Map<String, Object> step(String name, Object run, Object... materials) {
        Map<String, Object> step = new HashMap<>();
        step.put("stepName", name);
        step.put("workCenter", "1라인");
        step.put("setupMinutes", 10);
        step.put("runMinutes", run);
        step.put("materials", List.of(materials));
        return step;
    }

    private static Map<String, Object> material(String itemId, Object quantity) {
        return Map.of("itemId", itemId, "quantity", quantity);
    }

    private static Map<String, Object> content(long version, String from, String to, Object... steps) {
        Map<String, Object> body = new HashMap<>();
        body.put("expectedVersion", version);
        body.put("baseQuantity", 100);
        body.put("effectiveFrom", from);
        body.put("effectiveTo", to);
        body.put("steps", List.of(steps));
        return body;
    }

    private JsonNode routing(String itemId) {
        Answer created = post("lee", "/api/routings", Map.of("projectId", project, "itemId", itemId));
        assertThat(created.message()).isEmpty();
        return created.data();
    }

    private static String newest(JsonNode routing) {
        return routing.path("revisions").get(0).path("routingRevisionId").asString();
    }

    private Answer save(String revision, Map<String, Object> body) {
        return put("lee", "/api/routing-revisions/" + revision, body);
    }

    private Answer approve(String revision, long version, boolean endEarlier) {
        return post("kim", "/api/routing-revisions/" + revision + "/approve", Map.of("expectedVersion", version, "endEarlier", endEarlier));
    }

    private Answer effective(String itemId, String on) {
        return get("park", "/api/routings/effective?projectId=" + project + "&itemId=" + itemId + (on == null ? "" : "&on=" + on));
    }

    /** An approved first revision for the period. */
    private String approved(JsonNode routing, String from, String to) {
        String revision = newest(routing);
        assertThat(save(revision, content(0, from, to, step("조립", 30))).message()).isEmpty();
        assertThat(approve(revision, 1, false).message()).isEmpty();
        return revision;
    }

    private String nextDraft(JsonNode routing, String copyFrom) {
        Answer draft = post("lee", "/api/routings/" + routing.path("routingId").asString() + "/revisions",
            copyFrom == null ? null : Map.of("copyFromRevisionId", copyFrom));
        assertThat(draft.message()).isEmpty();
        return draft.data().path("routingRevisionId").asString();
    }

    @Test
    void aDraftIsWrittenApprovedAndFoundByItem() {
        String product = item("P-1");
        String bolt = item("M-1");
        JsonNode routing = routing(product);
        String revision = newest(routing);
        Answer saved = save(revision, content(0, null, null, step("절단", 12.5), step("조립", 30, material(bolt, 200.25))));
        assertThat(saved.data().path("steps")).hasSize(2);
        assertThat(saved.data().path("steps").get(1).path("stepNo").asInt()).isEqualTo(2);
        assertThat(saved.data().path("steps").get(1).path("materials").get(0).path("quantity").decimalValue()).isEqualByComparingTo("200.25");
        assertThat(effective(product, null).status()).isEqualTo(404);

        assertThat(approve(revision, 1, false).data().path("status").asString()).isEqualTo("approved");
        assertThat(effective(product, null).data().path("routingRevisionId").asString()).isEqualTo(revision);
        assertThat(get("park", "/api/routings?projectId=" + project).data().get(0).path("currentRevisionId").asString()).isEqualTo(revision);
        assertThat(post("lee", "/api/routings", Map.of("projectId", project, "itemId", product)).status()).isEqualTo(409);
    }

    @Test
    void anApprovedRevisionDoesNotChange() {
        String product = item("P-1");
        String revision = approved(routing(product), null, null);
        assertThat(save(revision, content(2, null, null, step("바꿈", 1))).message()).contains("초안이 아니라서");
        assertThat(delete("lee", "/api/routing-revisions/" + revision + "?expectedVersion=2").status()).isEqualTo(409);
        assertThat(approve(revision, 2, false).status()).isEqualTo(409);
        assertThat(get("park", "/api/routing-revisions/" + revision).data().path("steps").get(0).path("stepName").asString()).isEqualTo("조립");
    }

    @Test
    void onlyTheOwnerApprovesAndRetires() {
        JsonNode routing = routing(item("P-1"));
        String revision = newest(routing);
        save(revision, content(0, null, null, step("조립", 30)));
        Map<String, Object> body = Map.of("expectedVersion", 1, "endEarlier", false);
        assertThat(post("lee", "/api/routing-revisions/" + revision + "/approve", body).status()).isEqualTo(403);
        assertThat(post("park", "/api/routings/" + routing.path("routingId").asString() + "/revisions", null).status()).isEqualTo(403);
        assertThat(get("stranger", "/api/routing-revisions/" + revision).status()).isEqualTo(403);
        approve(revision, 1, false);
        Map<String, Object> retire = Map.of("expectedVersion", 2, "reason", "설비를 바꿈");
        assertThat(post("lee", "/api/routing-revisions/" + revision + "/retire", retire).status()).isEqualTo(403);
        assertThat(post("kim", "/api/routing-revisions/" + revision + "/retire", Map.of("expectedVersion", 2)).status()).isEqualTo(400);
        assertThat(post("kim", "/api/routing-revisions/" + revision + "/retire", retire).data().path("status").asString()).isEqualTo("retired");
        assertThat(effective(routing.path("itemId").asString(), null).status()).isEqualTo(404);
    }

    @Test
    void approvalNamesEveryProblem() {
        String product = item("P-1");
        String bolt = item("M-1");
        String revision = newest(routing(product));
        assertThat(approve(revision, 0, false).message()).contains("단계를 하나 이상");
        Map<String, Object> bare = step("조립", 0, material(bolt, 1));
        bare.put("workCenter", null);
        bare.put("setupMinutes", 0);
        save(revision, content(0, null, null, bare));
        put("lee", "/api/items/" + bolt, Map.of("itemCode", "M-1", "itemName", "볼트", "unitCode", "EA", "active", false,
            "expectedVersion", 0));
        assertThat(approve(revision, 1, false).message()).contains("M-1", "작업장이나 설비", "표준 시간");
    }

    @Test
    void aStepNamesEquipmentOfThisProjectThatIsInUse() {
        String product = item("P-1");
        String press = post("lee", "/api/equipments", Map.of("projectId", project, "equipmentName", "프레스", "equipmentType", "machine"))
            .data().path("equipmentId").asString();
        String revision = newest(routing(product));
        Map<String, Object> step = step("누름", 5);
        step.put("workCenter", null);
        step.put("equipmentId", press);
        assertThat(save(revision, content(0, null, null, step)).data().path("steps").get(0).path("equipmentName").asString()).isEqualTo("프레스");
        put("lee", "/api/equipments/" + press, Map.of("equipmentStatus", "inactive"));
        assertThat(approve(revision, 1, false).message()).contains("설비 프레스");
        put("lee", "/api/equipments/" + press, Map.of("equipmentStatus", "active"));
        assertThat(approve(revision, 1, false).status()).isEqualTo(200);

        step.put("equipmentId", "nowhere");
        openAnotherProject();
        String other = newest(routing(item("P-1")));
        assertThat(save(other, content(0, null, null, step)).message()).contains("설비를 찾을 수 없습니다");
        step.put("equipmentId", press);
        assertThat(save(other, content(0, null, null, step)).status()).isEqualTo(400);
    }

    @Test
    void approvedPeriodsNeverOverlap() {
        String product = item("P-1");
        JsonNode routing = routing(product);
        String first = approved(routing, null, null);
        String second = nextDraft(routing, first);
        assertThat(get("park", "/api/routing-revisions/" + second).data().path("steps").get(0).path("stepName").asString()).isEqualTo("조립");
        assertThat(approve(second, 0, false).message()).contains("1판", "겹칩니다");
        assertThat(approve(second, 0, true).message()).contains("시작하는 날");

        save(second, content(0, "2027-03-01", null, step("자동 조립", 15)));
        assertThat(approve(second, 1, false).status()).isEqualTo(409);
        assertThat(approve(second, 1, true).status()).isEqualTo(200);
        assertThat(effective(product, "2027-02-28").data().path("revisionNo").asInt()).isEqualTo(1);
        assertThat(effective(product, "2027-03-01").data().path("revisionNo").asInt()).isEqualTo(2);

        // A short period in the middle of the second would cut it in two; that is for a person to sort out.
        String third = nextDraft(routing, second);
        save(third, content(0, "2027-04-01", "2027-04-30", step("임시", 20)));
        assertThat(approve(third, 1, true).status()).isEqualTo(409);
        assertThat(get("park", "/api/routing-revisions/" + second).data().path("effectiveTo").isNull()).isTrue();
    }

    @Test
    void thereIsOneDraftAndADeletedNumberIsNotUsedAgain() {
        JsonNode routing = routing(item("P-1"));
        String path = "/api/routings/" + routing.path("routingId").asString() + "/revisions";
        assertThat(post("lee", path, null).message()).contains("1판 초안이 이미");
        assertThat(delete("lee", "/api/routing-revisions/" + newest(routing) + "?expectedVersion=0").status()).isEqualTo(200);
        assertThat(post("lee", path, null).data().path("revisionNo").asInt()).isEqualTo(2);
        assertThat(post("lee", path, Map.of("copyFromRevisionId", "nowhere")).status()).isEqualTo(409);
    }

    @Test
    void wrongContentChangesNothing() {
        String product = item("P-1");
        String bolt = item("M-1");
        String revision = newest(routing(product));
        save(revision, content(0, null, null, step("조립", 30)));
        assertThat(save(revision, content(0, null, null)).status()).isEqualTo(409);
        assertThat(save(revision, content(1, "2027-02-01", "2027-01-01")).message()).contains("빠릅니다");
        assertThat(save(revision, content(1, null, null, step(" ", 1))).message()).isEqualTo("1단계의 이름을(를) 입력하세요.");
        assertThat(save(revision, content(1, null, null, step("조립", -1))).message()).contains("0 이상");
        assertThat(save(revision, content(1, null, null, step("조립", "1e400"))).message()).contains("자리까지");
        assertThat(save(revision, content(1, null, null, step("조립", 1, material(product, 1)))).message()).contains("만드는 품목");
        assertThat(save(revision, content(1, null, null, step("조립", 1, material(bolt, 1), material(bolt, 2)))).message()).contains("두 번");
        assertThat(save(revision, content(1, null, null, step("조립", 1, material(bolt, 0)))).message()).contains("0보다");
        assertThat(save(revision, content(1, null, null, step("조립", 1, material("nowhere", 1)))).message()).contains("찾을 수 없습니다");
        JsonNode kept = get("park", "/api/routing-revisions/" + revision).data();
        assertThat(kept.path("steps")).hasSize(1);
        assertThat(kept.path("version").asInt()).isEqualTo(1);
    }

    @Test
    void anotherProjectsItemIsNotUsed() {
        String elsewhere = item("P-1");
        openAnotherProject();
        String revision = newest(routing(item("P-1")));
        assertThat(save(revision, content(0, null, null, step("조립", 1, material(elsewhere, 1)))).status()).isEqualTo(400);
        assertThat(post("lee", "/api/routings", Map.of("projectId", project, "itemId", elsewhere)).status()).isEqualTo(404);
    }

    private void openAnotherProject() {
        project = project + "b";
        project = project.substring(1);
        flowMat.member(project, "kim", "owner");
        flowMat.member(project, "lee", "editor");
    }

    @Test
    void ofManyAtOnceOneIsApprovedAndOneDraftIsMade() throws Exception {
        JsonNode routing = routing(item("P-1"));
        String revision = newest(routing);
        save(revision, content(0, LocalDate.now().toString(), null, step("조립", 30)));
        assertThat(together(() -> approve(revision, 1, false).status())).containsOnlyOnce(200).containsOnly(200, 409);
        String path = "/api/routings/" + routing.path("routingId").asString() + "/revisions";
        assertThat(together(() -> post("lee", path, null).status())).containsOnlyOnce(200).containsOnly(200, 409);
        String product = item("P-2");
        assertThat(together(() -> post("lee", "/api/routings", Map.of("projectId", project, "itemId", product)).status()))
            .containsOnlyOnce(200).containsOnly(200, 409);
    }

    private static List<Integer> together(java.util.concurrent.Callable<Integer> call) throws Exception {
        try (ExecutorService pool = Executors.newFixedThreadPool(6)) {
            CountDownLatch start = new CountDownLatch(1);
            List<Future<Integer>> all = new ArrayList<>();
            for (int i = 0; i < 6; i++) {
                all.add(pool.submit(() -> {
                    start.await();
                    return call.call();
                }));
            }
            start.countDown();
            List<Integer> statuses = new ArrayList<>();
            for (Future<Integer> one : all) {
                statuses.add(one.get());
            }
            return statuses;
        }
    }
}
