package org.myweb.flowmat.mes.quality.domain.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.type.SqlTypes;
import org.hibernate.annotations.JdbcTypeCode;

/**
 * One recorded inspection of a LOT, a job or an item (docs/domain/quality-inspection.md). Never edited: a wrong entry is
 * followed by a new inspection.
 */
@Getter
@Setter
@Entity
@Table(name = "quality_inspection")
public class QualityInspection {

    public static final String PASS = "pass";
    public static final String FAIL = "fail";

    @Id
    private String inspectionId;

    private String projectId;
    /** The same when the request is sent again; null when none was given. */
    private String requestId;
    /** Of all the request held, to tell it from another one with the same id. */
    @JdbcTypeCode(SqlTypes.CHAR)
    private String requestHash;
    private String jobId;
    private String itemId;
    private String lotId;
    /** As it was when this was recorded; FlowMat keeps the LOT. */
    private String lotNo;

    /** What was checked, e.g. "Moisture" or "Visual". */
    private String inspectionType;

    /** {@link #PASS} or {@link #FAIL}. The column's 'pending' default is kept for planned inspections later. */
    private String resultStatus;
    private BigDecimal measuredValue;
    private BigDecimal standardMin;
    private BigDecimal standardMax;
    private String unit;
    private String note;
    private String inspectedBy;
    private OffsetDateTime inspectedAt;

    /** The inspection standard followed, if any (docs/domain/inspection-standard.md); it set the check, limits and unit. */
    private String standardId;
}
