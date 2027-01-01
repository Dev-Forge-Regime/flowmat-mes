package org.myweb.flowmat.mes.routing.dto;

/** A new draft. It starts as a copy of {@code copyFromRevisionId}, a revision of the same routing, or empty without one. */
public record RevisionCreateRequest(String copyFromRevisionId) {
}
