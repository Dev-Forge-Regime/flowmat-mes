package org.myweb.flowmat.mes.workforce;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.myweb.flowmat.mes.support.IntegrationTestSupport;

/** Why someone is off is for them and the owner only, whichever way it is asked (docs/workforce.md). */
class DayReasonsTest extends IntegrationTestSupport {
    private static final String WHY = "Hospital";

    @Test
    void onlyTheOwnerAndTheWorkerReadWhy() {
        flowMat.member(project, "choi", "editor");
        String lee = "/api/projects/" + project + "/workers/lee";
        String choi = "/api/projects/" + project + "/workers/choi";
        Map<String, Object> week = Map.of("shifts", List.of(Map.of("shiftStart", "09:00", "shiftEnd", "18:00", "workDays", List.of(1, 2, 3, 4, 5))));
        assertThat(put("lee", lee + "/shifts", week).message()).isEmpty();
        assertThat(put("choi", choi + "/shifts", week).message()).isEmpty();
        assertThat(post("lee", lee + "/days-off", Map.of("firstDay", "2041-03-06", "reason", WHY)).message()).isEmpty();
        assertThat(put("lee", lee + "/days/2041-03-07", Map.of("shifts", List.of(), "reason", WHY)).message()).isEmpty();

        for (String path : List.of(lee, "/api/projects/" + project + "/workers", lee + "/day-history", lee + "/day-history/search")) {
            for (String user : List.of("lee", "kim")) {
                assertThat(get(user, path).data().toString()).as(user + " " + path).contains(WHY);
            }
            for (String user : List.of("choi", "park")) {
                Answer answer = get(user, path);
                assertThat(answer.status()).isEqualTo(200);
                assertThat(answer.data().toString()).as(user + " " + path).contains("2041-03-06", "2041-03-07").doesNotContain(WHY);
            }
        }

        // Copying someone's days brings the dates and not the reasons, unless the caller may read them.
        assertThat(post("choi", lee + "/days/copy", Map.of("toUserId", "choi")).data().toString()).contains("2041-03-07").doesNotContain(WHY);
        assertThat(get("kim", choi + "/day-history").data().toString()).doesNotContain(WHY);
        assertThat(post("kim", lee + "/days/copy", Map.of("toUserId", "choi")).data().toString()).contains(WHY);
    }
}
