package org.myweb.flowmat.mes.lot;

import java.util.List;

/** A LOT's stock, which FlowMat keeps. Every question is asked anew, and never inside a transaction. */
public interface LotStock {
    String QUARANTINED = "quarantined";
    String CLOSED = "closed";

    /** The LOT's status now. */
    String status(String lotId);

    /** The ids of the LOT's stock records. */
    List<String> records(String projectId, String itemId, String lotId);

    /**
     * Holds the whole LOT through one of its stock records, as FlowMat does it. The same {@code requestId} with the same record counts
     * once. Refused with what FlowMat says; a 502 leaves open whether it was carried out.
     */
    void quarantine(String inventoryId, String requestId, String inspectionId, String note);
}
