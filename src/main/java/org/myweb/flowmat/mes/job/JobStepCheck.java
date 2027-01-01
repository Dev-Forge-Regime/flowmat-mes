package org.myweb.flowmat.mes.job;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import lombok.Getter;
import lombok.Setter;

/** What was found at one check of a step. Never changed; the last one of a check counts. */
@Getter
@Setter
@Entity
public class JobStepCheck {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long jobStepCheckId;
    private String jobStepId;
    private String routingStepCheckId;
    private String requestId;
    private BigDecimal measuredValue;
    private boolean passed;
    private String note;
    private String userId;
    private OffsetDateTime happenedAt;
}
