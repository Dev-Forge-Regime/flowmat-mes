package org.myweb.flowmat.mes.item;

import java.util.List;

/**
 * What copying from FlowMat did. {@code skipped} says for each item left out why, such as a code a local item already has: which
 * of the two is the same thing is for a person to say (FlowMat ADR-081 decision 4).
 */
public record ItemCopyResponse(int added, int changed, int unchanged, List<String> skipped) {
}
