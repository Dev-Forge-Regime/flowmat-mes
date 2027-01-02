package org.myweb.flowmat.mes.routing;

import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface RoutingStepMaterialRepository extends JpaRepository<RoutingStepMaterial, String> {

    List<RoutingStepMaterial> findAllByRoutingStepIdInOrderByLineNo(Collection<String> stepIds);

    @Query("select count(m) > 0 from RoutingStepMaterial m join RoutingStep s on s.routingStepId = m.routingStepId"
        + " where s.routingRevisionId = :revisionId and m.itemId = :itemId")
    boolean isUsedBy(String revisionId, String itemId);
}
