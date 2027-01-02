package org.myweb.flowmat.mes.lot;

import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.myweb.flowmat.mes.global.BusinessException;
import org.myweb.flowmat.mes.global.ErrorCode;
import org.myweb.flowmat.mes.identity.flowmat.CallerToken;
import org.myweb.flowmat.mes.identity.flowmat.FlowMatClient;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/** {@code GET /lots/{lotId}} as the caller. A LOT of another project, or one the caller may not see, is no LOT of this one. */
@Component
@RequiredArgsConstructor
public class FlowMatLotSource implements LotSource {
    private final FlowMatClient flowMat;

    private record Found(String projectId, Lot lot) {
    }

    @Override
    public Optional<Lot> findProjectLot(String projectId, String lotId) {
        String key = "mes.lot." + lotId;
        Found found = CallerToken.remembered(key).orElse(null) instanceof Found known ? known : read(key, lotId);
        return Optional.of(found).filter(one -> projectId.equals(one.projectId())).map(Found::lot);
    }

    private Found read(String key, String lotId) {
        Found found;
        try {
            JsonNode one = flowMat.get("/lots/{lotId}", lotId);
            found = new Found(one.path("projectId").asString(""), new Lot(one.path("lotId").asString(""), one.path("itemId").asString(""),
                one.path("lotNo").asString(""), one.path("lotStatus").asString("")));
        } catch (BusinessException e) {
            if (e.getErrorCode() != ErrorCode.NOT_FOUND && e.getErrorCode() != ErrorCode.FORBIDDEN) {
                throw e;
            }
            found = new Found("", null);
        }
        CallerToken.remember(key, found);
        return found;
    }
}
