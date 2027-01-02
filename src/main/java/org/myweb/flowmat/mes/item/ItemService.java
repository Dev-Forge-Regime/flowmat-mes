package org.myweb.flowmat.mes.item;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.myweb.flowmat.mes.global.BusinessException;
import org.myweb.flowmat.mes.global.ErrorCode;
import org.myweb.flowmat.mes.global.IdGenerator;
import org.myweb.flowmat.mes.global.Input;
import org.myweb.flowmat.mes.identity.ProjectAccess;
import org.myweb.flowmat.mes.identity.SignIn;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The items MES works with: written here when MES stands alone, or copied from FlowMat. Access and FlowMat's items are asked for
 * before the transaction, so a slow answer holds no connection and no lock.
 */
@Service
@RequiredArgsConstructor
public class ItemService {
    private static final int CODE = 50;
    private static final int NAME = 200;
    private static final int UNIT = 30;

    private final ItemRepository items;
    private final ItemSource source;
    private final ProjectAccess access;
    private final SignIn signIn;
    private final IdGenerator ids;
    private final TransactionTemplate transaction;

    /** The project's items by code, switched-off ones too. */
    public List<ItemResponse> list(String projectId) {
        access.requireRead(projectId);
        return items.findAllByProjectIdOrderByItemCode(projectId).stream().map(ItemResponse::of).toList();
    }

    public ItemResponse add(ItemRequest request) {
        String project = Input.required(request.projectId(), "프로젝트", CODE);
        access.requireWrite(project);
        String actor = signIn.requireUserId();
        return transaction.execute(status -> {
            Item item = new Item();
            item.setItemId(ids.generate());
            item.setProjectId(project);
            item.setSource(Item.LOCAL);
            item.setCreatedBy(actor);
            item.setCreatedAt(OffsetDateTime.now());
            fill(item, request);
            requireFreeCode(project, item.getItemCode());
            return ItemResponse.of(items.saveAndFlush(item));
        });
    }

    public ItemResponse change(String itemId, ItemRequest request) {
        access.requireWrite(items.findById(itemId).orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND)).getProjectId());
        String actor = signIn.requireUserId();
        return transaction.execute(status -> {
            Item item = items.lock(itemId).orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
            if (!Item.LOCAL.equals(item.getSource())) {
                throw new BusinessException(ErrorCode.CONFLICT, "FlowMat에서 가져온 품목은 FlowMat에서 고치세요.");
            }
            if (!Objects.equals(request.expectedVersion(), item.getVersion())) {
                throw new BusinessException(ErrorCode.CONFLICT);
            }
            // Asked before the row changes: the query would flush the new code and find this very item.
            String code = Input.required(request.itemCode(), "품목 코드", CODE);
            if (!code.equals(item.getItemCode())) {
                requireFreeCode(item.getProjectId(), code);
            }
            fill(item, request);
            touch(item, actor);
            return ItemResponse.of(items.saveAndFlush(item));
        });
    }

    /**
     * Copies FlowMat's items: new ones are added and changed ones follow FlowMat. An item FlowMat no longer lists is switched off,
     * never removed, because a routing may use it.
     */
    public ItemCopyResponse copy(String projectId) {
        access.requireWrite(projectId);
        String actor = signIn.requireUserId();
        List<ItemSource.SourceItem> incoming = source.items(projectId);
        return transaction.execute(status -> copy(projectId, actor, incoming));
    }

    private ItemCopyResponse copy(String projectId, String actor, List<ItemSource.SourceItem> incoming) {
        Map<String, Item> byId = new HashMap<>();
        Map<String, Item> byCode = new HashMap<>();
        for (Item item : items.findAllByProjectIdOrderByItemCode(projectId)) {
            byId.put(item.getItemId(), item);
            byCode.put(item.getItemCode(), item);
        }
        int added = 0;
        int changed = 0;
        int unchanged = 0;
        List<String> skipped = new ArrayList<>();
        OffsetDateTime now = OffsetDateTime.now();
        for (ItemSource.SourceItem one : incoming) {
            String problem = problem(one);
            Item holder = byCode.get(one.itemCode());
            if (problem == null && holder != null && !holder.getItemId().equals(one.itemId())) {
                problem = "같은 코드의 품목이 이미 있습니다.";
            }
            Item item = byId.get(one.itemId());
            if (problem == null && item == null && items.existsById(one.itemId())) {
                problem = "다른 프로젝트의 품목입니다.";
            }
            if (problem != null) {
                skipped.add((one.itemCode().isBlank() ? one.itemId() : one.itemCode()) + ": " + problem);
                byId.remove(one.itemId());
                continue;
            }
            if (item == null) {
                item = new Item();
                item.setItemId(one.itemId());
                item.setProjectId(projectId);
                item.setSource(Item.FLOWMAT);
                item.setCreatedBy(actor);
                item.setCreatedAt(now);
                follow(item, one, now);
                items.save(item);
                byCode.put(one.itemCode(), item);
                added++;
            } else if (same(item, one)) {
                unchanged++;
            } else {
                byCode.remove(item.getItemCode());
                follow(item, one, now);
                touch(item, actor);
                byCode.put(one.itemCode(), item);
                changed++;
            }
            byId.remove(one.itemId());
        }
        for (Item gone : byId.values()) {
            if (Item.FLOWMAT.equals(gone.getSource()) && gone.isActive()) {
                gone.setActive(false);
                gone.setCopiedAt(now);
                touch(gone, actor);
                changed++;
            }
        }
        items.flush();
        return new ItemCopyResponse(added, changed, unchanged, skipped);
    }

    private static String problem(ItemSource.SourceItem one) {
        if (one.itemId().isBlank() || one.itemCode().isBlank() || one.itemName().isBlank()) {
            return "코드나 이름이 없습니다.";
        }
        if (one.unitCode().isBlank()) {
            return "단위를 알 수 없습니다.";
        }
        if (one.itemCode().length() > CODE || one.itemName().length() > NAME || one.unitCode().length() > UNIT) {
            return "코드나 이름이 너무 깁니다.";
        }
        return null;
    }

    private static boolean same(Item item, ItemSource.SourceItem one) {
        return item.getItemCode().equals(one.itemCode()) && item.getItemName().equals(one.itemName())
            && item.getUnitCode().equals(one.unitCode()) && item.isLotManaged() == one.lotManaged() && item.isActive() == one.active();
    }

    private static void follow(Item item, ItemSource.SourceItem one, OffsetDateTime now) {
        item.setItemCode(one.itemCode());
        item.setItemName(one.itemName());
        item.setUnitCode(one.unitCode());
        item.setLotManaged(one.lotManaged());
        item.setActive(one.active());
        item.setCopiedAt(now);
    }

    private static void fill(Item item, ItemRequest request) {
        item.setItemCode(Input.required(request.itemCode(), "품목 코드", CODE));
        item.setItemName(Input.required(request.itemName(), "품목 이름", NAME));
        item.setUnitCode(Input.required(request.unitCode(), "단위", UNIT));
        item.setLotManaged(Boolean.TRUE.equals(request.lotManaged()));
        item.setActive(!Boolean.FALSE.equals(request.active()));
    }

    private void requireFreeCode(String projectId, String code) {
        if (items.existsByProjectIdAndItemCode(projectId, code)) {
            throw new BusinessException(ErrorCode.CONFLICT, "품목 코드 " + code + "이(가) 이미 있습니다.");
        }
    }

    private static void touch(Item item, String actor) {
        item.setVersion(item.getVersion() + 1);
        item.setUpdatedBy(actor);
        item.setUpdatedAt(OffsetDateTime.now());
    }
}
