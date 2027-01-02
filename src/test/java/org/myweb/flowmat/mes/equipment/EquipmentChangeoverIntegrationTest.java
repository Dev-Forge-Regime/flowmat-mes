package org.myweb.flowmat.mes.equipment;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Changeover rules on equipment and the changeover time in work order readiness (docs/domain/equipment-changeover.md). */
class EquipmentChangeoverIntegrationTest extends EquipmentTestSupport {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;

    @Test
    void rulesAreOnePerPairAndTheMostSpecificOneIsListedFirst() throws Exception {
        String tag = tag();
        String line = equipment("LINE-" + tag);
        String red = item("RED-" + tag);
        String white = item("WHITE-" + tag);

        call(post(changeovers(line)), json(rule(null, null, 30, "Rinse"))).andExpect(status().isOk());
        call(post(changeovers(line)), json(rule(red, white, 90, "Full clean")))
            .andExpect(jsonPath("$.data.length()").value(2))
            .andExpect(jsonPath("$.data[0].fromItemCode").value("RED-" + tag))
            .andExpect(jsonPath("$.data[0].toItemCode").value("WHITE-" + tag))
            .andExpect(jsonPath("$.data[0].minutes").value(90))
            .andExpect(jsonPath("$.data[1].fromItemId").isEmpty())
            .andExpect(jsonPath("$.data[1].note").value("Rinse"));
        call(post(changeovers(line)), json(rule(red, white, 45, null)))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.message").value(containsString("already set")));
        call(post(changeovers(line)), json(rule(null, null, 10, null))).andExpect(status().isConflict());
        call(post(changeovers(line)), json(rule(white, red, 0, null))).andExpect(status().isBadRequest());
        call(post(changeovers(line)), json(rule(white, red, 10081, null))).andExpect(status().isBadRequest());
        call(post(changeovers(line)), json(rule("no-such-item", red, 10, null)))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message").value(containsString("fromItemId")));

        JsonNode list = data(call(get(changeovers(line))));
        String exact = list.get(0).path("changeoverId").asString();
        call(put(changeovers(line) + "/" + exact), json(Map.of("minutes", 120, "note", " ")))
            .andExpect(jsonPath("$.data[0].minutes").value(120))
            .andExpect(jsonPath("$.data[0].note").isEmpty());
        call(put(changeovers(line) + "/" + exact), json(Map.of("minutes", -5))).andExpect(status().isBadRequest());
        call(delete(changeovers(line) + "/" + exact)).andExpect(jsonPath("$.data.length()").value(1));
        call(delete(changeovers(line) + "/" + exact)).andExpect(status().isNotFound());
        call(post(changeovers(line)), json(rule(red, white, 60, null))).andExpect(status().isOk());

        callAs("unrelated-user", get(changeovers(line))).andExpect(status().isForbidden());
        callAs("unrelated-user", post(changeovers(line)).contentType(MediaType.APPLICATION_JSON)
            .content(json(rule(white, red, 10, null)))).andExpect(status().isForbidden());
    }

    private static String changeovers(String equipmentId) {
        return "/api/equipments/" + equipmentId + "/changeovers";
    }

    private static Map<String, Object> rule(String from, String to, int minutes, String note) {
        Map<String, Object> body = new HashMap<>();
        body.put("fromItemId", from);
        body.put("toItemId", to);
        body.put("minutes", minutes);
        body.put("note", note);
        return body;
    }

    private String equipment(String code) throws Exception {
        return id(call(post("/api/equipments"), json(Map.of("projectId", DEMO_PROJECT, "equipmentCode", code,
            "equipmentName", code.toLowerCase(), "equipmentType", "machine", "details", Map.of("capacityPerHour", 10)))), "equipmentId");
    }

    private String item(String code) throws Exception {
        return id(call(post("/api/items"), json(Map.of("projectId", DEMO_PROJECT, "itemCode", code, "itemName", code.toLowerCase(), "unitCode", "EA",
            "itemType", "product", "unitId", "unit_ea"))), "itemId");
    }

    private static String tag() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 8).toUpperCase();
    }

    private String json(Object value) throws Exception {
        return objectMapper.writeValueAsString(value);
    }

    private JsonNode data(ResultActions result) throws Exception {
        return objectMapper.readTree(result.andExpect(status().isOk()).andReturn().getResponse().getContentAsString()).path("data");
    }

    private String id(ResultActions result, String field) throws Exception {
        return data(result).path(field).asString();
    }

    private ResultActions call(MockHttpServletRequestBuilder request) throws Exception {
        return callAs(DEMO_OWNER, request);
    }

    private ResultActions callAs(String userId, MockHttpServletRequestBuilder request) throws Exception {
        return mockMvc.perform(request.header("Authorization", "Bearer " + userId));
    }

    private ResultActions call(MockHttpServletRequestBuilder request, String body) throws Exception {
        return call(request.contentType(MediaType.APPLICATION_JSON).content(body));
    }
}
