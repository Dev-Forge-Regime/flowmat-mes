package org.myweb.flowmat.mes.routing.dto;

import java.time.LocalDate;
import java.util.List;

/** A routing with its revisions, newest first. {@code currentRevisionId} is the one in force today, or null. */
public record RoutingResponse(String routingId, String projectId, String itemId, String itemCode, String itemName, String unitCode,
                              String currentRevisionId, List<Revision> revisions) {

    public record Revision(String routingRevisionId, int revisionNo, String status, LocalDate effectiveFrom, LocalDate effectiveTo,
                           long version) {
    }
}
