package org.myweb.flowmat.mes.routing.dto;

/** {@code endEarlier}: end the approved revisions this one takes over from on the day before it starts. */
public record RevisionApproveRequest(Long expectedVersion, boolean endEarlier) {
}
