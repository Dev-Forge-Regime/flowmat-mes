package org.myweb.flowmat.mes.job;

import java.math.BigDecimal;
import java.time.LocalDate;

/** {@code requestId}: sent again with the same value, it answers with the job already made. */
public record JobCreateRequest(String requestId, String projectId, String itemId, BigDecimal targetQuantity, LocalDate workDate,
                               String note) {
}
