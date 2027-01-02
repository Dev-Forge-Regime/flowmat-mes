package org.myweb.flowmat.mes.stop;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import java.time.OffsetDateTime;
import lombok.Getter;
import lombok.Setter;

/** A machine that stood still, from a press on the floor until another. {@link #endedAt} is null while it lasts. */
@Getter
@Setter
@Entity
public class EquipmentStop {
    @Id
    private String stopId;
    private String projectId;
    private String equipmentId;
    private String reasonId;
    private String note;
    private OffsetDateTime startedAt;
    private String startedBy;
    private String requestId;
    private OffsetDateTime recordedAt;
    private OffsetDateTime endedAt;
    private String endedBy;
    private OffsetDateTime endRecordedAt;
    private String cancelledBy;
    private OffsetDateTime cancelledAt;
    private String cancelReason;
}
