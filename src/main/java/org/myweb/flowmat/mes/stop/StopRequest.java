package org.myweb.flowmat.mes.stop;

import java.time.OffsetDateTime;

/** {@code startedAt}: now when left out. {@code endedAt}: for a stop that is over already; left out while it lasts. */
public record StopRequest(String requestId, String equipmentId, String reasonId, String note, OffsetDateTime startedAt, OffsetDateTime endedAt) {
}
