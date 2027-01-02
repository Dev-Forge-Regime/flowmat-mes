package org.myweb.flowmat.mes.workforce;

import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.myweb.flowmat.mes.support.ServiceTestSupport;

/** The project, the owner and the helper that FlowMat's workforce tests, moved here with their numbers unchanged, rely on. */
abstract class WorkforceTestSupport extends ServiceTestSupport {
    static final String DEMO_PROJECT = "demo-workforce-project";
    static final String DEMO_OWNER = "demo-owner";

    @BeforeEach
    void openDemoProject() {
        flowMat.member(DEMO_PROJECT, DEMO_OWNER, "owner");
    }

    /** A new member's id. */
    String join(String projectId, String role) {
        String id = UUID.randomUUID().toString();
        flowMat.member(projectId, id, role);
        return id;
    }
}
