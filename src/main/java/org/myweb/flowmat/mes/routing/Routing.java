package org.myweb.flowmat.mes.routing;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import java.time.OffsetDateTime;
import lombok.Getter;
import lombok.Setter;

/** How one item is made. What it says is in its revisions. */
@Getter
@Setter
@Entity
public class Routing {
    @Id
    private String routingId;
    private String projectId;
    private String itemId;
    /** The highest revision number given out; a deleted draft's number is not used again. */
    private int lastRevisionNo;
    private String createdBy;
    private OffsetDateTime createdAt;
}
