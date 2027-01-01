package org.myweb.flowmat.mes.routing;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.Setter;

/** What goes into a step for the revision's base quantity, in the material's own unit. */
@Getter
@Setter
@Entity
public class RoutingStepMaterial {
    @Id
    private String routingStepMaterialId;
    private String routingStepId;
    private int lineNo;
    private String itemId;
    private BigDecimal quantity;
}
