package org.myweb.flowmat.mes.workforce;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Date-range partition invariants for attendance and pay across project time-zone changes, on disposable Postgres. */
@AutoConfigureMockMvc(print = org.springframework.boot.webmvc.test.autoconfigure.MockMvcPrint.NONE)
class AttendanceTimeZonePartitionRegressionIntegrationTest extends WorkforceTestSupport {
    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper mapper;
    @Autowired private JdbcTemplate jdbc;

    private String projectId;

    @BeforeEach
    void createProject() throws Exception {
        projectId = data(DEMO_OWNER, post("/api/projects"), Map.of("projectName", "Worker premiums " + UUID.randomUUID(), "ownerId", DEMO_OWNER))
            .path("projectId").asString("");
        JsonNode zone = data(DEMO_OWNER, get("/api/projects/" + projectId + "/time-zone"), null);
        data(DEMO_OWNER, put("/api/projects/" + projectId + "/time-zone"),
            Map.of("timeZone", "Asia/Seoul", "expectedVersion", zone.path("version").asLong()));
    }

    @AfterEach
    void deleteProject() throws Exception {
        if (projectId != null) {
            call(DEMO_OWNER, delete("/api/projects/" + projectId), null).andExpect(status().isOk());
        }
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({
        "Asia/Seoul,UTC,2026-09-02T00:30:00+09:00",
        "UTC,Asia/Seoul,2026-09-01T18:30:00Z",
        "Asia/Seoul,Asia/Seoul,2026-09-02T00:30:00+09:00",
        "UTC,UTC,2026-09-01T18:30:00Z"
    })
    void dailyPartitionsMustAgreeWithCombinedPeriodAfterZoneChange(String initialZone, String newZone, String clockIn) throws Exception {
        setZone(initialZone);
        String worker = member();
        data(DEMO_OWNER, post("/api/projects/" + projectId + "/workers/" + worker + "/attendance"),
            Map.of("requestId", UUID.randomUUID().toString(), "clockIn", clockIn,
                "clockOut", java.time.OffsetDateTime.parse(clockIn).plusHours(1).toString()));
        setZone(newZone);
        JsonNode combined = attendance(worker, "2026-09-01", "2026-09-02");
        JsonNode first = attendance(worker, "2026-09-01", "2026-09-01");
        JsonNode second = attendance(worker, "2026-09-02", "2026-09-02");
        assertEquals(1, combined.path("lines").size());
        assertEquals(60, minutes(combined));
        int combinedPay = payMinutes(worker, "2026-09-01", "2026-09-02");
        int splitPay = payMinutes(worker, "2026-09-01", "2026-09-01") + payMinutes(worker, "2026-09-02", "2026-09-02");
        org.junit.jupiter.api.Assertions.assertAll(
            () -> assertEquals(60, combinedPay),
            () -> assertEquals(minutes(combined), minutes(first) + minutes(second), "Attendance daily partition"),
            () -> assertEquals(combinedPay, splitPay, "Attendance-pay daily partition"));
    }

    private void setZone(String zone) throws Exception {
        String path = "/api/projects/" + projectId + "/time-zone";
        JsonNode current = data(DEMO_OWNER, get(path), null);
        data(DEMO_OWNER, put(path), Map.of("timeZone", zone, "expectedVersion", current.path("version").asLong()));
    }

    private JsonNode attendance(String worker, String from, String to) throws Exception {
        return data(DEMO_OWNER, get("/api/projects/" + projectId + "/workers/" + worker + "/attendance")
            .param("from", from).param("to", to), null);
    }

    private int payMinutes(String worker, String from, String to) throws Exception {
        return data(DEMO_OWNER, get("/api/projects/" + projectId + "/workers/" + worker + "/attendance-pay")
            .param("from", from).param("to", to), null).path("attendedMinutes").asInt();
    }

    private static int minutes(JsonNode response) {
        int total = 0;
        for (JsonNode day : response.path("days")) total += day.path("attendedMinutes").asInt();
        return total;
    }

    private String member() {
        return join(projectId, "editor");
    }

    private JsonNode data(String user, MockHttpServletRequestBuilder request, Object body) throws Exception {
        var response = call(user, request, body).andReturn().getResponse();
        JsonNode parsed = mapper.readTree(response.getContentAsString());
        assertEquals(200, response.getStatus(), parsed.path("message").asString(""));
        return parsed.path("data");
    }

    private ResultActions call(String user, MockHttpServletRequestBuilder request, Object body) throws Exception {
        request.header("Authorization", "Bearer " + user);
        if (body != null) request.contentType(MediaType.APPLICATION_JSON).content(mapper.writeValueAsBytes(body));
        return mvc.perform(request);
    }
}
