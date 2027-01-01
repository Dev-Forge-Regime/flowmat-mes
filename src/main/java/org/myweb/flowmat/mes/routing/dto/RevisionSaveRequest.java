package org.myweb.flowmat.mes.routing.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** All of a draft's content. The steps are numbered in the order they come. */
public record RevisionSaveRequest(Long expectedVersion, BigDecimal baseQuantity, LocalDate effectiveFrom, LocalDate effectiveTo,
                                  String note, List<Step> steps) {

    public record Step(String stepName, String workCenter, String equipmentId, String equipmentName, BigDecimal setupMinutes,
                       BigDecimal runMinutes, String workCondition, List<Material> materials) {
    }

    public record Material(String itemId, BigDecimal quantity) {
    }
}
