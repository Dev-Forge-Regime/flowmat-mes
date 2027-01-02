package org.myweb.flowmat.mes.quality;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalToIgnoringCase;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Inspections and defects (docs/domain/quality-inspection.md) against real Postgres. */
@AutoConfigureMockMvc
class QualityIntegrationTest extends QualityTestSupport {

    private static final String EDITOR = "quality-editor";
    private static final String VIEWER = "quality-viewer";
    private static final String OUTSIDER = "quality-outsider";

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;

    @Test
    void aFailedMeasurementStaysBesideALaterPass() throws Exception {
        Batch batch = finishedBatch();

        String inspectionId = id(inspect("{\"jobId\":\"" + batch.runId + "\",\"lotId\":\"" + batch.productLot
            + "\",\"inspectionType\":\"Moisture\",\"measuredValue\":14.2,\"standardMin\":10,\"standardMax\":12,"
            + "\"unit\":\"%\"}")
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.resultStatus").value("fail"))
            .andExpect(jsonPath("$.data.itemId").value(batch.product))
            .andExpect(jsonPath("$.data.jobNo").value(batch.jobNo))
            .andExpect(jsonPath("$.data.inspectedBy").value(DEMO_OWNER)), "inspectionId");

        // A later pass is recorded next to the failure.
        inspect("{\"lotId\":\"" + batch.productLot + "\",\"inspectionType\":\"Moisture\",\"measuredValue\":11,"
            + "\"standardMin\":10,\"standardMax\":12}")
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.resultStatus").value("pass"))
            .andExpect(jsonPath("$.data.jobId").value(nullValue()));
        call(get("/api/quality-inspections?projectId=" + DEMO_PROJECT + "&lotId=" + batch.productLot))
            .andExpect(jsonPath("$.data.length()").value(2))
            .andExpect(jsonPath("$.data[0].resultStatus").value("pass"))
            .andExpect(jsonPath("$.data[1].resultStatus").value("fail"));
        call(get("/api/quality-inspections?projectId=" + DEMO_PROJECT + "&jobId=" + batch.runId))
            .andExpect(jsonPath("$.data.length()").value(1));
    }

    @Test
    void theResultAndTheTargetAreChecked() throws Exception {
        Batch batch = finishedBatch();
        String otherLot = createLot(item(true));
        String loose = item(false);

        inspect("{\"lotId\":\"" + batch.productLot + "\",\"inspectionType\":\"Visual\"}")
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message").value(containsString("Give the result")));
        inspect("{\"lotId\":\"" + batch.productLot + "\",\"inspectionType\":\"Weight\",\"measuredValue\":5,\"standardMin\":4,"
            + "\"standardMax\":6,\"result\":\"fail\"}")
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message").value(containsString("is within the limits, so the result is pass")));
        inspect("{\"lotId\":\"" + batch.productLot + "\",\"inspectionType\":\"Weight\",\"measuredValue\":5,\"standardMin\":6,"
            + "\"standardMax\":4}")
            .andExpect(status().isBadRequest());
        inspect("{\"lotId\":\"" + batch.productLot + "\",\"inspectionType\":\"Visual\",\"result\":\"maybe\"}")
            .andExpect(status().isBadRequest());
        inspect("{\"lotId\":\"" + batch.productLot + "\",\"itemId\":\"" + batch.raw + "\",\"inspectionType\":\"Visual\","
            + "\"result\":\"pass\"}")
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message").value(containsString("different item")));
        inspect("{\"jobId\":\"" + batch.runId + "\",\"lotId\":\"" + otherLot + "\",\"inspectionType\":\"Visual\","
            + "\"result\":\"pass\"}")
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message").value(containsString("is neither made nor used by job")));
        inspect("{\"inspectionType\":\"Visual\",\"result\":\"pass\"}")
            .andExpect(status().isBadRequest());

        // An upper limit alone is enough to decide; an item without a LOT can be inspected.
        inspect("{\"itemId\":\"" + loose + "\",\"inspectionType\":\"Weight\",\"measuredValue\":5,\"standardMax\":4}")
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.resultStatus").value("fail"))
            .andExpect(jsonPath("$.data.lotId").value(nullValue()));
        // Lists narrow to one item.
        call(get("/api/quality-inspections?projectId=" + DEMO_PROJECT + "&itemId=" + loose))
            .andExpect(jsonPath("$.data.length()").value(1))
            .andExpect(jsonPath("$.data[0].inspectionType").value("Weight"));
        call(get("/api/defects?projectId=" + DEMO_PROJECT + "&itemId=" + loose)).andExpect(jsonPath("$.data.length()").value(0));
        // The run's own input LOT belongs to it too.
        inspect("{\"jobId\":\"" + batch.runId + "\",\"lotId\":\"" + batch.rawLot + "\",\"inspectionType\":\"Visual\","
            + "\"result\":\"pass\"}")
            .andExpect(status().isOk());
    }

    @Test
    void aDefectFollowsItsInspectionAndIsResolvedOnce() throws Exception {
        Batch batch = finishedBatch();
        String inspectionId = id(inspect("{\"jobId\":\"" + batch.runId + "\",\"lotId\":\"" + batch.productLot
            + "\",\"inspectionType\":\"Visual\",\"result\":\"fail\"}").andExpect(status().isOk()), "inspectionId");

        String defectId = id(defect("{\"inspectionId\":\"" + inspectionId + "\",\"quantity\":2,\"defectType\":\"Crack\","
            + "\"severity\":\"Major\",\"reason\":\"Cooling too fast\"}")
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.jobId").value(batch.runId))
            .andExpect(jsonPath("$.data.lotId").value(batch.productLot))
            .andExpect(jsonPath("$.data.itemId").value(batch.product))
            .andExpect(jsonPath("$.data.unit").value("kg"))
            .andExpect(jsonPath("$.data.severity").value("major"))
            .andExpect(jsonPath("$.data.resolved").value(false)), "defectLogId");

        defect("{\"inspectionId\":\"" + inspectionId + "\",\"lotId\":\"" + batch.rawLot + "\",\"quantity\":1,\"defectType\":\"Crack\"}")
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message").value(containsString("differs from the inspection")));
        defect("{\"lotId\":\"" + batch.productLot + "\",\"quantity\":1,\"defectType\":\"Crack\",\"severity\":\"huge\"}")
            .andExpect(status().isBadRequest());
        defect("{\"lotId\":\"" + batch.productLot + "\",\"quantity\":0,\"defectType\":\"Crack\"}")
            .andExpect(status().isBadRequest());
        defect("{\"jobId\":\"" + batch.runId + "\",\"quantity\":1,\"defectType\":\"Crack\"}")
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message").value(containsString("Pick the item")));

        call(get("/api/defects?projectId=" + DEMO_PROJECT + "&jobId=" + batch.runId + "&openOnly=true"))
            .andExpect(jsonPath("$.data[*].defectLogId").value(hasItem(defectId)));
        call(post("/api/defects/" + defectId + "/resolve"), "{\"actionTaken\":\" \"}").andExpect(status().isBadRequest());
        call(post("/api/defects/" + defectId + "/resolve"), "{\"actionTaken\":\"Scrapped the cracked pieces\"}")
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.resolved").value(true))
            .andExpect(jsonPath("$.data.resolvedBy").value(DEMO_OWNER))
            .andExpect(jsonPath("$.data.actionTaken").value("Scrapped the cracked pieces"));
        call(post("/api/defects/" + defectId + "/resolve"), "{\"actionTaken\":\"Again\"}").andExpect(status().isConflict());
        call(get("/api/defects?projectId=" + DEMO_PROJECT + "&jobId=" + batch.runId + "&openOnly=true"))
            .andExpect(jsonPath("$.data[*].defectLogId").value(not(hasItem(defectId))));
    }

    @Test
    void membersSeeQualityRecordsAndEditorsWriteThem() throws Exception {
        ensureMember(EDITOR, "editor");
        ensureMember(VIEWER, "viewer");
        Batch batch = finishedBatch();
        String body = "{\"projectId\":\"" + DEMO_PROJECT + "\",\"lotId\":\"" + batch.productLot
            + "\",\"inspectionType\":\"Visual\",\"result\":\"pass\"}";

        callAs(OUTSIDER, get("/api/quality-inspections?projectId=" + DEMO_PROJECT), null).andExpect(status().isForbidden());
        callAs(VIEWER, get("/api/quality-inspections?projectId=" + DEMO_PROJECT), null).andExpect(status().isOk());
        callAs(VIEWER, post("/api/quality-inspections"), body).andExpect(status().isForbidden());
        callAs(EDITOR, post("/api/quality-inspections"), body).andExpect(status().isOk());

        String defectId = id(callAs(EDITOR, post("/api/defects"), "{\"projectId\":\"" + DEMO_PROJECT + "\",\"lotId\":\""
            + batch.productLot + "\",\"quantity\":1,\"defectType\":\"Scratch\"}").andExpect(status().isOk()), "defectLogId");
        callAs(VIEWER, post("/api/defects/" + defectId + "/resolve"), "{\"actionTaken\":\"Polished\"}").andExpect(status().isForbidden());
        callAs(OUTSIDER, get("/api/defects?projectId=" + DEMO_PROJECT), null).andExpect(status().isForbidden());
        callAs(EDITOR, post("/api/defects/" + defectId + "/resolve"), "{\"actionTaken\":\"Polished\"}").andExpect(status().isOk());
    }

    @Test
    void theSummaryCountsInspectionsAndDefectsInTheWindow() throws Exception {
        String from = OffsetDateTime.now(ZoneOffset.UTC).truncatedTo(ChronoUnit.MICROS).toString();
        String loose = item(false);
        String tag = suffix().substring(0, 6);
        String moisture = "Moist-" + tag;
        String crack = "Crack-" + tag;

        inspect("{\"itemId\":\"" + loose + "\",\"inspectionType\":\"" + moisture + "\",\"measuredValue\":5,\"standardMax\":4}")
            .andExpect(status().isOk());
        inspect("{\"itemId\":\"" + loose + "\",\"inspectionType\":\"" + moisture.toUpperCase() + "\",\"result\":\"fail\"}")
            .andExpect(status().isOk());
        for (int i = 0; i < 2; i++) {
            inspect("{\"itemId\":\"" + loose + "\",\"inspectionType\":\"Visual-" + tag + "\",\"result\":\"pass\"}")
                .andExpect(status().isOk());
        }
        String fixed = id(defect("{\"itemId\":\"" + loose + "\",\"quantity\":2,\"defectType\":\"" + crack + "\"}")
            .andExpect(status().isOk()), "defectLogId");
        defect("{\"itemId\":\"" + loose + "\",\"quantity\":1,\"defectType\":\"" + crack.toLowerCase() + "\"}")
            .andExpect(status().isOk());
        defect("{\"itemId\":\"" + loose + "\",\"quantity\":3,\"defectType\":\"Burn-" + tag + "\"}").andExpect(status().isOk());
        call(post("/api/defects/" + fixed + "/resolve"), "{\"actionTaken\":\"Reworked\"}").andExpect(status().isOk());

        // Names are grouped ignoring case; checks that never failed are left out of the failures.
        call(get("/api/quality/summary").param("projectId", DEMO_PROJECT).param("from", from))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.inspections").value(4))
            .andExpect(jsonPath("$.data.passed").value(2))
            .andExpect(jsonPath("$.data.failed").value(2))
            .andExpect(jsonPath("$.data.passRate").value(0.5))
            .andExpect(jsonPath("$.data.openDefects").value(2))
            .andExpect(jsonPath("$.data.resolvedDefects").value(1))
            .andExpect(jsonPath("$.data.defectsByType[0].defectType").value(equalToIgnoringCase(crack)))
            .andExpect(jsonPath("$.data.defectsByType[0].count").value(2))
            .andExpect(jsonPath("$.data.defectsByType[0].open").value(1))
            .andExpect(jsonPath("$.data.defectsByType[1].count").value(1))
            .andExpect(jsonPath("$.data.failuresByCheck.length()").value(1))
            .andExpect(jsonPath("$.data.failuresByCheck[0].inspectionType").value(equalToIgnoringCase(moisture)))
            .andExpect(jsonPath("$.data.failuresByCheck[0].inspections").value(2))
            .andExpect(jsonPath("$.data.failuresByCheck[0].failed").value(2))
            // Per item: its four inspections (two failed) and three defects (one resolved), 2 + 1 + 3 in its own unit.
            .andExpect(jsonPath("$.data.byItem.length()").value(1))
            .andExpect(jsonPath("$.data.byItem[0].itemId").value(loose))
            .andExpect(jsonPath("$.data.byItem[0].inspections").value(4))
            .andExpect(jsonPath("$.data.byItem[0].failed").value(2))
            .andExpect(jsonPath("$.data.byItem[0].defects").value(3))
            .andExpect(jsonPath("$.data.byItem[0].openDefects").value(2))
            .andExpect(jsonPath("$.data.byItem[0].defectQuantity").value(6));

        // A window with nothing in it has no pass rate.
        call(get("/api/quality/summary").param("projectId", DEMO_PROJECT).param("to", from))
            .andExpect(status().isOk());
        call(get("/api/quality/summary").param("projectId", DEMO_PROJECT).param("from", from).param("to", from))
            .andExpect(jsonPath("$.data.inspections").value(0))
            .andExpect(jsonPath("$.data.passRate").value(nullValue()))
            .andExpect(jsonPath("$.data.defectsByType.length()").value(0))
            .andExpect(jsonPath("$.data.byItem.length()").value(0));
        callAs(OUTSIDER, get("/api/quality/summary").param("projectId", DEMO_PROJECT), null).andExpect(status().isForbidden());
    }

    // ---- helpers ----

    /** A job that makes the product out of the raw material, and a LOT of each. */
    private record Batch(String raw, String rawLot, String product, String productLot, String runId, int jobNo) {
    }

    private Batch finishedBatch() {
        String raw = item(true);
        String product = item(true);
        String jobId = newJob(product, raw);
        return new Batch(raw, createLot(raw), product, createLot(product), jobId, jobNo(jobId));
    }

    private ResultActions inspect(String fields) throws Exception {
        return call(post("/api/quality-inspections"), withProject(fields));
    }

    private ResultActions defect(String fields) throws Exception {
        return call(post("/api/defects"), withProject(fields));
    }

    private static String withProject(String fields) {
        return "{\"projectId\":\"" + DEMO_PROJECT + "\"," + fields.substring(1);
    }

    private void ensureMember(String userId, String role) {
        flowMat.member(DEMO_PROJECT, userId, role);
    }

    private String item(boolean lotTracked) {
        return newItem();
    }

    private String createLot(String itemId) {
        return newLot(itemId);
    }

    private ResultActions call(MockHttpServletRequestBuilder request) throws Exception {
        return callAs(DEMO_OWNER, request, null);
    }

    private ResultActions call(MockHttpServletRequestBuilder request, String body) throws Exception {
        return callAs(DEMO_OWNER, request, body);
    }

    private ResultActions callAs(String userId, MockHttpServletRequestBuilder request, String body) throws Exception {
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        return mockMvc.perform(request.header("Authorization", "Bearer " + userId));
    }

    private String id(ResultActions result, String field) throws Exception {
        JsonNode data = objectMapper.readTree(result.andReturn().getResponse().getContentAsString()).path("data");
        return data.path(field).asString("");
    }

    private static String suffix() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 16);
    }
}
