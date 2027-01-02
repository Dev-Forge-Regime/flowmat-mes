package org.myweb.flowmat.mes.handover;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.myweb.flowmat.mes.handover.ShiftTimes.Time;
import org.myweb.flowmat.mes.workforce.application.publicapi.WorkerTime;

class ShiftTimesTest {
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final LocalDate DAY = LocalDate.of(2026, 5, 4);

    private static Instant at(String time) {
        return OffsetDateTime.parse("2026-05-" + time + ":00+09:00").toInstant();
    }

    /** "04T09:00", "04T12:00", ... as from and to in turn. */
    private static WorkerTime person(String... times) {
        return new WorkerTime(true, IntStream.range(0, times.length / 2).mapToObj(i -> new WorkerTime.Span(at(times[2 * i]), at(times[2 * i + 1]))).toList());
    }

    private static List<String> shifts(WorkerTime... people) {
        return ShiftTimes.of(List.of(people), DAY, DAY.plusDays(1), SEOUL).stream()
            .map(one -> one.day().getDayOfMonth() + " " + one.start().atZone(SEOUL).toLocalTime() + "-" + one.end().atZone(SEOUL).toLocalTime()).toList();
    }

    @Test
    void peopleOfOneShiftMakeOneAndLunchDoesNotEndIt() {
        assertThat(shifts(person("04T09:00", "04T12:00", "04T13:00", "04T18:00"), person("04T08:30", "04T17:30"), person("04T14:00", "04T22:00")))
            .containsExactly("4 08:30-18:00", "4 14:00-22:00");
    }

    @Test
    void aNightShiftBelongsToTheDayItBegins() {
        assertThat(shifts(person("03T22:00", "04T06:00", "04T22:00", "05T06:00"), person("04T06:00", "04T14:00")))
            .containsExactly("4 06:00-14:00", "4 22:00-06:00");
        Time night = ShiftTimes.of(List.of(person("04T22:00", "05T06:00")), DAY, DAY, SEOUL).getFirst();
        assertThat(night.day()).isEqualTo(DAY);
        assertThat(ShiftTimes.wholeDay(DAY, SEOUL).sameAs(night)).isFalse();
    }
}
