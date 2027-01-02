package org.myweb.flowmat.mes.machineday;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.myweb.flowmat.mes.machineday.Spans.Span;
import org.myweb.flowmat.mes.machineday.StepPresses.Press;

/** What the presses on one step say: when it ran, when it was paused and why, and what was made when. */
final class StepWork {
    /** Longer than people work on without touching the screen. */
    private static final Duration LONG = Duration.ofHours(4);
    /** Anything of the step: its names and its standard time. */
    final Press about;
    final List<Span> runs = new ArrayList<>();
    final List<Pause> pauses = new ArrayList<>();
    private final List<Instant> presses = new ArrayList<>();
    private final List<Made> made = new ArrayList<>();
    /** Running still, so that the end of the last run is now and not a press. */
    private final boolean runsNow;

    record Pause(String reasonId, String reasonName, Instant from, Instant to) {
    }

    record Made(Instant at, BigDecimal good, BigDecimal defect) {
    }

    /** @param some the step's presses in the order they were made */
    StepWork(List<Press> some, Instant now) {
        about = some.getFirst();
        Instant running = null;
        Press paused = null;
        for (Press one : some) {
            Instant at = one.at().toInstant();
            presses.add(at);
            if (running != null && ("pause".equals(one.kind()) || "finish".equals(one.kind()))) {
                runs.add(new Span(running, at));
                running = null;
            }
            if (paused != null && ("start".equals(one.kind()) || "finish".equals(one.kind()))) {
                pauses.add(pause(paused, at));
                paused = null;
            }
            if ("start".equals(one.kind())) {
                running = at;
            } else if ("pause".equals(one.kind())) {
                paused = one;
            }
            write(one, at);
        }
        runsNow = running != null;
        if (runsNow) {
            runs.add(new Span(running, now));
        }
        if (paused != null) {
            pauses.add(pause(paused, about.cancelledAt() == null ? now : about.cancelledAt().toInstant()));
        }
    }

    private static Pause pause(Press press, Instant to) {
        return new Pause(press.reasonId(), press.reasonName(), press.at().toInstant(), to);
    }

    /** A correction belongs to what it corrects: it takes from what was written last, and adds to that. */
    private void write(Press one, Instant at) {
        boolean correction = "correct".equals(one.kind()) && !made.isEmpty();
        if (!correction) {
            if (one.good().signum() != 0 || one.defect().signum() != 0) {
                made.add(new Made(at, one.good(), one.defect()));
            }
            return;
        }
        BigDecimal good = one.good();
        BigDecimal defect = one.defect();
        for (int i = made.size() - 1; i >= 0 && (good.signum() != 0 || defect.signum() != 0); i--) {
            Made before = made.get(i);
            BigDecimal goodLeft = before.good().add(good).max(BigDecimal.ZERO);
            BigDecimal defectLeft = before.defect().add(defect).max(BigDecimal.ZERO);
            good = good.add(before.good()).subtract(goodLeft);
            defect = defect.add(before.defect()).subtract(defectLeft);
            made.set(i, new Made(before.at(), goodLeft, defectLeft));
        }
    }

    /**
     * When the step was worked on: all of its runs inside the planned time. Outside it a run counts only as far as a press in that same
     * stretch shows that somebody was there, so that a job left running over lunch or through the night is not work.
     */
    Spans worked(Spans planned, Spans outside) {
        List<Spans> some = new ArrayList<>();
        for (int i = 0; i < runs.size(); i++) {
            Span run = runs.get(i);
            boolean ended = !(runsNow && i == runs.size() - 1);
            some.add(Spans.of(run.from(), run.to()).within(planned));
            for (Span gap : outside.all()) {
                Instant from = later(run.from(), gap.from());
                Instant to = earlier(run.to(), gap.to());
                boolean endedHere = ended && run.to().isBefore(gap.to());
                boolean begunHere = !run.from().isBefore(gap.from());
                if (!endedHere && !begunHere) {
                    Instant limit = to;
                    to = presses.stream().filter(at -> at.isAfter(from) && at.isBefore(limit)).max(Instant::compareTo).orElse(from);
                }
                some.add(Spans.of(from, to));
            }
        }
        return Spans.union(some);
    }

    /** The parts of {@link #worked} that were begun outside the planned time and went on for hours without a press: perhaps nobody paused it. */
    Spans leftOn(Spans outside) {
        List<Spans> some = new ArrayList<>();
        for (int i = 0; i < runs.size(); i++) {
            Span run = runs.get(i);
            boolean ended = !(runsNow && i == runs.size() - 1);
            for (Span gap : outside.all()) {
                boolean begunHere = !run.from().isBefore(gap.from()) && run.from().isBefore(gap.to());
                if (begunHere && !(ended && run.to().isBefore(gap.to()))) {
                    Instant to = earlier(run.to(), gap.to());
                    Instant last = presses.stream().filter(at -> !at.isBefore(run.from()) && at.isBefore(to)).max(Instant::compareTo).orElse(run.from());
                    if (Duration.between(last, to).compareTo(LONG) > 0) {
                        some.add(Spans.of(last, to));
                    }
                }
            }
        }
        return Spans.union(some);
    }

    Spans ran() {
        return Spans.union(runs.stream().map(one -> Spans.of(one.from(), one.to())).toList());
    }

    boolean begunIn(Instant from, Instant to) {
        return !runs.isEmpty() && !runs.getFirst().from().isBefore(from) && runs.getFirst().from().isBefore(to);
    }

    /** What was made by what was written down in [from, to). */
    Made madeIn(Instant from, Instant to) {
        BigDecimal good = BigDecimal.ZERO;
        BigDecimal defect = BigDecimal.ZERO;
        for (Made one : made) {
            if (!one.at().isBefore(from) && one.at().isBefore(to)) {
                good = good.add(one.good());
                defect = defect.add(one.defect());
            }
        }
        return new Made(from, good, defect);
    }

    private static Instant later(Instant one, Instant other) {
        return one.isAfter(other) ? one : other;
    }

    private static Instant earlier(Instant one, Instant other) {
        return one.isBefore(other) ? one : other;
    }
}
