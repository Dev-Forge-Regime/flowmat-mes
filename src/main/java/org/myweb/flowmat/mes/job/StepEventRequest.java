package org.myweb.flowmat.mes.job;

import java.math.BigDecimal;

/**
 * A button pressed on a step: start, pause, report, finish, correct or reopen. The quantities are what this press adds.
 * {@code reasonId}: why it paused, or why the pieces were defective; it may be left out.
 * {@code requestId} is new for each press and the same when the press is sent again.
 */
public record StepEventRequest(String requestId, String kind, BigDecimal goodQuantity, BigDecimal defectQuantity, String reasonId) {
}
