package org.myweb.flowmat.mes.machineday;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;

/** Stretches of time, earliest first and none touching another, so that no moment is counted twice. */
record Spans(List<Span> all) {
    static final Spans NONE = new Spans(List.of());

    record Span(Instant from, Instant to) {
    }

    static Spans of(Instant from, Instant to) {
        return to.isAfter(from) ? new Spans(List.of(new Span(from, to))) : NONE;
    }

    static Spans union(Collection<Spans> some) {
        List<Span> merged = new ArrayList<>();
        some.stream().flatMap(one -> one.all().stream()).sorted(Comparator.comparing(Span::from)).forEach(next -> {
            Span last = merged.isEmpty() ? null : merged.getLast();
            if (last == null || next.from().isAfter(last.to())) {
                merged.add(next);
            } else if (next.to().isAfter(last.to())) {
                merged.set(merged.size() - 1, new Span(last.from(), next.to()));
            }
        });
        return new Spans(List.copyOf(merged));
    }

    Spans and(Spans other) {
        return union(List.of(this, other));
    }

    /** What both have. */
    Spans within(Spans other) {
        List<Span> shared = new ArrayList<>();
        int mine = 0;
        int theirs = 0;
        while (mine < all.size() && theirs < other.all.size()) {
            Span one = all.get(mine);
            Span two = other.all.get(theirs);
            Instant from = one.from().isAfter(two.from()) ? one.from() : two.from();
            Instant to = one.to().isBefore(two.to()) ? one.to() : two.to();
            if (to.isAfter(from)) {
                shared.add(new Span(from, to));
            }
            if (one.to().isBefore(two.to())) {
                mine++;
            } else {
                theirs++;
            }
        }
        return new Spans(shared);
    }

    Spans within(Instant from, Instant to) {
        return within(of(from, to));
    }

    Spans less(Spans other) {
        List<Span> left = new ArrayList<>();
        for (Span one : all) {
            Instant at = one.from();
            for (Span hole : other.all) {
                if (!hole.to().isAfter(at)) {
                    continue;
                }
                if (!hole.from().isBefore(one.to())) {
                    break;
                }
                if (hole.from().isAfter(at)) {
                    left.add(new Span(at, hole.from()));
                }
                at = hole.to();
            }
            if (one.to().isAfter(at)) {
                left.add(new Span(at, one.to()));
            }
        }
        return new Spans(left);
    }

    long seconds() {
        return all.stream().mapToLong(one -> Duration.between(one.from(), one.to()).getSeconds()).sum();
    }

    boolean isEmpty() {
        return all.isEmpty();
    }
}
