package org.myweb.flowmat.mes.support;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Boots the service against a throwaway Postgres, started once per JVM, with {@link FakeFlowMat} in place of FlowMat. */
@SpringBootTest(properties = {
    "spring.jpa.hibernate.ddl-auto=validate",
    // Never called: FakeFlowMat stands in for the HTTP adapters.
    "flowmat.api.base-url=http://127.0.0.1:9",
})
@AutoConfigureMockMvc
@Import(ServiceTestSupport.FakeFlowMatConfig.class)
public abstract class ServiceTestSupport {

    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");

    static {
        POSTGRES.start();
    }

    @Autowired
    protected FakeFlowMat flowMat;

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
