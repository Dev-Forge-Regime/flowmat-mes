package org.myweb.flowmat.mes.stop;

import java.time.OffsetDateTime;

/** {@code endedAt}: when it was over; now when left out. */
public record StopEndRequest(OffsetDateTime endedAt) {
}
