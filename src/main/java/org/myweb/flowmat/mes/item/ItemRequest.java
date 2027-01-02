package org.myweb.flowmat.mes.item;

/** A local item to add or change. {@code projectId} is read when adding, {@code expectedVersion} when changing. */
public record ItemRequest(String projectId, String itemCode, String itemName, String unitCode, Boolean lotManaged, Boolean active,
                          Long expectedVersion) {
}
