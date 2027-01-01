package org.myweb.flowmat.mes.workforce.repository;

import java.util.List;
import org.myweb.flowmat.mes.workforce.domain.entity.WorkerScheduleHistory;
import org.springframework.data.jpa.repository.JpaRepository;

public interface WorkerScheduleHistoryRepository extends JpaRepository<WorkerScheduleHistory, String> {
    List<WorkerScheduleHistory> findTop100ByProjectIdAndUserIdOrderBySavedAtDescHistoryIdDesc(String projectId, String userId);
}
