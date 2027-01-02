package org.myweb.flowmat.mes.quality.api.dto.response;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

/** An inspection with the names needed to show it. */
public record QualityInspectionResponse(
    String inspectionId,
    String projectId,
    String jobId,
    Integer jobNo,
    String itemId,
    String itemCode,
    String itemName,
    String lotId,
    String lotNo,
    String inspectionType,
    String resultStatus,
    BigDecimal measuredValue,
    BigDecimal standardMin,
    BigDecimal standardMax,
    String unit,
    String note,
    String inspectedBy,
    OffsetDateTime inspectedAt,
    /** The inspection standard followed, if any (docs/domain/inspection-standard.md). */
    String standardId,
    /** The request to hold its LOT; null when none was made. */
    LotHoldResponse hold
) {

    public QualityInspectionResponse withHold(LotHoldResponse next) {
        return new QualityInspectionResponse(inspectionId, projectId, jobId, jobNo, itemId, itemCode, itemName, lotId, lotNo, inspectionType,
            resultStatus, measuredValue, standardMin, standardMax, unit, note, inspectedBy, inspectedAt, standardId, next);
    }
}
