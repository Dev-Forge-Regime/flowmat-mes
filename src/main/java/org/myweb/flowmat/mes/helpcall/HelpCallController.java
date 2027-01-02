package org.myweb.flowmat.mes.helpcall;

import lombok.RequiredArgsConstructor;
import org.myweb.flowmat.mes.global.ApiResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/help-calls")
@RequiredArgsConstructor
public class HelpCallController {
    private final HelpCallService calls;

    @GetMapping
    public ApiResponse<HelpCalls> list(@RequestParam("projectId") String projectId) {
        return ApiResponse.ok(calls.list(projectId));
    }

    @PostMapping
    public ApiResponse<HelpCalls.Answer> call(@RequestBody HelpCalls.Request request) {
        return ApiResponse.ok(calls.call(request));
    }

    @PostMapping("/{callId}/take")
    public ApiResponse<HelpCalls.Call> take(@PathVariable("callId") String callId) {
        return ApiResponse.ok(calls.take(callId));
    }

    @PostMapping("/{callId}/close")
    public ApiResponse<HelpCalls.Call> close(@PathVariable("callId") String callId, @RequestBody HelpCalls.CloseRequest request) {
        return ApiResponse.ok(calls.close(callId, request.done()));
    }

    @PostMapping("/{callId}/withdraw")
    public ApiResponse<HelpCalls.Call> withdraw(@PathVariable("callId") String callId) {
        return ApiResponse.ok(calls.withdraw(callId));
    }
}
