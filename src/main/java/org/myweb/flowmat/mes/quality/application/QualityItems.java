package org.myweb.flowmat.mes.quality.application;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.myweb.flowmat.mes.global.util.InBatches;
import org.myweb.flowmat.mes.item.Item;
import org.myweb.flowmat.mes.item.ItemRepository;
import org.springframework.stereotype.Component;

/** The items quality records are about: this service's own and its copies of FlowMat's. */
@Component
@RequiredArgsConstructor
class QualityItems {
    private final ItemRepository items;

    Optional<ItemView> findProjectItem(String projectId, String itemId) {
        return items.findById(itemId).filter(one -> projectId.equals(one.getProjectId())).map(QualityItems::view);
    }

    Map<String, ItemView> findItems(Collection<String> itemIds) {
        return InBatches.of(itemIds, items::findAllById).stream().map(QualityItems::view)
            .collect(Collectors.toMap(ItemView::itemId, Function.identity()));
    }

    /** Items whose code or name holds the text, ignoring case. */
    Set<String> findItemIdsByText(String projectId, String text) {
        return items.findIdsByText(projectId, text.toLowerCase(java.util.Locale.ROOT));
    }

    private static ItemView view(Item one) {
        return new ItemView(one.getItemId(), one.getItemCode(), one.getItemName(), one.getUnitCode());
    }
}
