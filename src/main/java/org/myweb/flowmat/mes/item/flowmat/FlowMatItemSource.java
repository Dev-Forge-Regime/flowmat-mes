package org.myweb.flowmat.mes.item.flowmat;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.myweb.flowmat.mes.identity.flowmat.FlowMatClient;
import org.myweb.flowmat.mes.item.ItemSource;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/** FlowMat's items and units: {@code GET /items?projectId=} and {@code GET /units?includeInactive=true}, as the caller. */
@Component
@RequiredArgsConstructor
public class FlowMatItemSource implements ItemSource {
    private final FlowMatClient flowMat;

    @Override
    public List<SourceItem> items(String projectId) {
        Map<String, String> units = new HashMap<>();
        for (JsonNode unit : flowMat.get("/units?includeInactive=true")) {
            units.put(unit.path("unitId").asString(""), unit.path("unitCode").asString(""));
        }
        List<SourceItem> items = new ArrayList<>();
        for (JsonNode item : flowMat.get("/items?projectId={projectId}", projectId)) {
            items.add(new SourceItem(item.path("itemId").asString(""), item.path("itemCode").asString(""),
                item.path("itemName").asString(""), units.getOrDefault(item.path("unitId").asString(""), ""),
                "Y".equals(item.path("lotManageYn").asString("N")), "active".equalsIgnoreCase(item.path("itemStatus").asString("active"))));
        }
        return items;
    }
}
