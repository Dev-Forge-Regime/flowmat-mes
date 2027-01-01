package org.myweb.flowmat.mes.job;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.OffsetDateTime;
import lombok.Getter;
import lombok.Setter;

/** Where a job is on one routing step. */
@Getter
@Setter
@Entity
public class JobStep {
    static final String READY = "ready";
    static final String RUNNING = "running";
    static final String PAUSED = "paused";
    static final String DONE = "done";

    @Id
    private String jobStepId;
    private String jobId;
    private String routingStepId;
    private int stepNo;
    private String stepStatus;
    private BigDecimal goodQuantity;
    private BigDecimal defectQuantity;
    /** Time worked up to {@link #runningSince}. */
    private long workedSeconds;
    private OffsetDateTime runningSince;
    private String lastUserId;

    long workedSecondsAt(OffsetDateTime now) {
        return workedSeconds + (runningSince == null ? 0 : Math.max(0, Duration.between(runningSince, now).toSeconds()));
    }

    void run(OffsetDateTime now) {
        stepStatus = RUNNING;
        runningSince = now;
    }

    void stop(String status, OffsetDateTime now) {
        workedSeconds = workedSecondsAt(now);
        runningSince = null;
        stepStatus = status;
    }
}
