package org.myweb.flowmat.mes.project;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Set;

/** A project's time zone and holidays, which FlowMat keeps. Business dates use this zone. Callers check project access. */
public interface ProjectCalendar {

    ZoneId zone(String projectId);

    /** The project's holidays from {@code first} to {@code last}, both included. */
    Set<LocalDate> holidays(String projectId, LocalDate first, LocalDate last);

    /** Asks now for what the rest of the request may need, so it need not be asked in a transaction. */
    void prepareDays(String projectId);

    default LocalDate today(String projectId) {
        return LocalDate.now(zone(projectId));
    }

    default LocalDate date(String projectId, Instant instant) {
        return instant.atZone(zone(projectId)).toLocalDate();
    }
}
