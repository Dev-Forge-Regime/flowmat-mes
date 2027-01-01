package org.myweb.flowmat.mes.routing;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import lombok.Getter;
import lombok.Setter;

/** One revision of a routing. Once approved only its period can end earlier and it can be retired; a change is a new revision. */
@Getter
@Setter
@Entity
public class RoutingRevision {
    @Id
    private String routingRevisionId;
    private String routingId;
    private int revisionNo;
    private RoutingStatus revisionStatus;
    /** What the steps' run times and materials make, in the item's unit. */
    private BigDecimal baseQuantity;
    /** Inclusive days; a missing end is open. */
    private LocalDate effectiveFrom;
    private LocalDate effectiveTo;
    private String note;
    /** The FlowMat workflow revision it was published from, by value; null when written here. */
    private String sourceWorkflowRevisionId;
    private String approvedBy;
    private OffsetDateTime approvedAt;
    private String retiredBy;
    private OffsetDateTime retiredAt;
    private String retireReason;
    private long version;
    private String createdBy;
    private OffsetDateTime createdAt;
    private String updatedBy;
    private OffsetDateTime updatedAt;

    boolean overlaps(RoutingRevision other) {
        return startsBy(other.effectiveTo) && other.startsBy(effectiveTo);
    }

    public boolean covers(LocalDate day) {
        return startsBy(day) && (effectiveTo == null || !effectiveTo.isBefore(day));
    }

    /** Starts on or before the day; a missing start is before every day and a missing day is after every start. */
    private boolean startsBy(LocalDate day) {
        return effectiveFrom == null || day == null || !effectiveFrom.isAfter(day);
    }

    /** Such as {@code 2027-01-01 ~ 계속}. */
    String period() {
        return (effectiveFrom == null ? "처음" : effectiveFrom.toString()) + " ~ " + (effectiveTo == null ? "계속" : effectiveTo.toString());
    }
}
