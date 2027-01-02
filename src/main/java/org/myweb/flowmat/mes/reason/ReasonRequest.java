package org.myweb.flowmat.mes.reason;

/** A reason to put on the list, or to switch on or off when the list already has it. */
public record ReasonRequest(String projectId, String kind, String name, Boolean active) {
}
