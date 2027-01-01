package org.myweb.flowmat.mes.equipment;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.myweb.flowmat.mes.support.IntegrationTestSupport;

class EquipmentTodayTest extends IntegrationTestSupport {

    @Test
    void hoursAndDowntimeOfTodayAndTheWeek() {
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Seoul"));
        int daysLeft = 8 - today.getDayOfWeek().getValue();
        String path = "/api/equipments/" + post("lee", "/api/equipments", Map.of("projectId", project, "equipmentName", "Press",
            "equipmentType", "machine")).data().path("equipmentId").asString();
        put("lee", path + "/calendar", Map.of("shiftStart", "09:00", "shiftEnd", "17:00", "workDays", List.of(1, 2, 3, 4, 5, 6, 7)));
        // Tomorrow is a holiday, and today loses 09:00 to 12:00.
        flowMat.holiday(project, today.plusDays(1).toString(), true);
        down(path, today + "T09:00:00+09:00", today + "T12:00:00+09:00");
        OffsetDateTime now = OffsetDateTime.now();
        down(path, now.plusDays(3).toString(), now.plusDays(3).plusHours(1).toString());

        var one = get("park", "/api/equipments/today?projectId=" + project).data().get(0);
        assertThat(one.path("todayHours").decimalValue()).isEqualByComparingTo("5");
        assertThat(one.path("weekHours").decimalValue().doubleValue())
            .isBetween(5 + 8.0 * Math.max(0, daysLeft - 2) - 1, 5 + 8.0 * Math.max(0, daysLeft - 2));
        assertThat(one.path("next").path("downtimeType").asString()).isEqualTo("maintenance");

        down(path, now.minusMinutes(5).toString(), now.plusHours(1).toString());
        assertThat(get("park", "/api/equipments/today?projectId=" + project).data().get(0).path("now").path("startsAt").isNull()).isFalse();
        assertThat(get(null, "/api/equipments/today?projectId=" + project).status()).isEqualTo(401);
        assertThat(get("stranger", "/api/equipments/today?projectId=" + project).status()).isEqualTo(403);
    }

    private void down(String path, String from, String to) {
        assertThat(post("lee", path + "/downtimes", Map.of("startsAt", from, "endsAt", to)).message()).isEmpty();
    }
}
