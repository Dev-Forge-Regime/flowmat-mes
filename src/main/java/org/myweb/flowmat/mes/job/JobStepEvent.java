package org.myweb.flowmat.mes.job;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import lombok.Getter;
import lombok.Setter;

/** One press of a button on a step. Never changed. */
@Getter
@Setter
@Entity
public class JobStepEvent {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long jobStepEventId;
    private String jobStepId;
    private String requestId;
    private String eventKind;
    private BigDecimal goodQuantity;
    private BigDecimal defectQuantity;
    private String reasonId;
    private String userId;
    private OffsetDateTime happenedAt;
}
