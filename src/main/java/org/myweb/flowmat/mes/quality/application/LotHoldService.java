package org.myweb.flowmat.mes.quality.application;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.function.Consumer;
import org.myweb.flowmat.mes.global.BusinessException;
import org.myweb.flowmat.mes.global.ErrorCode;
import org.myweb.flowmat.mes.identity.ProjectAccess;
import org.myweb.flowmat.mes.identity.SignIn;
import org.myweb.flowmat.mes.lot.LotStock;
import org.myweb.flowmat.mes.quality.api.dto.response.LotHoldResponse;
import org.myweb.flowmat.mes.quality.domain.entity.LotHold;
import org.myweb.flowmat.mes.quality.repository.LotHoldRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Sends holds to FlowMat (docs/quality.md "Holding a LOT"). The inspection and the wish to hold its LOT are saved together first, so
 * neither is lost when FlowMat does not answer. Nothing here asks FlowMat inside a transaction.
 */
@Service
public class LotHoldService {
    private static final int MAX_MESSAGE = 500;

    private final LotHoldRepository holds;
    private final LotStock stock;
    private final ProjectAccess access;
    private final SignIn signIn;
    private final TransactionTemplate writing;

    public LotHoldService(LotHoldRepository holds, LotStock stock, ProjectAccess access, SignIn signIn, PlatformTransactionManager transactions) {
        this.holds = holds;
        this.stock = stock;
        this.access = access;
        this.signIn = signIn;
        this.writing = new TransactionTemplate(transactions);
    }

    /** The project's holds that have not arrived or were refused, oldest first. */
    public List<LotHoldResponse> open(String projectId) {
        access.requireRead(projectId);
        return holds.findAllByProjectIdAndHoldStatusNotOrderByRequestedAt(projectId, LotHold.HELD).stream().map(LotHoldResponse::of).toList();
    }

    /** Sends a hold, or sends it again. One that is held already stays as it is. */
    public LotHoldResponse send(String holdId) {
        LotHold hold = holds.findById(holdId).orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        access.requireWrite(hold.getProjectId());
        if (LotHold.HELD.equals(hold.getHoldStatus())) {
            return LotHoldResponse.of(hold);
        }
        try {
            return ask(hold);
        } catch (BusinessException e) {
            return switch (e.getErrorCode()) {
                case CONFLICT, BAD_REQUEST, NOT_FOUND, FORBIDDEN -> answer(holdId, LotHold.REFUSED, e.getMessage());
                // Whether it arrived is not known, or the sign-in ran out on the way. It waits to be sent again.
                default -> change(holdId, one -> { });
            };
        }
    }

    private LotHoldResponse ask(LotHold hold) {
        // It may be held already: by this very request, whose answer was lost, by another inspection, or by someone in FlowMat.
        if (held(hold)) {
            return answer(hold.getHoldId(), LotHold.HELD, null);
        }
        String record = hold.getInventoryId();
        if (record == null) {
            List<String> records = stock.records(hold.getProjectId(), hold.getItemId(), hold.getLotId());
            if (records.isEmpty()) {
                return answer(hold.getHoldId(), LotHold.REFUSED, "LOT " + hold.getLotNo() + " has no stock record to quarantine.");
            }
            String first = records.getFirst();
            change(hold.getHoldId(), one -> one.setInventoryId(one.getInventoryId() == null ? first : one.getInventoryId()));
            record = holds.findById(hold.getHoldId()).orElseThrow().getInventoryId();
        }
        try {
            stock.quarantine(record, "mes-hold-" + hold.getHoldId(), hold.getInspectionId(), "Failed inspection: LOT " + hold.getLotNo());
        } catch (BusinessException refused) {
            // Someone else may have held it in the meantime. A record that is gone is chosen anew next time.
            if (refused.getErrorCode() == ErrorCode.NOT_FOUND) {
                change(hold.getHoldId(), one -> one.setInventoryId(null));
            }
            if (refused.getErrorCode() != ErrorCode.CONFLICT || !held(hold)) {
                throw refused;
            }
        }
        return answer(hold.getHoldId(), LotHold.HELD, null);
    }

    private boolean held(LotHold hold) {
        return LotStock.QUARANTINED.equals(stock.status(hold.getLotId()));
    }

    private LotHoldResponse answer(String holdId, String status, String message) {
        String actor = signIn.requireUserId();
        return change(holdId, one -> {
            one.setHoldStatus(status);
            one.setMessage(message == null || message.length() <= MAX_MESSAGE ? message : message.substring(0, MAX_MESSAGE));
            one.setAnsweredBy(actor);
            one.setAnsweredAt(OffsetDateTime.now());
        });
    }

    /** What is held stays held, whatever a slower request learns. */
    private LotHoldResponse change(String holdId, Consumer<LotHold> how) {
        return writing.execute(status -> {
            LotHold one = holds.lock(holdId).orElseThrow();
            if (!LotHold.HELD.equals(one.getHoldStatus())) {
                how.accept(one);
                holds.saveAndFlush(one);
            }
            return LotHoldResponse.of(one);
        });
    }
}
