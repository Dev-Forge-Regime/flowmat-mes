package org.myweb.flowmat.mes.quality.application;

import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import org.myweb.flowmat.mes.identity.ProjectAccess;
import org.myweb.flowmat.mes.identity.SignIn;
import org.myweb.flowmat.mes.job.Job;
import org.myweb.flowmat.mes.job.JobRepository;
import org.myweb.flowmat.mes.lot.LotSource;
import org.myweb.flowmat.mes.project.ProjectCalendar;
import org.myweb.flowmat.mes.project.ProjectMembers;
import org.myweb.flowmat.mes.quality.domain.entity.DefectLog;
import org.myweb.flowmat.mes.quality.domain.entity.InspectionStandard;
import org.myweb.flowmat.mes.quality.domain.entity.LotHold;
import org.myweb.flowmat.mes.quality.domain.entity.Nonconformity;
import org.myweb.flowmat.mes.quality.domain.entity.QualityInspection;
import org.myweb.flowmat.mes.quality.repository.DefectLogRepository;
import org.myweb.flowmat.mes.quality.repository.InspectionStandardRepository;
import org.myweb.flowmat.mes.quality.repository.LotHoldRepository;
import org.myweb.flowmat.mes.quality.repository.NonconformityRepository;
import org.myweb.flowmat.mes.quality.repository.QualityInspectionRepository;
import org.springframework.stereotype.Component;

/**
 * Asks FlowMat what a request about quality needs before its service opens a transaction, so that no check waits for the network
 * while it holds a connection or a lock. The services still decide who may do what.
 */
@Component
@RequiredArgsConstructor
public class QualityAccess {
    private final SignIn signIn;
    private final ProjectAccess access;
    private final ProjectMembers members;
    private final ProjectCalendar calendar;
    private final LotSource lots;
    private final InspectionStandardRepository standards;
    private final QualityInspectionRepository inspections;
    private final DefectLogRepository defects;
    private final NonconformityRepository nonconformities;
    private final JobRepository jobs;
    private final LotHoldRepository holds;

    public void project(String projectId) {
        signIn.requireUserId();
        if (projectId != null && !projectId.isBlank()) {
            String project = projectId.trim();
            access.prepare(project);
            members.prepareMembers(project);
            calendar.prepareDays(project);
        }
    }

    public void projectAndLot(String projectId, String lotId) {
        project(projectId);
        if (projectId != null && lotId != null && !lotId.isBlank()) {
            lots.findProjectLot(projectId.trim(), lotId.trim());
        }
    }

    /** The LOT of a defect can come from its inspection. */
    public void defectOf(String projectId, String lotId, String inspectionId) {
        signIn.requireUserId();
        projectAndLot(projectId, lotId != null && !lotId.isBlank() || inspectionId == null ? lotId
            : inspections.findById(inspectionId.trim()).map(QualityInspection::getLotId).orElse(null));
    }

    /** The LOT of a nonconformity can come from its first defect. */
    public void nonconformityOf(String projectId, String lotId, List<String> defectLogIds) {
        signIn.requireUserId();
        projectAndLot(projectId, lotId != null && !lotId.isBlank() || defectLogIds == null ? lotId
            : defectLogIds.stream().filter(one -> one != null && !one.isBlank()).findFirst().flatMap(one -> defects.findById(one.trim()))
                .map(DefectLog::getLotId).orElse(null));
    }

    public void standard(String standardId) {
        of(() -> standards.findById(standardId).map(InspectionStandard::getProjectId));
    }

    public void hold(String holdId) {
        of(() -> holds.findById(holdId).map(LotHold::getProjectId));
    }

    public void defect(String defectLogId) {
        of(() -> defects.findById(defectLogId).map(DefectLog::getProjectId));
    }

    public void nonconformity(String nonconformityId) {
        of(() -> nonconformities.findById(nonconformityId).map(Nonconformity::getProjectId));
    }

    public void job(String jobId) {
        of(() -> jobs.findById(jobId).map(Job::getProjectId));
    }

    /** Signed in first, so that nobody else can tell an id that exists from one that does not. An unknown one is the service's 404. */
    private void of(Supplier<Optional<String>> projectId) {
        signIn.requireUserId();
        projectId.get().ifPresent(this::project);
    }
}
