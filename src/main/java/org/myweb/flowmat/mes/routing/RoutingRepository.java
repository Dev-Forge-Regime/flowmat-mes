package org.myweb.flowmat.mes.routing;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface RoutingRepository extends JpaRepository<Routing, String> {

    List<Routing> findAllByProjectId(String projectId);

    Optional<Routing> findByProjectIdAndItemId(String projectId, String itemId);

    /** Every change to a routing or its revisions takes this lock first, so changes to one routing happen one after another. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from Routing r where r.routingId = :routingId")
    Optional<Routing> lock(String routingId);
}
