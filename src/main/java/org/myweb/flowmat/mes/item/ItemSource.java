package org.myweb.flowmat.mes.item;

import java.util.List;

/** Where the item copies come from: FlowMat today, another ERP later. */
public interface ItemSource {

    /** The project's items, as the caller may see them. */
    List<SourceItem> items(String projectId);

    record SourceItem(String itemId, String itemCode, String itemName, String unitCode, boolean lotManaged, boolean active) {
    }
}
