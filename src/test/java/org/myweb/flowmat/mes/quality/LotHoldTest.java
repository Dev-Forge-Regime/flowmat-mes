package org.myweb.flowmat.mes.quality;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.myweb.flowmat.mes.support.IntegrationTestSupport;
import tools.jackson.databind.JsonNode;

/** A failed inspection's hold reaches FlowMat once, also after a lost answer (ADR-002 M3). */
class LotHoldTest extends IntegrationTestSupport {
    private String lot;

    @BeforeEach
    void aLot() {
        lot = UUID.randomUUID().toString();
        flowMat.lot(project, lot, item("H-1"), "L-7");
        flowMat.stock(lot, "available", lot + "-a", lot + "-b");
        flowMat.movements().clear();
        flowMat.nextMovement(null);
    }

    private Answer inspect(String requestId, String result, boolean hold) {
        Map<String, Object> body = new HashMap<>(Map.of("projectId", project, "lotId", lot, "inspectionType", "Visual", "result", result,
            "quarantineLot", hold));
        body.put("requestId", requestId);
        return post("lee", "/api/quality-inspections", body);
    }

    private static JsonNode hold(Answer answer) {
        assertThat(answer.message()).isEmpty();
        return answer.data().path("hold");
    }

    private JsonNode open() {
        return get("park", "/api/lot-holds?projectId=" + project).data();
    }

    private Answer send(String user, JsonNode hold) {
        return post(user, "/api/lot-holds/" + hold.path("holdId").asString() + "/send", Map.of());
    }

    @Test
    void oneRequestHoldsTheWholeLot() {
        JsonNode hold = hold(inspect("i", "fail", true));
        assertThat(hold.path("status").asString()).isEqualTo("held");
        assertThat(flowMat.status(lot)).isEqualTo("quarantined");
        assertThat(flowMat.movements()).hasSize(1).containsValue(lot + "-a");
        assertThat(open()).isEmpty();
        assertThat(get("park", "/api/quality-inspections?projectId=" + project).data().get(0).path("hold").path("status").asString()).isEqualTo("held");

        // A second failure finds the LOT held and asks for nothing.
        assertThat(hold(inspect("j", "fail", true)).path("status").asString()).isEqualTo("held");
        assertThat(flowMat.movements()).hasSize(1);
        assertThat(inspect("k", "fail", false).data().path("hold").isNull()).isTrue();
        assertThat(inspect("l", "pass", true).message()).isEqualTo("Only a failed inspection quarantines its LOT.");
    }

    @Test
    void aLostAnswerIsNotASecondHold() {
        flowMat.nextMovement("lost");
        JsonNode hold = hold(inspect("i", "fail", true));
        assertThat(hold.path("status").asString()).isEqualTo("waiting");
        assertThat(open()).hasSize(1);
        // Meanwhile someone looked at the LOT in FlowMat and released it. The hold that arrived must not come back.
        flowMat.stock(lot, "available", lot + "-b", lot + "-a");
        assertThat(send("kim", hold).data().path("status").asString()).isEqualTo("held");
        assertThat(flowMat.status(lot)).isEqualTo("available");
        assertThat(flowMat.movements()).hasSize(1);
        assertThat(open()).isEmpty();
    }

    @Test
    void whatDidNotArriveIsKeptAndSentAgain() {
        flowMat.nextMovement("down");
        JsonNode hold = hold(inspect("i", "fail", true));
        assertThat(hold.path("status").asString()).isEqualTo("waiting");
        assertThat(flowMat.status(lot)).isEqualTo("available");
        assertThat(send("park", hold).status()).isEqualTo(403);
        assertThat(send(null, hold).status()).isEqualTo(401);
        // The inspection sent again is the same one, and its hold goes with it.
        assertThat(hold(inspect("i", "fail", true)).path("status").asString()).isEqualTo("held");
        assertThat(flowMat.status(lot)).isEqualTo("quarantined");
        assertThat(get("park", "/api/quality-inspections?projectId=" + project).data()).hasSize(1);
        assertThat(send("lee", hold).data().path("status").asString()).isEqualTo("held");
    }

    @Test
    void aRefusalKeepsTheInspectionAndSaysWhy() {
        flowMat.stock(lot, "available");
        JsonNode hold = hold(inspect("i", "fail", true));
        assertThat(hold.path("status").asString()).isEqualTo("refused");
        assertThat(hold.path("message").asString()).isEqualTo("LOT L-7 has no stock record to quarantine.");
        flowMat.stock(lot, "closed", lot + "-a");
        assertThat(send("lee", hold).data().path("message").asString()).isEqualTo("This stock is closed.");
        assertThat(open()).hasSize(1);
        flowMat.stock(lot, "available", lot + "-a");
        assertThat(send("lee", hold).data().path("status").asString()).isEqualTo("held");
        assertThat(get("park", "/api/quality-inspections?projectId=" + project).data()).hasSize(1);
    }
}
