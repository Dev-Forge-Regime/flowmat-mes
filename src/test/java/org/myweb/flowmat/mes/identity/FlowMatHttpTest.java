package org.myweb.flowmat.mes.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.myweb.flowmat.mes.global.BusinessException;
import org.myweb.flowmat.mes.global.ErrorCode;
import org.myweb.flowmat.mes.identity.flowmat.FlowMatClient;
import org.myweb.flowmat.mes.identity.flowmat.FlowMatIdentity;
import org.myweb.flowmat.mes.item.ItemSource.SourceItem;
import org.myweb.flowmat.mes.item.flowmat.FlowMatItemSource;
import org.myweb.flowmat.mes.lot.FlowMatLotSource;
import org.myweb.flowmat.mes.lot.FlowMatLotStock;
import org.myweb.flowmat.mes.lot.LotSource.Lot;
import org.myweb.flowmat.mes.project.FlowMatProjectCalendar;
import org.myweb.flowmat.mes.project.FlowMatProjectMembers;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.client.RestClient;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import tools.jackson.databind.json.JsonMapper;

/** The adapters against a stand-in that answers as FlowMat's API does ({@code {success, data, message}}). */
class FlowMatHttpTest {
    private final Map<String, Reply> replies = new ConcurrentHashMap<>();
    private final List<String> asked = new CopyOnWriteArrayList<>();
    private final List<String> tokens = new CopyOnWriteArrayList<>();
    private HttpServer server;
    private FlowMatClient client;
    private FlowMatIdentity identity;

    record Reply(int status, String body) {
    }

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", this::answer);
        server.start();
        client = new FlowMatClient(RestClient.builder(), new JsonMapper(), "http://127.0.0.1:" + server.getAddress().getPort(),
            Duration.ofSeconds(1), Duration.ofSeconds(2));
        identity = new FlowMatIdentity(client, new FlowMatProjectMembers(client));
        signIn("Bearer token-of-kim");
        replies.put("/users/me", ok("{\"userId\":\"kim\"}"));
        replies.put("/projects/p1/edition", ok("{\"erp\":false,\"mes\":true,\"flow\":true}"));
        role("editor");
    }

    @AfterEach
    void stop() {
        server.stop(0);
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    void flowMatIsAskedOnceForARequestAsTheCaller() {
        identity.requireWrite("p1");
        identity.requireWrite("p1");
        identity.requireRead("p1");
        assertThat(identity.requireUserId()).isEqualTo("kim");
        assertThat(asked).containsExactly("/projects/p1/edition", "/users/me", "/project-members?projectId=p1");
        assertThat(tokens).containsOnly("Bearer token-of-kim");
    }

    @Test
    void rolesDecide() {
        assertThat(refusal(() -> identity.requireOwner("p1"))).isEqualTo(ErrorCode.FORBIDDEN);
        newRequest("viewer");
        identity.requireRead("p1");
        assertThat(refusal(() -> identity.requireWrite("p1"))).isEqualTo(ErrorCode.FORBIDDEN);
        newRequest("owner");
        assertThatCode(() -> identity.requireOwner("p1")).doesNotThrowAnyException();
    }

    @Test
    void aProjectWithoutMesIsRefused() {
        replies.put("/projects/p1/edition", ok("{\"erp\":true,\"mes\":false,\"flow\":true}"));
        assertThat(refusal(() -> identity.requireRead("p1"))).isEqualTo(ErrorCode.FORBIDDEN);
    }

    @Test
    void refusalsAndFailuresComeBack() {
        replies.put("/projects/p2/edition", new Reply(403, "{\"message\":\"Not a member.\"}"));
        replies.put("/projects/p4/edition", new Reply(500, "{}"));
        replies.put("/projects/p5/edition", new Reply(200, "<html>a proxy</html>"));
        assertThat(refusal(() -> identity.requireRead("p2"))).isEqualTo(ErrorCode.FORBIDDEN);
        assertThat(refusal(() -> identity.requireRead("p3"))).isEqualTo(ErrorCode.NOT_FOUND);
        assertThat(refusal(() -> identity.requireRead("p4"))).isEqualTo(ErrorCode.BAD_GATEWAY);
        assertThat(refusal(() -> identity.requireRead("p5"))).isEqualTo(ErrorCode.BAD_GATEWAY);
        replies.put("/users/me", new Reply(401, "{}"));
        assertThat(refusal(identity::requireUserId)).isEqualTo(ErrorCode.UNAUTHORIZED);
        server.stop(0);
        assertThat(refusal(() -> identity.requireRead("p1"))).isEqualTo(ErrorCode.BAD_GATEWAY);
    }

    @Test
    void withoutASignInNothingIsAsked() {
        signIn(null);
        assertThat(refusal(() -> identity.requireRead("p1"))).isEqualTo(ErrorCode.UNAUTHORIZED);
        assertThat(asked).isEmpty();
    }

    @Test
    void itemsComeWithTheirUnitCodes() {
        replies.put("/units?includeInactive=true", ok("[{\"unitId\":\"u1\",\"unitCode\":\"kg\"}]"));
        replies.put("/items?projectId=p1", ok("[{\"itemId\":\"i1\",\"itemCode\":\"A\",\"itemName\":\"밀가루\",\"unitId\":\"u1\","
            + "\"itemStatus\":\"active\",\"lotManageYn\":\"Y\",\"unitCost\":12.5},{\"itemId\":\"i2\",\"itemCode\":\"B\",\"itemName\":\"소금\","
            + "\"unitId\":null,\"itemStatus\":\"inactive\",\"lotManageYn\":\"N\"}]"));
        assertThat(new FlowMatItemSource(client).items("p1")).containsExactly(new SourceItem("i1", "A", "밀가루", "kg", true, true),
            new SourceItem("i2", "B", "소금", "", false, false));
    }

    @Test
    void zoneAndHolidaysAreAskedOnceAndAnUnreadableOneIsNotGuessed() {
        FlowMatProjectCalendar calendar = new FlowMatProjectCalendar(client, ZoneId.of("Asia/Seoul"));
        replies.put("/projects/p1", ok("{\"timeZone\":\"Asia/Tokyo\"}"));
        replies.put("/holidays?projectId=p1", ok("[{\"date\":\"2027-03-01\"},{\"date\":\"2027-05-05\"}]"));
        calendar.prepareDays("p1");
        assertThat(calendar.zone("p1")).isEqualTo(ZoneId.of("Asia/Tokyo"));
        assertThat(calendar.holidays("p1", LocalDate.parse("2027-03-01"), LocalDate.parse("2027-05-04")))
            .containsExactly(LocalDate.parse("2027-03-01"));
        assertThat(asked).hasSize(2);

        replies.put("/projects/p2", ok("{\"timeZone\":null}"));
        replies.put("/holidays?projectId=p2", ok("[{\"date\":\"soon\"}]"));
        assertThat(calendar.zone("p2")).isEqualTo(ZoneId.of("Asia/Seoul"));
        assertThat(refusal(() -> calendar.holidays("p2", LocalDate.MIN, LocalDate.MAX))).isEqualTo(ErrorCode.BAD_GATEWAY);
    }

    @Test
    void membersAreAskedOnceWithTheOwnerFirst() {
        replies.put("/project-members?projectId=p1", ok("[{\"userId\":\"kim\",\"projectRole\":\"editor\",\"memberStatus\":\"active\"},"
            + "{\"userId\":\"lee\",\"projectRole\":\"OWNER\"},{\"userId\":\"park\",\"projectRole\":\"viewer\",\"memberStatus\":\"removed\"}]"));
        FlowMatProjectMembers members = new FlowMatProjectMembers(client);
        members.prepareMembers("p1");
        assertThat(members.readers("p1")).containsExactly("lee", "kim");
        assertThat(members.ownerOf("p1")).isEqualTo("lee");
        assertThat(members.canRead("p1", "kim")).isTrue();
        assertThat(members.canRead("p1", "park")).isFalse();
        assertThat(asked).containsExactly("/project-members?projectId=p1");
    }

    @Test
    void aLotIsAskedOnceAndOnlyTheProjectsOwnIsFound() {
        replies.put("/lots/l1", ok("{\"lotId\":\"l1\",\"projectId\":\"p1\",\"itemId\":\"i1\",\"lotNo\":\"L-1\",\"lotStatus\":\"available\"}"));
        replies.put("/lots/l2", new Reply(403, "{}"));
        replies.put("/lots/l3", new Reply(500, "{}"));
        FlowMatLotSource lots = new FlowMatLotSource(client);
        assertThat(lots.findProjectLot("p1", "l1")).contains(new Lot("l1", "i1", "L-1", "available"));
        assertThat(lots.findProjectLot("p2", "l1")).isEmpty();
        assertThat(lots.findProjectLot("p1", "l2")).isEmpty();
        assertThat(lots.findProjectLot("p1", "none")).isEmpty();
        assertThat(refusal(() -> lots.findProjectLot("p1", "l3"))).isEqualTo(ErrorCode.BAD_GATEWAY);
        assertThat(asked).containsExactly("/lots/l1", "/lots/l2", "/lots/none", "/lots/l3");
    }

    @Test
    void aHoldIsSentAsTheCallerAndARefusalSaysWhy() {
        replies.put("/inventories?projectId=p1&itemId=i1", ok("[{\"inventoryId\":\"s1\",\"lotId\":\"l2\"},{\"inventoryId\":\"s2\",\"lotId\":\"l1\"},{\"inventoryId\":\"s3\",\"lotId\":null}]"));
        FlowMatLotStock stock = new FlowMatLotStock(client);
        assertThat(stock.records("p1", "i1", "l1")).containsExactly("s2");
        replies.put("/inventory-transactions", ok("{}"));
        stock.quarantine("s2", "r", "q", "note");
        assertThat(tokens).containsOnly("Bearer token-of-kim");
        replies.put("/inventory-transactions", new Reply(409, "{\"message\":\"This stock is already quarantined.\"}"));
        assertThat(catchThrowableOfType(BusinessException.class, () -> stock.quarantine("s2", "r", "q", "note")))
            .hasMessage("This stock is already quarantined.").extracting(BusinessException::getErrorCode).isEqualTo(ErrorCode.CONFLICT);
        replies.put("/inventory-transactions", new Reply(500, "{}"));
        assertThat(refusal(() -> stock.quarantine("s2", "r", "q", "note"))).isEqualTo(ErrorCode.BAD_GATEWAY);
    }

    private void newRequest(String role) {
        role(role);
        signIn("Bearer token-of-kim");
    }

    private void role(String role) {
        replies.put("/project-members?projectId=p1", ok("[{\"userId\":\"lee\",\"projectRole\":\"owner\"},{\"userId\":\"kim\",\"projectRole\":\""
            + role + "\"}]"));
    }

    private static void signIn(String authorization) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        if (authorization != null) {
            request.addHeader("Authorization", authorization);
        }
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
    }

    private static Reply ok(String data) {
        return new Reply(200, "{\"success\":true,\"data\":" + data + ",\"message\":null}");
    }

    private static ErrorCode refusal(Runnable call) {
        return catchThrowableOfType(BusinessException.class, call::run).getErrorCode();
    }

    private void answer(HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().toString();
        asked.add(path);
        tokens.add(String.valueOf(exchange.getRequestHeaders().getFirst("Authorization")));
        Reply reply = replies.getOrDefault(path, new Reply(404, "{\"success\":false}"));
        byte[] body = reply.body().getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(reply.status(), body.length);
        exchange.getResponseBody().write(body);
        exchange.close();
    }
}
