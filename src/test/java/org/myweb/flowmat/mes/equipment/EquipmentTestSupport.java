package org.myweb.flowmat.mes.equipment;

import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeEach;
import org.myweb.flowmat.mes.support.ServiceTestSupport;
import org.springframework.jdbc.core.JdbcTemplate;

/** The project, the owner and the helper that FlowMat's equipment tests, moved here with their numbers unchanged, rely on. */
abstract class EquipmentTestSupport extends ServiceTestSupport {
    static final String DEMO_PROJECT = "demo-project";
    static final String DEMO_OWNER = "demo-owner";

    @BeforeEach
    void openDemoProject() {
        flowMat.member(DEMO_PROJECT, DEMO_OWNER, "owner");
    }

    /** Waits until the request is blocked by the database session, or has finished. */
    static final class DatabaseContention {
        static void awaitWaitingOrDone(JdbcTemplate jdbc, Future<?> request, Integer blocker) throws InterruptedException {
            long until = System.nanoTime() + 10_000_000_000L;
            while (!request.isDone() && System.nanoTime() < until) {
                if (jdbc.queryForObject("select count(*) from pg_stat_activity where ? = any(pg_blocking_pids(pid))", Integer.class, blocker) > 0) {
                    return;
                }
                Thread.sleep(20);
            }
        }
    }
}
