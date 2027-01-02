package org.myweb.flowmat.mes.item;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import java.time.OffsetDateTime;
import lombok.Getter;
import lombok.Setter;

/** The least MES needs of an item: no stock, no cost. */
@Getter
@Setter
@Entity
public class Item {
    public static final String LOCAL = "local";
    /** A copy: read here, changed in FlowMat. It keeps FlowMat's item id. */
    public static final String FLOWMAT = "flowmat";

    @Id
    private String itemId;
    private String projectId;
    private String itemCode;
    private String itemName;
    private String unitCode;
    private boolean lotManaged;
    private boolean active;
    private String source;
    private OffsetDateTime copiedAt;
    private long version;
    private String createdBy;
    private OffsetDateTime createdAt;
    private String updatedBy;
    private OffsetDateTime updatedAt;
}
