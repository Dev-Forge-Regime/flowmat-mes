package org.myweb.flowmat.mes.job;

import java.math.BigDecimal;

/**
 * What was found at a check. A measured one takes {@code value}, and its limits decide; {@code passed} is for the checks without
 * limits. {@code requestId} is new for each result and the same when it is sent again.
 */
public record StepCheckRequest(String requestId, String checkId, BigDecimal value, Boolean passed, String note) {
}
