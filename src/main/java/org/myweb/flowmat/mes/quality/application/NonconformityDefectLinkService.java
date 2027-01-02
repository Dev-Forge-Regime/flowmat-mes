package org.myweb.flowmat.mes.quality.application;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.myweb.flowmat.mes.identity.ProjectAccess;
import org.myweb.flowmat.mes.quality.api.dto.response.NonconformityDefectLinkResponse;
import org.myweb.flowmat.mes.quality.domain.entity.DefectLog;
import org.myweb.flowmat.mes.quality.domain.entity.Nonconformity;
import org.myweb.flowmat.mes.quality.domain.entity.NonconformityDefect;
import org.myweb.flowmat.mes.quality.repository.DefectLogRepository;
import org.myweb.flowmat.mes.quality.repository.NonconformityDefectRepository;
import org.myweb.flowmat.mes.quality.repository.NonconformityRepository;
import org.myweb.flowmat.mes.global.BusinessException;
import org.myweb.flowmat.mes.global.ErrorCode;
import org.myweb.flowmat.mes.global.paging.ListPredicates;
import org.myweb.flowmat.mes.global.util.InBatches;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Which nonconformity holds each of a project's defects (docs/domain/nonconformity.md), so the defect list of a job or a
 * LOT can show the NCR number and offer only the defects that are free to gather. Cancelling a nonconformity lets its
 * defects go (N9), so only open and closed ones appear.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class NonconformityDefectLinkService {

    private final NonconformityRepository nonconformityRepository;
    private final NonconformityDefectRepository nonconformityDefectRepository;
    private final DefectLogRepository defectLogRepository;
    private final ProjectAccess projectAccessService;

    /** Of the whole project, or only of the defects of one job or LOT. */
    public List<NonconformityDefectLinkResponse> links(String projectId, String jobId, String lotId) {
        if (projectId == null || projectId.isBlank()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "projectId is required.");
        }
        projectAccessService.requireRead(projectId);
        String job = trimToNull(jobId);
        String lot = trimToNull(lotId);
        return job == null && lot == null
            ? links(nonconformityRepository.findAllByProjectIdOrderByRaisedAtDesc(projectId),
                held -> InBatches.of(held.keySet(), nonconformityDefectRepository::findAllByNonconformityIdIn))
            : linksOfDefects(projectId, job, lot);
    }

    private List<NonconformityDefectLinkResponse> linksOfDefects(String projectId, String job, String lot) {
        Map<String, String> wanted = new LinkedHashMap<>();
        wanted.put("projectId", projectId);
        wanted.put("jobId", job);
        wanted.put("lotId", lot);
        List<String> defects = defectLogRepository.findAll((root, query, cb) -> ListPredicates.equal(cb, root, wanted)).stream()
            .map(DefectLog::getDefectLogId).toList();
        List<NonconformityDefect> links = InBatches.of(defects, nonconformityDefectRepository::findAllByDefectLogIdIn);
        return links(InBatches.of(links.stream().map(NonconformityDefect::getNonconformityId).distinct().toList(), nonconformityRepository::findAllById)
            .stream().filter(ncr -> projectId.equals(ncr.getProjectId())).toList(), held -> links);
    }

    private static List<NonconformityDefectLinkResponse> links(List<Nonconformity> ncrs,
                                                                Function<Map<String, Nonconformity>, List<NonconformityDefect>> linksOf) {
        Map<String, Nonconformity> held = ncrs.stream().collect(Collectors.toMap(Nonconformity::getNonconformityId, Function.identity()));
        return linksOf.apply(held).stream()
            .filter(link -> held.containsKey(link.getNonconformityId()))
            .map(link -> {
                Nonconformity nonconformity = held.get(link.getNonconformityId());
                return new NonconformityDefectLinkResponse(link.getDefectLogId(), nonconformity.getNonconformityId(),
                    nonconformity.getNcrNo(), nonconformity.getStatus());
            })
            .sorted(Comparator.comparing(NonconformityDefectLinkResponse::defectLogId))
            .toList();
    }

    private static String trimToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
