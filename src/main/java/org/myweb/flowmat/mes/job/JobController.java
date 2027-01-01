package org.myweb.flowmat.mes.job;

import java.time.LocalDate;
import java.util.List;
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
@RequestMapping("/api")
@RequiredArgsConstructor
public class JobController {
    private final JobService jobs;

    @GetMapping("/jobs")
    public ApiResponse<List<JobResponse>> board(@RequestParam("projectId") String projectId,
        @RequestParam(value = "upTo", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate upTo) {
        return ApiResponse.ok(jobs.board(projectId, upTo));
    }

    @PostMapping("/jobs")
    public ApiResponse<JobResponse> create(@RequestBody JobCreateRequest request) {
        return ApiResponse.ok(jobs.create(request));
    }

    @PostMapping("/jobs/{jobId}/cancel")
    public ApiResponse<JobResponse> cancel(@PathVariable("jobId") String jobId, @RequestBody JobCancelRequest request) {
        return ApiResponse.ok(jobs.cancel(jobId, request));
    }

    @PostMapping("/job-steps/{jobStepId}/events")
    public ApiResponse<JobResponse> press(@PathVariable("jobStepId") String jobStepId, @RequestBody StepEventRequest request) {
        return ApiResponse.ok(jobs.press(jobStepId, request));
    }

    @PostMapping("/job-steps/{jobStepId}/checks")
    public ApiResponse<JobResponse> check(@PathVariable("jobStepId") String jobStepId, @RequestBody StepCheckRequest request) {
        return ApiResponse.ok(jobs.check(jobStepId, request));
    }
}
