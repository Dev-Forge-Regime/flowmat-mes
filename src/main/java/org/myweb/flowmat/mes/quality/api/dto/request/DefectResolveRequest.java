package org.myweb.flowmat.mes.quality.api.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Closes a defect with what was done about it. Writing defective stock off stays in FlowMat, which keeps the stock (docs/quality.md). */
public record DefectResolveRequest(@NotBlank @Size(max = 2000) String actionTaken) {
}
