package org.myweb.flowmat.mes.job;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import lombok.Getter;
import lombok.Setter;

/** One item to make on a day, by the routing revision approved for that day. */
@Getter
@Setter
@Entity
public class Job {
    static final String OPEN = "open";
    static final String DONE = "done";
    static final String CANCELLED = "cancelled";

    @Id
    private String jobId;
    private String projectId;
    private int jobNo;
    private String itemId;
    private String routingRevisionId;
    private BigDecimal targetQuantity;
    private LocalDate workDate;
    private String note;
    private String jobStatus;
    private OffsetDateTime finishedAt;
    private String cancelledBy;
    private OffsetDateTime cancelledAt;
    private String cancelReason;
    private String requestId;
    private String createdBy;
    private OffsetDateTime createdAt;
}
