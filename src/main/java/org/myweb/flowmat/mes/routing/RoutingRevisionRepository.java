package org.myweb.flowmat.mes.routing;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface RoutingRevisionRepository extends JpaRepository<RoutingRevision, String> {

    List<RoutingRevision> findAllByRoutingIdOrderByRevisionNoDesc(String routingId);

    List<RoutingRevision> findAllByRoutingIdInOrderByRevisionNoDesc(Collection<String> routingIds);

    /** Only the id, so the row itself is read after the routing's lock is held. */
    @Query("select r.routingId from RoutingRevision r where r.routingRevisionId = :revisionId")
    Optional<String> findRoutingId(String revisionId);

    @Query("select t.projectId from RoutingRevision r join Routing t on t.routingId = r.routingId where r.routingRevisionId = :revisionId")
    Optional<String> findProjectId(String revisionId);

    /** The item's approved revisions, whatever their periods. */
    @Query("""
        select r from RoutingRevision r join Routing t on t.routingId = r.routingId
        where t.projectId = :projectId and t.itemId = :itemId and r.revisionStatus = RoutingStatus.APPROVED""")
    List<RoutingRevision> findApproved(String projectId, String itemId);
}
