package org.myweb.flowmat.mes.item;

import java.util.List;
import lombok.RequiredArgsConstructor;
import org.myweb.flowmat.mes.global.ApiResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/items")
@RequiredArgsConstructor
public class ItemController {
    private final ItemService items;

    @GetMapping
    public ApiResponse<List<ItemResponse>> list(@RequestParam("projectId") String projectId) {
        return ApiResponse.ok(items.list(projectId));
    }

    @PostMapping
    public ApiResponse<ItemResponse> add(@RequestBody ItemRequest request) {
        return ApiResponse.ok(items.add(request));
    }

    @PutMapping("/{itemId}")
    public ApiResponse<ItemResponse> change(@PathVariable("itemId") String itemId, @RequestBody ItemRequest request) {
        return ApiResponse.ok(items.change(itemId, request));
    }

    /** Copies the project's items from FlowMat. Safe to send again. */
    @PostMapping("/copy")
    public ApiResponse<ItemCopyResponse> copy(@RequestParam("projectId") String projectId) {
        return ApiResponse.ok(items.copy(projectId));
    }
}
