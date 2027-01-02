package org.myweb.flowmat.mes.quality.application;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import lombok.RequiredArgsConstructor;
import org.myweb.flowmat.mes.global.BusinessException;
import org.myweb.flowmat.mes.global.ErrorCode;
import org.myweb.flowmat.mes.global.util.StorableText;
import org.myweb.flowmat.mes.quality.repository.NonconformityRepository;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/** A record sent again with the same {@code requestId} counts once, as presses on a job do. */
@Component
@RequiredArgsConstructor
class QualityRequests {
    private final NonconformityRepository locks;
    private final JsonMapper mapper;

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

    /**
     * Of everything the request holds. What was recorded can change afterwards, such as a nonconformity's title, and can differ from what
     * was sent, such as a result the limits decided; a request sent again is the same to the letter.
     */
    String hash(Object request) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(mapper.writeValueAsBytes(request)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
