package org.myweb.flowmat.mes.stop;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Both days included. {@code machines}: most stopped first, counting only what falls into the days. {@code stops}: newest first. */
public record StopsResponse(LocalDate from, LocalDate to, List<Machine> machines, List<StopResponse> stops) {

    /** {@code leftOutMinutes}: outside shifts, and so not in {@code minutes}. {@code byClock}: stops counted by the clock for want of shifts. */
    public record Machine(String equipmentId, String equipmentName, int times, BigDecimal minutes, BigDecimal leftOutMinutes, int byClock) {
    }
}
