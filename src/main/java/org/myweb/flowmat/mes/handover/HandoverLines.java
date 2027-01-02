package org.myweb.flowmat.mes.handover;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.myweb.flowmat.mes.handover.Handovers.Changed;
import org.myweb.flowmat.mes.handover.Handovers.Changes;
import org.myweb.flowmat.mes.handover.Handovers.Line;
import org.myweb.flowmat.mes.helpcall.HelpCallService;
import org.myweb.flowmat.mes.job.JobService;
import org.myweb.flowmat.mes.machinecheck.MachineCheckService;
import org.myweb.flowmat.mes.machinecheck.MachineCheckViews;
import org.myweb.flowmat.mes.machineday.MachineDayService;
import org.myweb.flowmat.mes.stop.StopService;
import org.springframework.stereotype.Component;

/** Makes the page from what the other parts of the service say now, so that it never disagrees with their own screens. */
@Component
@RequiredArgsConstructor
class HandoverLines {
    private static final Map<String, String> CALL = Map.of("material", "자재", "maintenance", "정비", "quality", "품질");
    private static final Map<String, String> STEP = Map.of("ready", "대기", "running", "하는 중", "paused", "멈춤", "done", "끝남");

    private final StopService stops;
    private final JobService jobs;
    private final MachineCheckService checks;
    private final HelpCallService calls;
    private final MachineDayService machineDays;

    /** Each part checks that the caller may read the project. */
    List<Line> of(String projectId, LocalDate day, LocalDate today) {
        List<Line> lines = new ArrayList<>();
        stops.list(projectId, today, today).stops().stream().filter(one -> one.endedAt() == null && one.cancelledBy() == null)
            .forEach(one -> lines.add(new Line("standing|" + one.stopId(), "standing", one.equipmentName(),
                said(one.reasonName() == null ? "사유 없음" : one.reasonName(), one.note()), one.startedAt(), one.startedBy(), null)));
        calls.list(projectId).open().forEach(one -> lines.add(new Line("call|" + one.callId(), "call", one.place() + " " + CALL.get(one.kind()),
            said(one.note()), one.calledAt(), one.calledBy(), one.takenBy())));
        // Also a job begun ahead of its day.
        jobs.board(projectId, today.plusYears(1)).stream().filter(one -> "open".equals(one.status()) && one.steps().stream().anyMatch(step -> !"ready".equals(step.status())))
            .forEach(one -> lines.add(new Line("job|" + one.jobId(), "job", one.jobNo() + "번 " + one.itemName(),
                one.steps().stream().map(step -> step.stepName() + " " + STEP.get(step.status()) + " " + text(step.goodQuantity()) + "/" + text(one.targetQuantity())
                    + (step.defectQuantity().signum() > 0 ? " (불량 " + text(step.defectQuantity()) + ")" : "")).collect(Collectors.joining(", ")), null, null, null)));
        MachineCheckViews.Today check = checks.today(projectId);
        check.wrong().forEach(one -> lines.add(new Line("check_wrong|" + one.answerId(), "check_wrong", one.equipmentName(),
            said(one.question() + (one.value() == null ? "" : " " + text(one.value()) + (one.unit() == null ? "" : " " + one.unit())), one.note()),
            one.answeredAt(), one.answeredBy(), null)));
        check.machines().stream().filter(one -> day.equals(check.day()) ? "waiting".equals(one.state()) : one.missed().contains(day))
            .forEach(one -> lines.add(new Line("check_undone|" + one.equipmentId() + "|" + day, "check_undone", one.equipmentName(), day + " 점검 안 함", null, null, null)));
        // A night shift goes on into the next day.
        LocalDate last = day.plusDays(1).isAfter(today) ? today : day.plusDays(1);
        machineDays.list(projectId, day, last).machines().forEach(one -> one.total().leftOn().forEach(job -> lines.add(
            new Line("left_on|" + one.equipmentId() + "|" + job, "left_on", one.equipmentName(), job + " · 교대 밖에서 네 시간 넘게 아무도 누르지 않음", null, null, null))));
        return lines;
    }

    static Changes changes(List<Line> before, List<Line> now) {
        Map<String, Line> then = before.stream().collect(Collectors.toMap(Line::key, Function.identity(), (one, same) -> one));
        Map<String, Line> present = now.stream().collect(Collectors.toMap(Line::key, Function.identity(), (one, same) -> one));
        return new Changes(before.stream().filter(one -> !present.containsKey(one.key())).toList(), now.stream().filter(one -> !then.containsKey(one.key())).toList(),
            before.stream().filter(one -> present.containsKey(one.key())).map(one -> new Changed(one, present.get(one.key())))
                .filter(one -> !one.before().detail().equals(one.now().detail()) || !Objects.equals(one.before().goes(), one.now().goes())).toList());
    }

    private static String said(String... parts) {
        return Stream.of(parts).filter(Objects::nonNull).collect(Collectors.joining(" · "));
    }

    private static String text(BigDecimal number) {
        return number.stripTrailingZeros().toPlainString();
    }
}
