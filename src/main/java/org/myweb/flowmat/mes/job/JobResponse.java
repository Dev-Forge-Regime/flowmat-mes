package org.myweb.flowmat.mes.job;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

/** A job with its steps in order. {@code late}: still open after its day. */
public record JobResponse(String jobId, int jobNo, String itemId, String itemCode, String itemName, String unitCode,
                          String routingRevisionId, BigDecimal targetQuantity, LocalDate workDate, String note, String status,
                          boolean late, List<Step> steps) {

    /** {@code standardMinutes}: setup and run time for the job's quantity. {@code workedSeconds}: up to now. */
    public record Step(String jobStepId, int stepNo, String stepName, String workCenter, String equipmentId, String equipmentName, String workCondition,
                       String status, BigDecimal goodQuantity, BigDecimal defectQuantity, long workedSeconds,
                       BigDecimal standardMinutes, String lastUserId, List<Check> checks) {
    }

    /** What to check, and the last result; {@code passed} is null while there is none. */
    public record Check(String checkId, String checkName, boolean measured, String unit, BigDecimal lowerLimit, BigDecimal upperLimit,
                        boolean required, Boolean passed, BigDecimal value, String note, String checkedBy, OffsetDateTime checkedAt) {
    }
}
