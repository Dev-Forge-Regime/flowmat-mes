package org.myweb.flowmat.mes.routing;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface RoutingStepRepository extends JpaRepository<RoutingStep, String> {

    List<RoutingStep> findAllByRoutingRevisionIdOrderByStepNo(String revisionId);

    /** The steps' materials go with them (ON DELETE CASCADE). */
    @Modifying(flushAutomatically = true)
    @Query("delete from RoutingStep s where s.routingRevisionId = :revisionId")
    void deleteSteps(String revisionId);
}
