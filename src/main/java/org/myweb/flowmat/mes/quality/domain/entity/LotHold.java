package org.myweb.flowmat.mes.quality.domain.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import java.time.OffsetDateTime;
import lombok.Getter;
import lombok.Setter;

/** A failed inspection's request to FlowMat to hold its LOT (docs/quality.md "Holding a LOT"). */
@Getter
@Setter
@Entity
public class LotHold {
    /** Not known to have arrived. */
    public static final String WAITING = "waiting";
    public static final String HELD = "held";
    /** FlowMat said no; {@link #message} says why. */
    public static final String REFUSED = "refused";

    @Id
    private String holdId;
    private String projectId;
    private String inspectionId;
    private String lotId;
    private String lotNo;
    private String itemId;
    private String inventoryId;
    private String holdStatus;
    private String message;
    private String requestedBy;
    private OffsetDateTime requestedAt;
    private String answeredBy;
    private OffsetDateTime answeredAt;
}
