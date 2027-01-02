package org.myweb.flowmat.mes.quality.application;

import java.math.BigDecimal;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.myweb.flowmat.mes.global.BusinessException;
import org.myweb.flowmat.mes.global.ErrorCode;
import org.myweb.flowmat.mes.global.util.StorableText;
import org.myweb.flowmat.mes.quality.repository.NonconformityRepository;
import org.springframework.stereotype.Component;

/** A record sent again with the same {@code requestId} counts once, as presses on a job do. */
@Component
@RequiredArgsConstructor
class QualityRequests {
    private final NonconformityRepository locks;

    /** The id to store, or null when none came. The same one sent twice at once takes turns here. */
    String take(String projectId, String requestId) {
        if (requestId == null || requestId.isBlank()) {
            return null;
        }
        StorableText.require(requestId, "requestId");
        locks.lockKey("quality-request|" + projectId + "|" + requestId.trim());
        return requestId.trim();
    }

    static void requireSame(boolean same) {
        if (!same) {
            throw new BusinessException(ErrorCode.CONFLICT, "requestId already belongs to a different record.");
        }
    }

    static boolean same(BigDecimal stored, BigDecimal sent) {
        return stored == null ? sent == null : sent != null && stored.compareTo(sent) == 0;
    }

    /** What was sent, when anything was: a record can take it from elsewhere, such as the LOT from an inspection. */
    static boolean same(String stored, String sent) {
        return sent == null || sent.isBlank() || Objects.equals(stored, sent.trim());
    }
}
