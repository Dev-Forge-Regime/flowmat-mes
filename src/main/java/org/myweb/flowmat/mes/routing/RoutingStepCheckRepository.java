package org.myweb.flowmat.mes.routing;

import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RoutingStepCheckRepository extends JpaRepository<RoutingStepCheck, String> {

    List<RoutingStepCheck> findAllByRoutingStepIdInOrderByCheckNo(Collection<String> stepIds);
}
