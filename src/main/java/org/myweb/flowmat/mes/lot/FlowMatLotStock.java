package org.myweb.flowmat.mes.lot;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.myweb.flowmat.mes.identity.flowmat.FlowMatClient;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/** {@code GET /lots/{lotId}}, {@code GET /inventories} and {@code POST /inventory-transactions} (type quarantine), as the caller. */
@Component
@RequiredArgsConstructor
public class FlowMatLotStock implements LotStock {
    private final FlowMatClient flowMat;

    @Override
    public String status(String lotId) {
        return flowMat.get("/lots/{lotId}", lotId).path("lotStatus").asString("");
    }

    @Override
    public List<String> records(String projectId, String itemId, String lotId) {
        List<String> found = new ArrayList<>();
        for (JsonNode one : flowMat.get("/inventories?projectId={projectId}&itemId={itemId}", projectId, itemId)) {
            if (lotId.equals(one.path("lotId").asString(""))) {
                found.add(one.path("inventoryId").asString(""));
            }
        }
        return found;
    }

    @Override
    public void quarantine(String inventoryId, String requestId, String inspectionId, String note) {
        flowMat.post("/inventory-transactions", Map.of("inventoryId", inventoryId, "transactionType", "quarantine", "requestId", requestId,
            "referenceType", "mes_inspection", "referenceId", inspectionId, "note", note));
    }
}
