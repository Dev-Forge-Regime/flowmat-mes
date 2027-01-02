package org.myweb.flowmat.mes.project;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashSet;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import org.myweb.flowmat.mes.global.BusinessException;
import org.myweb.flowmat.mes.global.ErrorCode;
import org.myweb.flowmat.mes.identity.flowmat.CallerToken;
import org.myweb.flowmat.mes.identity.flowmat.FlowMatClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/** {@code GET /projects/{id}} and {@code GET /holidays?projectId=} as the caller, each asked once for a request. */
@Component
public class FlowMatProjectCalendar implements ProjectCalendar {
    private final FlowMatClient flowMat;
    private final ZoneId fallback;

    public FlowMatProjectCalendar(FlowMatClient flowMat, @Value("${mes.zone:Asia/Seoul}") ZoneId fallback) {
        this.flowMat = flowMat;
        this.fallback = fallback;
    }

    @Override
    public ZoneId zone(String projectId) {
        return once("mes.zone." + projectId, ZoneId.class, () -> {
            String zone = flowMat.get("/projects/{projectId}", projectId).path("timeZone").asString("");
            try {
                return zone.isBlank() ? fallback : ZoneId.of(zone);
            } catch (DateTimeException e) {
                throw new BusinessException(ErrorCode.BAD_GATEWAY);
            }
        });
    }

    @Override
    public Set<LocalDate> holidays(String projectId, LocalDate first, LocalDate last) {
        return once("mes.holidays." + projectId, Holidays.class, () -> read(projectId)).days().stream()
            .filter(day -> !day.isBefore(first) && !day.isAfter(last)).collect(Collectors.toUnmodifiableSet());
    }

    @Override
    public void prepareDays(String projectId) {
        zone(projectId);
        holidays(projectId, LocalDate.EPOCH, LocalDate.EPOCH);
    }

    private record Holidays(Set<LocalDate> days) {
    }

    private Holidays read(String projectId) {
        try {
            Set<LocalDate> days = new HashSet<>();
            for (JsonNode holiday : flowMat.get("/holidays?projectId={projectId}", projectId)) {
                days.add(LocalDate.parse(holiday.path("date").asString("")));
            }
            return new Holidays(Set.copyOf(days));
        } catch (DateTimeException e) {
            // A date this service cannot read would otherwise be worked through as an ordinary day.
            throw new BusinessException(ErrorCode.BAD_GATEWAY);
        }
    }

    private static <T> T once(String key, Class<T> type, Supplier<T> ask) {
        return CallerToken.remembered(key).filter(type::isInstance).map(type::cast).orElseGet(() -> {
            T answer = ask.get();
            CallerToken.remember(key, answer);
            return answer;
        });
    }
}
