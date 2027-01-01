package org.myweb.flowmat.mes.routing.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

public record RevisionResponse(String routingRevisionId, String routingId, String projectId, String itemId, String itemCode,
                               String itemName, String unitCode, int revisionNo, String status, BigDecimal baseQuantity,
                               LocalDate effectiveFrom, LocalDate effectiveTo, String note, String sourceWorkflowRevisionId,
                               String createdBy, String approvedBy, OffsetDateTime approvedAt, String retiredBy, OffsetDateTime retiredAt,
                               String retireReason, long version, List<Step> steps) {

    public record Step(String routingStepId, int stepNo, String stepName, String workCenter, String equipmentId, String equipmentName,
                       BigDecimal setupMinutes, BigDecimal runMinutes, String workCondition, List<Material> materials,
                       List<Check> checks) {
    }

    public record Check(String checkName, boolean measured, String unit, BigDecimal lowerLimit, BigDecimal upperLimit, boolean required) {
    }

    public record Material(String itemId, String itemCode, String itemName, String unitCode, boolean lotManaged, BigDecimal quantity) {
    }
}
