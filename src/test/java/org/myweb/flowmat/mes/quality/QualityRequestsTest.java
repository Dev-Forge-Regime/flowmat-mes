package org.myweb.flowmat.mes.quality;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.myweb.flowmat.mes.support.IntegrationTestSupport;

/** What quality adds here to FlowMat's contract: request ids, and LOTs that FlowMat keeps (docs/quality.md). */
class QualityRequestsTest extends IntegrationTestSupport {

    @Test
    void aRecordSentAgainCountsOnce() {
        String item = item("Q-1");
        flowMat.lot(project, "lot-1", item, "L-1");
        Map<String, Object> look = Map.of("projectId", project, "lotId", "lot-1", "inspectionType", "Visual", "result", "fail", "requestId", "i");
        String inspection = once("/api/quality-inspections", look, "inspectionId");
        // Anything else in it makes it another record: never answered as if it had been saved.
        refused("/api/quality-inspections", look, "inspectionType", "Weight", "result", "pass", "quarantineLot", true, "note", "Dented", "itemId", item);

        Map<String, Object> crack = Map.of("projectId", project, "inspectionId", inspection, "defectType", "Crack", "quantity", 2, "requestId", "d");
        String defect = once("/api/defects", crack, "defectLogId");
        refused("/api/defects", crack, "quantity", 3, "severity", "critical", "lotId", "lot-1", "itemId", item, "reason", "Cold");

        // The LOT comes from the defect, which has it from the inspection.
        Map<String, Object> ncr = Map.of("projectId", project, "title", "Cracks", "defectLogIds", List.of(defect), "requestId", "n");
        String raised = once("/api/nonconformities", ncr, "nonconformityId");
        refused("/api/nonconformities", ncr, "title", "Other", "severity", "critical", "defectLogIds", List.of());
        // Changed since, it is still the same request.
        put("lee", "/api/nonconformities/" + raised, Map.of("title", "Cracks at the edge"));
        assertThat(post("lee", "/api/nonconformities", ncr).data().path("title").asString()).isEqualTo("Cracks at the edge");
        assertThat(post("kim", "/api/nonconformities", ncr).status()).isEqualTo(409);
        assertThat(get("park", "/api/nonconformities/search?projectId=" + project + "&q=l-1").data().path("items").get(0).path("lotNo").asString()).isEqualTo("L-1");
        assertThat(get("park", "/api/nonconformities?projectId=" + project).data()).hasSize(1);
    }

    @Test
    void anotherProjectsLotAndUnsignedCallersAreRefused() {
        flowMat.lot("elsewhere", "lot-2", item("Q-2"), "L-2");
        assertThat(post("lee", "/api/quality-inspections", Map.of("projectId", project, "lotId", "lot-2", "inspectionType", "Visual", "result", "pass")).message())
            .isEqualTo("The LOT was not found in this project.");
        for (String path : List.of("/api/nonconformities/none", "/api/jobs/none/quality-checklist", "/api/quality/summary?projectId=" + project)) {
            assertThat(get(null, path).status()).as(path).isEqualTo(401);
        }
        assertThat(get("lee", "/api/nonconformities/none").status()).isEqualTo(404);
        assertThat(get("lee", "/api/jobs/none/quality-checklist").status()).isEqualTo(404);
    }

    private String once(String path, Map<String, Object> body, String id) {
        Answer first = post("lee", path, body);
        assertThat(first.message()).isEmpty();
        assertThat(post("lee", path, body).data().path(id)).isEqualTo(first.data().path(id));
        assertThat(get("lee", path + "?projectId=" + project).data()).hasSize(1);
        return first.data().path(id).asString();
    }

    private void refused(String path, Map<String, Object> body, Object... changes) {
        for (int i = 0; i < changes.length; i += 2) {
            assertThat(post("lee", path, with(body, (String) changes[i], changes[i + 1])).status()).as(path + " " + changes[i]).isEqualTo(409);
        }
    }

    private static Map<String, Object> with(Map<String, Object> body, String key, Object value) {
        Map<String, Object> next = new java.util.HashMap<>(body);
        next.put(key, value);
        return next;
    }
}
