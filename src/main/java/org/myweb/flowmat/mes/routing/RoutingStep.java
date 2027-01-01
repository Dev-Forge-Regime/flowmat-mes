package org.myweb.flowmat.mes.routing;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.Setter;

/** One step of a revision, done in the order of its number. */
@Getter
@Setter
@Entity
public class RoutingStep {
    @Id
    private String routingStepId;
    private String routingRevisionId;
    private int stepNo;
    private String stepName;
    private String workCenter;
    /** A machine by id, with its name when it was chosen; both or neither. */
    private String equipmentId;
    private String equipmentName;
    /** Once for each job, whatever its quantity. */
    private BigDecimal setupMinutes;
    /** For the revision's base quantity. */
    private BigDecimal runMinutes;
    private String workCondition;
}
