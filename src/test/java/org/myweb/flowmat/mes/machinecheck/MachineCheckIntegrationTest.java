package org.myweb.flowmat.mes.machinecheck;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.myweb.flowmat.mes.support.IntegrationTestSupport;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;

class MachineCheckIntegrationTest extends IntegrationTestSupport {
    private static final LocalDate TODAY = LocalDate.now(ZoneId.of("Asia/Seoul"));
    private static final Map<String, Object> GUARD = Map.of("question", "안전 덮개");
    private static final Map<String, Object> OIL = Map.of("question", "유압", "measured", true, "unit", "bar", "lowerLimit", 4, "upperLimit", 6);

    @Autowired
    private JdbcTemplate db;
    private String press;

    @BeforeEach
    void aPress() {
        press = machine("Press");
    }

    private String machine(String name) {
        return post("lee", "/api/equipments", Map.of("projectId", project, "equipmentName", name, "equipmentType", "machine")).data()
            .path("equipmentId").asString();
    }

    private Answer saveList(String user, String machine, int version, List<Map<String, Object>> items) {
        return put(user, "/api/machine-checks/" + machine + "/list", Map.of("expectedVersion", version, "items", items));
    }

    /** The list as if it had been there for a year. */
    private JsonNode oldList(String machine) {
        JsonNode list = saveList("lee", machine, 0, List.of(GUARD, OIL)).data();
        db.update("update machine_check_list set effective_from = ? where list_id = ?", TODAY.minusDays(365), list.path("listId").asString());
        return list;
    }

    private static Map<String, Object> sheet(String requestId, LocalDate day, JsonNode list, boolean guard, Object oil) {
        return Map.of("requestId", requestId, "day", day.toString(), "listId", list.path("listId").asString(), "answers", List.of(
            Map.of("itemId", list.path("items").get(0).path("itemId").asString(), "passed", guard),
            Map.of("itemId", list.path("items").get(1).path("itemId").asString(), "value", oil)));
    }

    private Answer check(String user, String machine, Map<String, Object> sheet) {
        return post(user, "/api/machine-checks/" + machine + "/sheets", sheet);
    }

    private JsonNode today() {
        return get("park", "/api/machine-checks?projectId=" + project).data();
    }

    private String stateOf(LocalDate day) {
        JsonNode days = get("park", "/api/machine-checks/" + press + "/month?month=" + YearMonth.from(day)).data().path("days");
        return days.get(day.getDayOfMonth() - 1).path("state").asString();
    }

    private static Map<String, Object> correction(String requestId, Object value, Boolean passed, String reason) {
        Map<String, Object> body = new HashMap<>(Map.of("requestId", requestId, "reason", reason));
        body.put("value", value);
        body.put("passed", passed);
        return body;
    }

    @Test
    void viewersReadAndEditorsWriteAndStrangersSeeNothing() {
        JsonNode list = oldList(press);
        String read = "/api/machine-checks?projectId=" + project;
        String month = "/api/machine-checks/" + press + "/month";
        for (String path : List.of(read, month)) {
            assertThat(get(null, path).status()).isEqualTo(401);
            assertThat(get("stranger", path).status()).isEqualTo(403);
            assertThat(get("park", path).status()).isEqualTo(200);
        }
        assertThat(get(null, "/api/machine-checks/none/month").status()).isEqualTo(401);
        assertThat(get("park", "/api/machine-checks/none/month").status()).isEqualTo(404);
        assertThat(get("park", month + "?month=January").status()).isEqualTo(400);

        Map<String, Object> sheet = sheet("s", TODAY, list, false, 5);
        for (Map.Entry<String, Integer> who : Map.of("park", 403, "stranger", 403).entrySet()) {
            assertThat(saveList(who.getKey(), press, 1, List.of()).status()).isEqualTo(who.getValue());
            assertThat(check(who.getKey(), press, sheet).status()).isEqualTo(who.getValue());
        }
        assertThat(saveList(null, "none", 1, List.of()).status()).isEqualTo(401);
        assertThat(check(null, "none", sheet).status()).isEqualTo(401);
        assertThat(check("lee", "none", sheet).status()).isEqualTo(404);
        String wrong = check("lee", press, sheet).data().path("answers").get(0).path("answerId").asString();
        for (String what : List.of("/corrections", "/fix")) {
            Map<String, Object> body = Map.of("requestId", "c", "passed", true, "reason", "x", "done", "x");
            assertThat(post(null, "/api/machine-check-answers/none" + what, body).status()).isEqualTo(401);
            assertThat(post("lee", "/api/machine-check-answers/none" + what, body).status()).isEqualTo(404);
            assertThat(post("park", "/api/machine-check-answers/" + wrong + what, body).status()).isEqualTo(403);
            assertThat(post("stranger", "/api/machine-check-answers/" + wrong + what, body).status()).isEqualTo(403);
        }
        // Another project of the same person shows none of it.
        flowMat.member("another", "park", "viewer");
        assertThat(get("park", "/api/machine-checks?projectId=another").data().path("wrong")).isEmpty();
    }

    @Test
    void aNewListNeverChangesWhatAnOldDayWasAsked() {
        assertThat(today().path("machines").get(0).path("state").asString()).isEqualTo("none");
        JsonNode first = oldList(press);
        assertThat(today().path("machines").get(0).path("state").asString()).isEqualTo("waiting");
        // Nothing was answered today, so the next list holds from today on.
        JsonNode second = saveList("lee", press, 1, List.of(OIL)).data();
        assertThat(second.path("effectiveFrom").asString()).isEqualTo(TODAY.toString());
        // The same again is no new version, and another from the same start is refused.
        assertThat(saveList("lee", press, 1, List.of(OIL)).data().path("versionNo").asInt()).isEqualTo(2);
        assertThat(saveList("kim", press, 1, List.of(GUARD)).status()).isEqualTo(409);
        assertThat(check("lee", press, sheet("old", TODAY, first, true, 5)).message()).contains("목록이 바뀌었습니다");
        String item = second.path("items").get(0).path("itemId").asString();
        assertThat(check("lee", press, Map.of("requestId", "s", "day", TODAY.toString(), "listId", second.path("listId").asString(),
            "answers", List.of(Map.of("itemId", item, "value", 5)))).status()).isEqualTo(200);
        // Now today is done with the second, and the third waits for tomorrow.
        JsonNode third = saveList("kim", press, 2, List.of(GUARD)).data();
        assertThat(third.path("effectiveFrom").asString()).isEqualTo(TODAY.plusDays(1).toString());
        JsonNode machine = today().path("machines").get(0);
        assertThat(machine.path("list").path("versionNo").asInt()).isEqualTo(2);
        assertThat(machine.path("latest").path("versionNo").asInt()).isEqualTo(3);
        JsonNode month = get("park", "/api/machine-checks/" + press + "/month").data();
        assertThat(month.path("lists").findValuesAsString("versionNo")).contains("2").doesNotContain("3");
        // No questions any more: nothing waits from then on.
        assertThat(saveList("kim", press, 3, List.of()).data().path("items")).isEmpty();
    }

    @Test
    void aListIsRefusedWhenItCannotBeAnswered() {
        assertThat(saveList("lee", press, 0, List.of(Map.of("question", " "))).status()).isEqualTo(400);
        assertThat(saveList("lee", press, 0, List.of(GUARD, GUARD)).status()).isEqualTo(400);
        assertThat(saveList("lee", press, 0, List.of(Map.of("question", "유압", "measured", true))).message()).contains("한계를 하나 이상");
        assertThat(saveList("lee", press, 0, List.of(Map.of("question", "유압", "unit", "bar"))).status()).isEqualTo(400);
        assertThat(saveList("lee", press, 0, List.of(Map.of("question", "유압", "measured", true, "lowerLimit", 6, "upperLimit", 4))).status()).isEqualTo(400);
        assertThat(saveList("lee", press, 0, IntStream.range(0, 21).<Map<String, Object>>mapToObj(i -> Map.of("question", "q" + i)).toList()).status()).isEqualTo(400);
    }

    @Test
    void aCheckIsWrittenOnceOnItsDayAndAMissedDayStaysMissed() throws Exception {
        JsonNode list = oldList(press);
        assertThat(stateOf(TODAY.minusDays(1))).isEqualTo("missed");
        assertThat(check("lee", press, sheet("y", TODAY.minusDays(1), list, true, 5)).message()).contains("나중에 채울 수 없습니다");
        assertThat(check("lee", press, sheet("t", TODAY.plusDays(1), list, true, 5)).status()).isEqualTo(409);
        // Every question, with the kind of answer it takes.
        String guard = list.path("items").get(0).path("itemId").asString();
        for (List<Map<String, Object>> answers : List.<List<Map<String, Object>>>of(List.of(), List.of(Map.of("itemId", guard, "passed", true)),
            List.of(Map.of("itemId", guard, "passed", true), Map.of("itemId", guard, "passed", true)))) {
            assertThat(check("lee", press, Map.of("requestId", "x", "day", TODAY.toString(), "listId", list.path("listId").asString(), "answers", answers))
                .status()).isEqualTo(400);
        }
        assertThat(today().path("machines").get(0).path("missed")).hasSize(7);

        try (var people = Executors.newFixedThreadPool(8)) {
            List<Callable<Integer>> presses = IntStream.range(0, 8)
                .<Callable<Integer>>mapToObj(i -> () -> check("lee", press, sheet("p" + i, TODAY, list, true, 6)).status()).toList();
            List<Integer> answers = new ArrayList<>();
            for (var one : people.invokeAll(presses)) {
                answers.add(one.get());
            }
            assertThat(answers).containsOnlyOnce(200).containsOnly(200, 409);
        }
        assertThat(stateOf(TODAY)).isEqualTo("done");
        assertThat(stateOf(TODAY.minusDays(1))).isEqualTo("missed");

        // Sent again after a lost answer it counts once, also when midnight has passed since.
        String saw = machine("Saw");
        JsonNode other = oldList(saw);
        JsonNode done = check("lee", saw, sheet("saw", TODAY, other, true, 6)).data();
        assertThat(check("lee", saw, sheet("saw", TODAY, other, true, 6.0)).data().path("sheetId")).isEqualTo(done.path("sheetId"));
        assertThat(check("lee", saw, sheet("saw", TODAY, other, false, 6)).status()).isEqualTo(409);
        assertThat(check("kim", saw, sheet("saw", TODAY, other, true, 6)).status()).isEqualTo(409);
        db.update("update machine_check_sheet set check_date = ? where sheet_id = ?", TODAY.minusDays(1), done.path("sheetId").asString());
        assertThat(check("lee", saw, sheet("saw", TODAY.minusDays(1), other, true, 6)).status()).isEqualTo(200);
    }

    @Test
    void whatIsWrongStaysOnTheBoardUntilSomethingWasDone() {
        JsonNode list = oldList(press);
        JsonNode answers = check("lee", press, sheet("s", TODAY, list, false, 6.5)).data().path("answers");
        // The limits decide, and a limit itself is right.
        assertThat(answers.get(1).path("passed").asBoolean()).isFalse();
        assertThat(today().path("wrong")).hasSize(2);
        String guard = answers.get(0).path("answerId").asString();
        String fix = "/api/machine-check-answers/" + guard + "/fix";
        assertThat(post("kim", fix, Map.of("done", " ")).status()).isEqualTo(400);
        assertThat(post("kim", fix, Map.of("done", "덮개를 다시 달았음")).status()).isEqualTo(200);
        assertThat(post("kim", fix, Map.of("done", "덮개를 다시 달았음")).status()).isEqualTo(200);
        assertThat(post("lee", fix, Map.of("done", "다른 말")).message()).contains("kim").contains("덮개를 다시 달았음");
        assertThat(today().path("wrong")).hasSize(1);

        // A wrong answer is corrected beside the first one, which stays with the reason.
        String oil = answers.get(1).path("answerId").asString();
        String correct = "/api/machine-check-answers/" + oil + "/corrections";
        assertThat(post("lee", correct, correction("c", 5.6, null, " ")).status()).isEqualTo(400);
        assertThat(post("lee", correct, correction("c", 6.5, null, "잘못 읽음")).message()).contains("고친 것이 없습니다");
        assertThat(post("lee", correct, correction("c", 5.6, true, "잘못 읽음")).status()).isEqualTo(400);
        JsonNode sheet = post("lee", correct, correction("c", 5.6, null, "잘못 읽음")).data();
        assertThat(sheet.path("answers")).hasSize(3);
        assertThat(sheet.path("answers").get(1).path("value").asDouble()).isEqualTo(6.5);
        assertThat(sheet.path("answers").get(1).path("replaced").asBoolean()).isTrue();
        assertThat(sheet.path("answers").get(2).path("passed").asBoolean()).isTrue();
        assertThat(sheet.path("answers").get(2).path("replaceReason").asString()).isEqualTo("잘못 읽음");
        assertThat(post("lee", correct, correction("c", 5.6, null, "잘못 읽음")).data().path("answers")).hasSize(3);
        assertThat(post("kim", correct, correction("d", 5.7, null, "또")).message()).contains("이미 고친 답");
        assertThat(post("kim", "/api/machine-check-answers/" + oil + "/fix", Map.of("done", "x")).status()).isEqualTo(409);
        assertThat(today().path("wrong")).isEmpty();
        // The first sending is still known by its first answers.
        assertThat(check("lee", press, sheet("s", TODAY, list, false, 6.5)).status()).isEqualTo(200);
    }

    @Test
    void daysWithoutWorkNeedNoCheck() {
        oldList(press);
        LocalDate day = TODAY.minusDays(2);
        // Without shifts nobody can say it was a day off.
        assertThat(stateOf(day)).isEqualTo("missed");
        // A night shift each day but the one before {@code day}: its morning alone would make no work day.
        List<Integer> nights = new ArrayList<>(List.of(1, 2, 3, 4, 5, 6, 7));
        nights.remove((Integer) day.getDayOfWeek().getValue());
        put("lee", "/api/equipments/" + press + "/calendar", Map.of("shifts", List.of(Map.of("shiftStart", "22:00", "shiftEnd", "06:00", "workDays", nights))));
        db.update("update equipment_schedule set effective_from = null where equipment_id = ?", press);
        assertThat(stateOf(day)).isEqualTo("off");
        assertThat(stateOf(TODAY.minusDays(1))).isEqualTo("missed");
        flowMat.holiday(project, TODAY.minusDays(1).toString(), true);
        assertThat(stateOf(TODAY.minusDays(1))).isEqualTo("off");

        // Planned maintenance over the whole of a day, and a machine out of use until yesterday.
        LocalDate earlier = TODAY.minusDays(3);
        assertThat(stateOf(earlier)).isEqualTo("missed");
        assertThat(post("lee", "/api/equipments/" + press + "/downtimes", Map.of("downtimeType", "maintenance", "startsAt", earlier + "T00:00:00+09:00",
            "endsAt", earlier.plusDays(1) + "T00:00:00+09:00")).message()).isEmpty();
        assertThat(stateOf(earlier)).isEqualTo("off");
        assertThat(stateOf(TODAY.minusDays(4))).isEqualTo("missed");
        db.update("""
            insert into equipment_status_history(equipment_status_history_id, equipment_id, previous_status, equipment_status, changed_by, changed_at)
            values (?, ?, 'maintenance', 'active', 'lee', now() - interval '1 day')""", UUID.randomUUID().toString(), press);
        assertThat(stateOf(TODAY.minusDays(4))).isEqualTo("off");
        assertThat(stateOf(TODAY)).isEqualTo("waiting");
    }
}
