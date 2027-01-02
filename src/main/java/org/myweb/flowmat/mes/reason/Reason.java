package org.myweb.flowmat.mes.reason;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import java.time.OffsetDateTime;
import lombok.Getter;
import lombok.Setter;

/** One entry of a project's list of why work pauses, pieces are defective or machines stop. Switched off, never removed: presses point at it. */
@Getter
@Setter
@Entity
public class Reason {
    public static final String PAUSE = "pause";
    public static final String DEFECT = "defect";
    public static final String STOP = "stop";

    @Id
    private String reasonId;
    private String projectId;
    private String reasonKind;
    private String reasonName;
    private boolean active;
    private String createdBy;
    private OffsetDateTime createdAt;
}
