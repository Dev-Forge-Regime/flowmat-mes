package org.myweb.flowmat.mes.quality;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Inspections, defects and nonconformities a page at a time (ADR-103), and their whole lists with the conditions in
 * the query, against the whole lists sorted out here, in a project of its own.
 */
@AutoConfigureMockMvc
class QualitySearchIntegrationTest extends QualityTestSupport {

    private static final int ROWS = 230;
    /** Each list, its id and its time. */
    private static final Map<String, String[]> LISTS = Map.of("/api/quality-inspections", new String[] {"inspectionId", "inspectedAt"},
        "/api/defects", new String[] {"defectLogId", "loggedAt"}, "/api/nonconformities", new String[] {"nonconformityId", "raisedAt"});

    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper mapper;
    @Autowired private JdbcTemplate jdbc;

    private String project;

    /**
     * Items 0 to 4, a LOT for each, and two jobs. 230 inspections, defects and nonconformities, ten to an instant,
     * over the items, jobs and LOTs in turn, some about no job or LOT, in every status and disposition; the defects of the first 100
     * nonconformities that are not cancelled are linked to them.
     */
    @BeforeEach
    void records() {
        project = "prj-" + UUID.randomUUID().toString().substring(0, 12);
        flowMat.member(project, DEMO_OWNER, "owner");
        flowMat.zone(project, "UTC");
        run("""
            insert into item(item_id, project_id, item_code, item_name, unit_code, lot_managed, active, source, version, created_by, created_at)
            select '{p}-i' || g, '{p}', 'CODE_' || g, 'Flour ' || g || '%', 'kg', true, true, 'local', 0, 'demo-owner', now() from generate_series(0, 4) g
            """);
        run("""
            insert into routing(routing_id, project_id, item_id, last_revision_no, created_by, created_at) values ('{p}-r', '{p}', '{p}-i0', 1, 'x', now());
            insert into routing_revision(routing_revision_id, routing_id, revision_no, revision_status, base_quantity, version, created_by, created_at)
            values ('{p}-r', '{p}-r', 1, 'draft', 1, 0, 'x', now());
            insert into job(job_id, project_id, job_no, item_id, routing_revision_id, target_quantity, work_date, job_status, request_id, created_by, created_at)
            select '{p}-r' || g, '{p}', g + 1, '{p}-i0', '{p}-r', 5, current_date, 'open', 'r' || g, 'x', now() from generate_series(0, 1) g
            """);
        run("""
            insert into quality_inspection(inspection_id, project_id, item_id, lot_id, lot_no, job_id, inspection_type, result_status, inspected_at)
            select '{p}-q' || g, '{p}', '{p}-i' || g % 5, case when g % 3 <> 0 then '{p}-l' || g % 5 end, case when g % 3 <> 0 then 'Batch-' || g % 5 end, case when g % 4 < 2 then '{p}-r' || g % 4 end,
                'Moisture', case when g % 7 = 0 then 'fail' else 'pass' end, {at} from generate_series(1, 230) g
            """);
        run("""
            insert into defect_log(defect_log_id, project_id, item_id, lot_id, lot_no, job_id, defect_type, quantity, resolved_yn, logged_at, logged_by)
            select '{p}-d' || g, '{p}', '{p}-i' || g % 5, case when g % 3 <> 0 then '{p}-l' || g % 5 end, case when g % 3 <> 0 then 'Batch-' || g % 5 end, case when g % 4 < 2 then '{p}-r' || g % 4 end,
                'Crack', g, case when g % 5 = 0 then null when g % 2 = 0 then 'Y' else 'N' end, {at}, 'demo-owner' from generate_series(1, 230) g
            """);
        run("""
            insert into nonconformity(nonconformity_id, project_id, ncr_no, title, severity, status, item_id, lot_id, lot_no, job_id, disposition,
                raised_by, raised_at, closed_by, closed_at)
            select '{p}-n' || g, '{p}', 'NCR-' || lpad(g::text, 4, '0'), case when g % 10 = 0 then 'Sour_100%' else 'Crack ' || g end, 'minor', status,
                case when g % 6 <> 0 then '{p}-i' || g % 5 end, case when g % 3 = 1 then '{p}-l' || g % 5 end, case when g % 3 = 1 then 'Batch-' || g % 5 end, case when g % 4 < 2 then '{p}-r' || g % 4 end,
                (array['pending', 'rework', 'return_to_supplier'])[1 + g / 3 % 3], 'demo-owner', {at}, 'demo-owner', case when status <> 'open' then {at} end
            from generate_series(1, 230) g, lateral (select (array['open', 'closed', 'cancelled'])[1 + g % 3] status) s
            """);
        run("insert into nonconformity_defect(nonconformity_defect_id, nonconformity_id, defect_log_id) select '{p}-x' || g, '{p}-n' || g, '{p}-d' || g from generate_series(1, 100) g where g % 3 <> 2");
    }

    @Test
    void pagesGiveEveryRowOnceNewestFirst() throws Exception {
        for (var list : LISTS.entrySet()) {
            List<JsonNode> whole = rows(list.getKey());
            String id = list.getValue()[0];
            Comparator<JsonNode> newestFirst = Comparator.comparing((JsonNode one) -> time(one, list.getValue()[1])).thenComparing(one -> one.path(id).asString(""))
                .reversed();
            assertThat(whole).as(list.getKey()).hasSize(ROWS).isSortedAccordingTo(Comparator.comparing((JsonNode one) -> time(one, list.getValue()[1])).reversed());
            // Rows of one instant go by the id; the whole list leaves them in any order.
            assertThat(walk(list.getKey(), "limit", "7")).as(list.getKey()).containsExactlyElementsOf(whole.stream().sorted(newestFirst).toList());
            assertThat(data(list.getKey() + "/search").path("items")).hasSize(100);
        }
    }

    @Test
    void theDatabaseFiltersTheWholeListsAsTheServerDid() throws Exception {
        for (String path : List.of("/api/quality-inspections", "/api/defects")) {
            same(path, one -> one.path("jobId").asString("").equals(project + "-r1"), "jobId", project + "-r1");
            same(path, one -> one.path("lotId").asString("").equals(project + "-l2"), "lotId", " " + project + "-l2 ");
            same(path, one -> one.path("itemId").asString("").equals(project + "-i3"), "itemId", project + "-i3");
            same(path, one -> one.path("itemId").asString("").equals(project + "-i1") && one.path("jobId").asString("").equals(project + "-r0"),
                "itemId", project + "-i1", "jobId", project + "-r0");
        }
        same("/api/defects", one -> !one.path("resolved").asBoolean(), "openOnly", "true");
        same("/api/nonconformities", one -> one.path("status").asString("").equals("closed"), "status", "closed");
        same("/api/nonconformities", one -> one.path("status").asString("").equals("open") && one.path("disposition").asString("").equals("return_to_supplier"),
            "status", "open", "disposition", "return_to_supplier");
        same("/api/nonconformities", one -> one.path("jobId").asString("").equals(project + "-r1"), "jobId", project + "-r1");
    }

    @Test
    void thePagesFindAndFilter() throws Exception {
        found("/api/quality-inspections", one -> !time(one, "inspectedAt").isBefore(OffsetDateTime.parse("2026-01-01T10:00:00Z")), "from", "2026-01-01T19:00:00+09:00");
        found("/api/defects", one -> !time(one, "loggedAt").isBefore(OffsetDateTime.parse("2026-01-01T10:00:00Z")), "from", "2026-01-01T10:00:00Z");

        found("/api/nonconformities", one -> one.path("status").asString("").equals("cancelled"), "status", "cancelled");
        found("/api/nonconformities", one -> one.path("title").asString("").equals("Sour_100%"), "q", "r_100%");
        found("/api/nonconformities", one -> one.path("lotNo").asString("").equals("Batch-2") && one.path("status").asString("").equals("closed"), "q", "batch-2", "status", "closed");
        found("/api/nonconformities", one -> one.path("itemCode").asString("").equals("CODE_4"), "q", "flour 4%");
        found("/api/nonconformities", one -> one.path("ncrNo").asString("").startsWith("NCR-022"), "q", "ncr-022");
        assertThat(walk("/api/nonconformities", "q", "batch%2")).isEmpty();

    }

    @Test
    void theSummaryAndTheDefectLinksOfARunOrLotAreParts() throws Exception {
        OffsetDateTime from = OffsetDateTime.parse("2026-01-01T05:00:00Z");
        OffsetDateTime to = OffsetDateTime.parse("2026-01-01T15:00:00Z");
        Predicate<OffsetDateTime> within = at -> !at.isBefore(from) && at.isBefore(to);
        List<JsonNode> inspections = rows("/api/quality-inspections").stream().filter(one -> within.test(time(one, "inspectedAt"))).toList();
        List<JsonNode> defects = rows("/api/defects").stream().filter(one -> within.test(time(one, "loggedAt"))).toList();
        JsonNode summary = data("/api/quality/summary", "from", from.toString(), "to", to.toString());
        assertThat(summary.path("inspections").asInt()).isEqualTo(inspections.size()).isEqualTo(100);
        assertThat(summary.path("failed").asLong()).isEqualTo(inspections.stream().filter(one -> one.path("resultStatus").asString("").equals("fail")).count());
        assertThat(summary.path("openDefects").asLong()).isEqualTo(defects.stream().filter(one -> !one.path("resolved").asBoolean()).count());
        assertThat(data("/api/quality/summary").path("inspections").asInt()).isEqualTo(ROWS);

        List<JsonNode> links = rows("/api/nonconformities/defect-links");
        assertThat(links).hasSize(67);
        for (String field : List.of("jobId", "lotId")) {
            String about = project + (field.equals("lotId") ? "-l1" : "-r1");
            List<String> theirs = rows("/api/defects", field, about).stream().map(one -> one.path("defectLogId").asString("")).toList();
            assertThat(rows("/api/nonconformities/defect-links", field, about)).as(field).hasSizeBetween(5, 40).containsExactlyElementsOf(
                links.stream().filter(one -> theirs.contains(one.path("defectLogId").asString(""))).toList());
        }
    }

    @Test
    void badRequestsAndOutsidersAreRefused() throws Exception {
        for (String list : LISTS.keySet()) {
            String path = list + "/search";
            assertThat(status(request(path), "outsider")).as(path).isEqualTo(403);
            assertThat(status(get(path), DEMO_OWNER)).as(path).isEqualTo(400);
            for (String[] bad : new String[][] {{"limit", "501"}, {"cursor", "nonsense"}}) {
                assertThat(status(request(path, bad), DEMO_OWNER)).as(path + " " + bad[0]).isEqualTo(400);
            }
        }
        for (String path : List.of("/api/nonconformities/search")) {
            assertThat(status(request(path, "status", "lost"), DEMO_OWNER)).as(path).isEqualTo(400);
            assertThat(status(request(path, "q", "a\0b"), DEMO_OWNER)).as(path).isEqualTo(400);
        }
        for (String path : List.of("/api/quality-inspections/search", "/api/defects/search", "/api/quality/summary")) {
            assertThat(status(request(path, "from", "+12026-01-01T00:00:00Z"), DEMO_OWNER)).as(path).isEqualTo(400);
        }
        for (String list : LISTS.keySet()) {
            assertThat(status(request(list, "jobId", "a\0b"), DEMO_OWNER)).as(list).isEqualTo(400);
        }
        assertThat(status(request("/api/nonconformities/defect-links", "lotId", "a\0b"), DEMO_OWNER)).isEqualTo(400);
    }

    /** The whole list with a condition is what the whole list without it holds of it. */
    private void same(String path, Predicate<JsonNode> kept, String... params) throws Exception {
        assertThat(rows(path, params)).as(path + " " + String.join(" ", params)).hasSizeBetween(5, 200)
            .containsExactlyInAnyOrderElementsOf(rows(path).stream().filter(kept).toList());
    }

    private void found(String path, Predicate<JsonNode> kept, String... params) throws Exception {
        List<JsonNode> expected = rows(path).stream().filter(kept).toList();
        List<String> asked = new ArrayList<>(List.of(params));
        asked.addAll(List.of("limit", "9"));
        assertThat(walk(path, asked.toArray(String[]::new))).as(path + " " + String.join(" ", params)).isNotEmpty().containsExactlyInAnyOrderElementsOf(expected);
    }

    private static OffsetDateTime time(JsonNode one, String field) {
        return OffsetDateTime.parse(one.path(field).asString(""));
    }

    private void run(String sql) {
        jdbc.execute(sql.replace("{p}", project).replace("{at}", "timestamptz '2026-01-01 00:00Z' + (g / 10) * interval '1 hour'"));
    }

    /** Every row of the search from the first page to the last. */
    private List<JsonNode> walk(String path, String... params) throws Exception {
        List<JsonNode> found = new ArrayList<>();
        String cursor = null;
        do {
            List<String> asked = new ArrayList<>(List.of(params));
            if (cursor != null) {
                asked.addAll(List.of("cursor", cursor));
            }
            JsonNode page = data(path + "/search", asked.toArray(String[]::new));
            page.path("items").forEach(found::add);
            cursor = page.path("nextCursor").isNull() ? null : page.path("nextCursor").asString("");
            assertThat(found).hasSizeLessThanOrEqualTo(ROWS);
        } while (cursor != null);
        return found;
    }

    private List<JsonNode> rows(String path, String... params) throws Exception {
        return StreamSupport.stream(data(path, params).spliterator(), false).toList();
    }

    private JsonNode data(String path, String... params) throws Exception {
        var response = mvc.perform(request(path, params).header("Authorization", "Bearer " + DEMO_OWNER)).andReturn().getResponse();
        assertThat(response.getStatus()).as(path + " " + response.getContentAsString()).isEqualTo(200);
        return mapper.readTree(response.getContentAsString(StandardCharsets.UTF_8)).path("data");
    }

    private int status(MockHttpServletRequestBuilder request, String user) throws Exception {
        return mvc.perform(request.header("Authorization", "Bearer " + user)).andReturn().getResponse().getStatus();
    }

    private MockHttpServletRequestBuilder request(String path, String... params) {
        MockHttpServletRequestBuilder request = get(path).param("projectId", project);
        for (int i = 0; i < params.length; i += 2) {
            request.param(params[i], params[i + 1]);
        }
        return request;
    }
}
