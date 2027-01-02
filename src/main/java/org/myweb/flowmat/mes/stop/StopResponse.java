package org.myweb.flowmat.mes.stop;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

/** {@code minutes}: what counts of the whole stop, up to now while it lasts; 0 for a cancelled one (docs/jobs.md "Which hours count"). */
public record StopResponse(String stopId, String equipmentId, String equipmentName, String reasonId, String reasonName, String note,
                           OffsetDateTime startedAt, String startedBy, OffsetDateTime recordedAt, OffsetDateTime endedAt, String endedBy,
                           OffsetDateTime endRecordedAt, BigDecimal minutes, BigDecimal leftOutMinutes, boolean byClock, String cancelledBy,
                           String cancelReason) {
}
