package org.myweb.flowmat.mes.machineorder;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * What is still to do on one machine, in order.
 *
 * @param version 0 while nobody has put it in order
 * @param steps the ones put in order first, then the rest by day and number
 */
public record MachineOrder(String equipmentId, String equipmentName, int version, String changedBy, OffsetDateTime changedAt, List<Step> steps) {

    /**
     * @param ordered somebody gave it this place; otherwise it came after the order was made
     * @param skips it runs while one that was put before it still waits
     */
    public record Step(String jobStepId, int jobNo, String itemName, String stepName, String status, LocalDate workDate, BigDecimal targetQuantity,
                       String unitCode, boolean ordered, boolean skips) {
    }

    public record Request(Integer expectedVersion, List<String> jobStepIds) {
    }
}
