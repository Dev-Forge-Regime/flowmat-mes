package org.myweb.flowmat.mes.equipment;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.myweb.flowmat.mes.support.IntegrationTestSupport;

/** Who reads and changes equipment and its calendar versions; stands in for FlowMat's test of the same, which sets up its own tables. */
class EquipmentAccessTest extends IntegrationTestSupport {
    private static final Map<String, Object> CALENDAR = Map.of("shiftStart", "09:00", "shiftEnd", "17:00", "workDays", List.of(1, 2));

    private String equipment() {
        return post("lee", "/api/equipments", Map.of("projectId", project, "equipmentName", "Press", "equipmentType", "machine")).data()
            .path("equipmentId").asString();
    }

    @Test
    void withoutASignInAKnownAndAnUnknownIdLookTheSame() {
        String known = "/api/equipments/" + equipment();
        for (String path : List.of("", "/schedule", "/status-history", "/changeovers")) {
            assertThat(get(null, known + path).status()).isEqualTo(401);
            assertThat(get(null, "/api/equipments/nowhere" + path).status()).isEqualTo(401);
            assertThat(get("lee", "/api/equipments/nowhere" + path).status()).isEqualTo(404);
        }
    }

    @Test
    void aViewerReadsCalendarVersionsAndOnlyAnEditorChangesThem() {
        String path = "/api/equipments/" + equipment();
        assertThat(put("park", path + "/calendar", CALENDAR).status()).isEqualTo(403);
        assertThat(put("lee", path + "/calendar", CALENDAR).status()).isEqualTo(200);
        var version = get("park", path + "/schedule").data().path("versions").get(0);
        assertThat(version.path("updatedBy").asString()).isEqualTo("lee");
        String one = path + "/calendar/versions/" + version.path("scheduleId").asString();
        assertThat(get("park", one).status()).isEqualTo(200);
        assertThat(get("stranger", one).status()).isEqualTo(403);
        assertThat(delete("park", one).status()).isEqualTo(403);

        assertThat(delete("lee", path).status()).isEqualTo(403);
        assertThat(delete("kim", path).status()).isEqualTo(200);
        assertThat(get("park", one).status()).isEqualTo(404);
        assertThat(delete("lee", one).status()).isEqualTo(404);
    }
}
