package org.myweb.flowmat.mes.handover;

import java.time.OffsetDateTime;
import lombok.RequiredArgsConstructor;
import org.myweb.flowmat.mes.global.ApiResponse;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/handovers")
@RequiredArgsConstructor
public class HandoverController {
    private final HandoverService handovers;

    @GetMapping
    public ApiResponse<Handovers.Page> page(@RequestParam("projectId") String projectId,
        @RequestParam(value = "start", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime start) {
        return ApiResponse.ok(handovers.page(projectId, start));
    }

    @PostMapping
    public ApiResponse<Handovers.Handover> hand(@RequestBody Handovers.HandRequest request) {
        return ApiResponse.ok(handovers.hand(request));
    }

    @PostMapping("/{handoverId}/confirm")
    public ApiResponse<Handovers.Handover> confirm(@PathVariable("handoverId") String handoverId) {
        return ApiResponse.ok(handovers.confirm(handoverId));
    }

    @PostMapping("/{handoverId}/notes")
    public ApiResponse<Handovers.Handover> addNote(@PathVariable("handoverId") String handoverId, @RequestBody Handovers.NoteRequest request) {
        return ApiResponse.ok(handovers.addNote(handoverId, request));
    }
}
