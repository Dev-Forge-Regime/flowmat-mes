package org.myweb.flowmat.mes.reason;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Both days included. Largest first; a null name is what was recorded without a reason. */
public record ReasonTotalsResponse(LocalDate from, LocalDate to, List<Total> pauses, List<Total> defects) {

    /** {@code amount}: minutes for pauses, pieces for defects. */
    public record Total(String reasonId, String name, long times, BigDecimal amount) {
    }
}
