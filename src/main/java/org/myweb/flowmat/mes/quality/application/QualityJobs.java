package org.myweb.flowmat.mes.quality.application;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.myweb.flowmat.mes.global.util.InBatches;
import org.myweb.flowmat.mes.job.Job;
import org.myweb.flowmat.mes.job.JobRepository;
import org.myweb.flowmat.mes.routing.RoutingStepMaterialRepository;
import org.springframework.stereotype.Component;

/** The jobs quality records are about. A job stands where FlowMat has a production run. */
@Component
@RequiredArgsConstructor
class QualityJobs {
    private final JobRepository jobs;
    private final RoutingStepMaterialRepository materials;

    Optional<JobView> findProjectJob(String projectId, String jobId) {
        return findJob(jobId).filter(one -> projectId.equals(one.projectId()));
    }

    Optional<JobView> findJob(String jobId) {
        return jobs.findById(jobId).map(QualityJobs::view);
    }

    Map<String, JobView> findJobs(Collection<String> jobIds) {
        return InBatches.of(jobIds, jobs::findAllById).stream().map(QualityJobs::view)
            .collect(Collectors.toMap(JobView::jobId, Function.identity()));
    }

    /** Whether the job makes the item, or its routing uses it. */
    boolean concerns(JobView job, String itemId) {
        return itemId.equals(job.targetItemId()) || materials.isUsedBy(job.routingRevisionId(), itemId);
    }

    private static JobView view(Job one) {
        return new JobView(one.getJobId(), one.getProjectId(), one.getJobNo(), one.getItemId(), one.getRoutingRevisionId());
    }
}
