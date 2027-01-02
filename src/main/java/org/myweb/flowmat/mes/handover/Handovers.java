package org.myweb.flowmat.mes.handover;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

/** What the shift handover answers with and is asked with (docs/handover.md). */
public final class Handovers {
    private Handovers() {
    }

    /**
     * One thing the next shift should know.
     *
     * @param key the same thing has the same key whenever the page is made
     * @param kind standing, job, check_wrong, check_undone, call or left_on
     * @param since when it began, where that is known
     * @param by who wrote it down, or null
     * @param goes who is on the way to a call, or null
     */
    public record Line(String key, String kind, String title, String detail, OffsetDateTime since, String by, String goes) {
    }

    /** {@code state}: none, handed or confirmed. {@code wholeDay}: no shifts are known for the day. */
    public record Shift(LocalDate day, OffsetDateTime start, OffsetDateTime end, boolean wholeDay, String state, String handedBy) {
    }

    public record Note(String noteId, String note, String addedBy, OffsetDateTime addedAt) {
    }

    /** {@code lines}, {@code note}: as they were at {@code handedAt}. {@code notes}: added later. */
    public record Handover(String handoverId, String handedBy, OffsetDateTime handedAt, String note, List<Line> lines, List<Note> notes,
                           String confirmedBy, OffsetDateTime confirmedAt) {
    }

    public record Changed(Line before, Line now) {
    }

    /** What is different now from what was handed over. */
    public record Changes(List<Line> gone, List<Line> added, List<Changed> changed) {
    }

    /**
     * @param shifts those begun in the last days, newest first
     * @param shift the one this page is about
     * @param live what the page would say now
     * @param handover null when it was not handed over
     * @param changes null without a handover
     * @param open whether the shift can still be handed over
     */
    public record Page(OffsetDateTime readAt, List<Shift> shifts, Shift shift, List<Line> live, Handover handover, Changes changes, boolean open) {
    }

    public record HandRequest(String projectId, String requestId, OffsetDateTime start, String note) {
    }

    public record NoteRequest(String requestId, String note) {
    }
}
