package org.myweb.flowmat.mes.routing.dto;

/** {@code endEarlier}: end the approved revisions this one takes over from on the day before it starts; not without it. */
public record RevisionApproveRequest(Long expectedVersion, Boolean endEarlier) {
}
