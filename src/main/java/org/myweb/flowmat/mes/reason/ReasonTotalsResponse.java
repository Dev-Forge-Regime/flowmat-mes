package org.myweb.flowmat.mes.reason;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Both days included. Largest first; a null name is what was recorded without a reason. */
public record ReasonTotalsResponse(LocalDate from, LocalDate to, List<Total> pauses, List<Total> defects, List<Total> stops) {

    /**
     * {@code amount}: minutes for pauses and stops, pieces for defects. {@code leftOut}: minutes outside shifts, which are not in
     * {@code amount}. {@code byClock}: how many were counted by the clock for want of shifts (docs/jobs.md "Which hours count").
     */
    public record Total(String reasonId, String name, long times, BigDecimal amount, BigDecimal leftOut, long byClock) {
    }
}
