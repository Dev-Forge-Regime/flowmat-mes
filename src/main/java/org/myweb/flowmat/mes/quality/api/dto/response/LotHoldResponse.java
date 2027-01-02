package org.myweb.flowmat.mes.quality.api.dto.response;

import java.time.OffsetDateTime;
import org.myweb.flowmat.mes.quality.domain.entity.LotHold;

/** @param status waiting (not known to have arrived), held, or refused with {@code message} */
public record LotHoldResponse(String holdId, String inspectionId, String lotId, String lotNo, String status, String message,
                              String requestedBy, OffsetDateTime requestedAt, String answeredBy, OffsetDateTime answeredAt) {

    public static LotHoldResponse of(LotHold one) {
        return new LotHoldResponse(one.getHoldId(), one.getInspectionId(), one.getLotId(), one.getLotNo(), one.getHoldStatus(),
            one.getMessage(), one.getRequestedBy(), one.getRequestedAt(), one.getAnsweredBy(), one.getAnsweredAt());
    }
}
