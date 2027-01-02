package org.myweb.flowmat.mes.helpcall;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * Who waits for help, the longest first, and how the calls since Monday went.
 *
 * @param readAt the service's clock when this was read
 */
public record HelpCalls(OffsetDateTime readAt, LocalDate today, List<Call> open, List<Week> week) {

    /**
     * {@code kind}: material, maintenance or quality. {@code place}: the machine's name, or the work center where the step names no machine.
     * {@code day}: the project's day on which it was made. {@code state}: waiting, taken, closed or withdrawn.
     */
    public record Call(String callId, String kind, String state, String equipmentId, String place, String jobStepId, Integer jobNo, String itemName,
                       String stepName, String note, String calledBy, OffsetDateTime calledAt, LocalDate day, String takenBy, OffsetDateTime takenAt,
                       String closedBy, OffsetDateTime closedAt, String done) {
    }

    /** @param averageMinutes by the clock from the call until someone took or closed it; null while too few were answered to say */
    public record Week(String kind, String place, int calls, int answered, BigDecimal averageMinutes) {
    }

    /** From a step or from a machine. */
    public record Request(String requestId, String kind, String jobStepId, String equipmentId, String note) {
    }

    /** {@code made}: false when the same call was open already, and this is it. */
    public record Answer(Call call, boolean made) {
    }

    public record CloseRequest(String done) {
    }
}
