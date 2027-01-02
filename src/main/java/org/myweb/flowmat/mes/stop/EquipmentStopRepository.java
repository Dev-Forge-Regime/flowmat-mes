package org.myweb.flowmat.mes.stop;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface EquipmentStopRepository extends JpaRepository<EquipmentStop, String> {

    /** Every change to a machine's stops takes this lock first and holds it until the transaction ends. */
    @Query(value = "select 1 from pg_advisory_xact_lock(hashtext('equipment-stop|' || :equipmentId))", nativeQuery = true)
    Integer lockMachine(String equipmentId);

    Optional<EquipmentStop> findByProjectIdAndRequestId(String projectId, String requestId);

    /** The machine's stops, cancelled ones aside, that share time with [from, to). */
    @Query("""
        select s from EquipmentStop s where s.equipmentId = :equipmentId and s.cancelledAt is null
          and s.startedAt < :to and (s.endedAt is null or s.endedAt > :from) order by s.startedAt""")
    List<EquipmentStop> findOverlapping(String equipmentId, OffsetDateTime from, OffsetDateTime to);

    /** The project's stops in [from, to) and those that last, newest first, cancelled ones too. */
    @Query("""
        select s from EquipmentStop s where s.projectId = :projectId
          and ((s.startedAt < :to and (s.endedAt is null or s.endedAt > :from)) or (s.endedAt is null and s.cancelledAt is null))
        order by s.startedAt desc, s.stopId""")
    List<EquipmentStop> findIn(String projectId, OffsetDateTime from, OffsetDateTime to);
}
