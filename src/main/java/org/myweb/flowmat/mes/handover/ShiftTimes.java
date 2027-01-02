package org.myweb.flowmat.mes.handover;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import org.myweb.flowmat.mes.workforce.application.publicapi.WorkerTime;

/**
 * The shifts of a factory, made from the hours of its people. A break of up to two hours does not end a person's shift, and people whose
 * hours share more than half of the shorter one's are on the same shift. A shift belongs to the day on which it begins.
 */
final class ShiftTimes {
    private static final Duration BREAK = Duration.ofHours(2);

    private ShiftTimes() {
    }

    record Time(LocalDate day, Instant start, Instant end, boolean wholeDay) {
        boolean sameAs(Time other) {
            Instant from = start.isAfter(other.start) ? start : other.start;
            Instant to = end.isBefore(other.end) ? end : other.end;
            Duration shorter = Duration.between(start, end).compareTo(Duration.between(other.start, other.end)) < 0 ? Duration.between(start, end)
                : Duration.between(other.start, other.end);
            return day.equals(other.day) && Duration.between(from, to).multipliedBy(2).compareTo(shorter) > 0;
        }
    }

    static Time wholeDay(LocalDate day, ZoneId zone) {
        return new Time(day, day.atStartOfDay(zone).toInstant(), day.plusDays(1).atStartOfDay(zone).toInstant(), true);
    }

    /** Those that begin from {@code first} to {@code last}, earliest first. The people's time must reach a day further on both sides. */
    static List<Time> of(Collection<WorkerTime> people, LocalDate first, LocalDate last, ZoneId zone) {
        List<Time> each = new ArrayList<>();
        for (WorkerTime one : people) {
            Instant start = null;
            Instant end = null;
            for (WorkerTime.Span span : one.spans()) {
                if (end != null && Duration.between(end, span.start()).compareTo(BREAK) <= 0) {
                    end = span.end();
                    continue;
                }
                add(each, start, end, zone);
                start = span.start();
                end = span.end();
            }
            add(each, start, end, zone);
        }
        List<Time> shifts = new ArrayList<>();
        each.stream().filter(one -> !one.day().isBefore(first) && !one.day().isAfter(last)).sorted(Comparator.comparing(Time::start).thenComparing(Time::end))
            .forEach(one -> {
                for (int i = 0; i < shifts.size(); i++) {
                    Time shift = shifts.get(i);
                    if (shift.sameAs(one)) {
                        shifts.set(i, new Time(shift.day(), shift.start(), one.end().isAfter(shift.end()) ? one.end() : shift.end(), false));
                        return;
                    }
                }
                shifts.add(one);
            });
        return shifts;
    }

    private static void add(List<Time> all, Instant start, Instant end, ZoneId zone) {
        if (start != null) {
            all.add(new Time(start.atZone(zone).toLocalDate(), start, end, false));
        }
    }
}
