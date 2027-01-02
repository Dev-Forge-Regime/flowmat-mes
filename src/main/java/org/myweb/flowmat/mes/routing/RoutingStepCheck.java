package org.myweb.flowmat.mes.routing;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.Setter;

/** Something to look at or measure while working on a step. */
@Getter
@Setter
@Entity
public class RoutingStepCheck {
    @Id
    private String routingStepCheckId;
    private String routingStepId;
    private int checkNo;
    private String checkName;
    /** A number is written down; otherwise the operator says whether it is right. */
    private boolean measured;
    private String unit;
    private BigDecimal lowerLimit;
    private BigDecimal upperLimit;
    /** The step cannot be finished without it. */
    private boolean required;

    public boolean hasLimits() {
        return lowerLimit != null || upperLimit != null;
    }

    public boolean holds(BigDecimal value) {
        return (lowerLimit == null || value.compareTo(lowerLimit) >= 0) && (upperLimit == null || value.compareTo(upperLimit) <= 0);
    }
}
