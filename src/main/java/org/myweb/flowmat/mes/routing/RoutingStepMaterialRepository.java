package org.myweb.flowmat.mes.routing;

import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RoutingStepMaterialRepository extends JpaRepository<RoutingStepMaterial, String> {

    List<RoutingStepMaterial> findAllByRoutingStepIdInOrderByLineNo(Collection<String> stepIds);
}
