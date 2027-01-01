package org.myweb.flowmat.mes.item;

import java.time.OffsetDateTime;

public record ItemResponse(String itemId, String projectId, String itemCode, String itemName, String unitCode, boolean lotManaged,
                           boolean active, String source, OffsetDateTime copiedAt, long version) {

    static ItemResponse of(Item item) {
        return new ItemResponse(item.getItemId(), item.getProjectId(), item.getItemCode(), item.getItemName(), item.getUnitCode(),
            item.isLotManaged(), item.isActive(), item.getSource(), item.getCopiedAt(), item.getVersion());
    }
}
