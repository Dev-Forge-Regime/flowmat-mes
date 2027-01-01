package org.myweb.flowmat.mes.routing;

import java.time.LocalDate;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.myweb.flowmat.mes.global.ApiResponse;
import org.myweb.flowmat.mes.routing.dto.RevisionApproveRequest;
import org.myweb.flowmat.mes.routing.dto.RevisionCreateRequest;
import org.myweb.flowmat.mes.routing.dto.RevisionResponse;
import org.myweb.flowmat.mes.routing.dto.RevisionRetireRequest;
import org.myweb.flowmat.mes.routing.dto.RevisionSaveRequest;
import org.myweb.flowmat.mes.routing.dto.RoutingCreateRequest;
import org.myweb.flowmat.mes.routing.dto.RoutingResponse;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class RoutingController {
    private final RoutingService routings;

    @GetMapping("/routings")
    public ApiResponse<List<RoutingResponse>> list(@RequestParam("projectId") String projectId) {
        return ApiResponse.ok(routings.list(projectId));
    }

    @PostMapping("/routings")
    public ApiResponse<RoutingResponse> create(@RequestBody RoutingCreateRequest request) {
        return ApiResponse.ok(routings.create(request));
    }

    /** The approved revision to make the item by on a day, today by default. */
    @GetMapping("/routings/effective")
    public ApiResponse<RevisionResponse> effective(@RequestParam("projectId") String projectId, @RequestParam("itemId") String itemId,
        @RequestParam(value = "on", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate on) {
        return ApiResponse.ok(routings.effective(projectId, itemId, on));
    }

    @GetMapping("/routings/{routingId}")
    public ApiResponse<RoutingResponse> get(@PathVariable("routingId") String routingId) {
        return ApiResponse.ok(routings.get(routingId));
    }

    @PostMapping("/routings/{routingId}/revisions")
    public ApiResponse<RevisionResponse> createRevision(@PathVariable("routingId") String routingId,
                                                        @RequestBody(required = false) RevisionCreateRequest request) {
        return ApiResponse.ok(routings.createRevision(routingId, request));
    }

    @GetMapping("/routing-revisions/{revisionId}")
    public ApiResponse<RevisionResponse> getRevision(@PathVariable("revisionId") String revisionId) {
        return ApiResponse.ok(routings.getRevision(revisionId));
    }

    @PutMapping("/routing-revisions/{revisionId}")
    public ApiResponse<RevisionResponse> save(@PathVariable("revisionId") String revisionId, @RequestBody RevisionSaveRequest request) {
        return ApiResponse.ok(routings.save(revisionId, request));
    }

    @DeleteMapping("/routing-revisions/{revisionId}")
    public ApiResponse<Void> delete(@PathVariable("revisionId") String revisionId, @RequestParam("expectedVersion") Long expectedVersion) {
        routings.delete(revisionId, expectedVersion);
        return ApiResponse.ok(null);
    }

    @PostMapping("/routing-revisions/{revisionId}/approve")
    public ApiResponse<RevisionResponse> approve(@PathVariable("revisionId") String revisionId,
                                                 @RequestBody RevisionApproveRequest request) {
        return ApiResponse.ok(routings.approve(revisionId, request));
    }

    @PostMapping("/routing-revisions/{revisionId}/retire")
    public ApiResponse<RevisionResponse> retire(@PathVariable("revisionId") String revisionId, @RequestBody RevisionRetireRequest request) {
        return ApiResponse.ok(routings.retire(revisionId, request));
    }
}
