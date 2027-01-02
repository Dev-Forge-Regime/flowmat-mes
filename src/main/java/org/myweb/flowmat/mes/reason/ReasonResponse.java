package org.myweb.flowmat.mes.reason;

public record ReasonResponse(String reasonId, String kind, String name, boolean active) {

    static ReasonResponse of(Reason reason) {
        return new ReasonResponse(reason.getReasonId(), reason.getReasonKind(), reason.getReasonName(), reason.isActive());
    }
}
