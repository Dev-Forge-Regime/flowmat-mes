package org.myweb.flowmat.mes.support;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Boots the service against a throwaway Postgres, started once per JVM, with {@link FakeFlowMat} in place of FlowMat. Each test
 * has a project of its own with an owner (kim), an editor (lee) and a viewer (park).
 */
@SpringBootTest(properties = {
    "spring.jpa.hibernate.ddl-auto=validate",
    // Never called: FakeFlowMat stands in for the HTTP adapters.
    "flowmat.api.base-url=http://127.0.0.1:9",
})
@AutoConfigureMockMvc
@Import(IntegrationTestSupport.FakeFlowMatConfig.class)
public abstract class IntegrationTestSupport {

    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");

    static {
        POSTGRES.start();
    }

    @Autowired
    protected FakeFlowMat flowMat;
    @Autowired
    private MockMvc mvc;
    @Autowired
    private JsonMapper json;
    protected String project;

    @BeforeEach
    void openProject() {
        project = UUID.randomUUID().toString();
        flowMat.member(project, "kim", "owner");
        flowMat.member(project, "lee", "editor");
        flowMat.member(project, "park", "viewer");
    }

    /** An answer: its status, and its data or its message. */
    public record Answer(int status, JsonNode data, String message) {
    }

    protected Answer get(String user, String path) {
        return send(HttpMethod.GET, user, path, null);
    }

    protected Answer post(String user, String path, Object body) {
        return send(HttpMethod.POST, user, path, body);
    }

    protected Answer put(String user, String path, Object body) {
        return send(HttpMethod.PUT, user, path, body);
    }

    protected Answer delete(String user, String path) {
        return send(HttpMethod.DELETE, user, path, null);
    }

    protected Answer send(HttpMethod method, String user, String path, Object body) {
        try {
            MockHttpServletRequestBuilder request = request(method, URI.create(path));
            if (user != null) {
                request.header("Authorization", "Bearer " + user);
            }
            if (body != null) {
                request.contentType(MediaType.APPLICATION_JSON).content(body instanceof String text ? text : json.writeValueAsString(body));
            }
            MockHttpServletResponse response = mvc.perform(request).andReturn().getResponse();
            JsonNode envelope = json.readTree(response.getContentAsString(StandardCharsets.UTF_8));
            return new Answer(response.getStatus(), envelope.path("data"), envelope.path("message").asString(""));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /** A local item's id. */
    protected String item(String code) {
        Answer added = post("lee", "/api/items", Map.of("projectId", project, "itemCode", code, "itemName", code + " name",
            "unitCode", "EA"));
        if (added.status() != 200) {
            throw new IllegalStateException(added.message());
        }
        return added.data().path("itemId").asString();
    }

    /** One fake stands for sign-in, project access and the item source. */
    @TestConfiguration
    static class FakeFlowMatConfig {
        @Bean
        @Primary
        FakeFlowMat fakeFlowMat() {
            return new FakeFlowMat();
        }
    }
}
