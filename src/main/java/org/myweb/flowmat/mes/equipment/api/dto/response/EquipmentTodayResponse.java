package org.myweb.flowmat.mes.equipment.api.dto.response;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

/**
 * What a foreman looks at each day: hours the equipment can work today, and from today through Sunday, after holidays and downtime;
 * the downtime it is in now and the next one of the coming seven days. Times are the project's.
 */
public record EquipmentTodayResponse(String equipmentId, BigDecimal todayHours, BigDecimal weekHours, Downtime now, Downtime next) {

    public record Downtime(String downtimeType, OffsetDateTime startsAt, OffsetDateTime endsAt, String reason) {
    }
}
