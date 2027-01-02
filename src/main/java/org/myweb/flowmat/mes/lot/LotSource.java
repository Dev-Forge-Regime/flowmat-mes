package org.myweb.flowmat.mes.lot;

import java.util.Optional;

/** LOTs, which FlowMat keeps with its stock. This service stores a LOT's id and number beside what it records about it. */
public interface LotSource {

    /** The project's LOT, or nothing when there is none. Asked once for a request. */
    Optional<Lot> findProjectLot(String projectId, String lotId);

    /** {@code itemId} is FlowMat's, which item copies keep. {@code status} is the LOT's now. */
    record Lot(String lotId, String itemId, String lotNo, String status) {
    }
}
