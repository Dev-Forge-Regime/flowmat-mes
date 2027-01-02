package org.myweb.flowmat.mes.machinecheck;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

/** What the daily checks answer with and are asked with (docs/machine-check.md). */
public final class MachineCheckViews {
    private MachineCheckViews() {
    }

    /** Something to look at ({@code measured}: a number is written down, and the limits say whether it is right). */
    public record Item(String itemId, int itemNo, String question, boolean measured, String unit, BigDecimal lowerLimit, BigDecimal upperLimit) {
        boolean holds(BigDecimal value) {
            return (lowerLimit == null || value.compareTo(lowerLimit) >= 0) && (upperLimit == null || value.compareTo(upperLimit) <= 0);
        }
    }

    /** One version of a machine's list. Without items, nothing is checked from {@code effectiveFrom} on. */
    public record CheckList(String listId, int versionNo, LocalDate effectiveFrom, String createdBy, List<Item> items) {
    }

    public record Fix(String done, String doneBy, OffsetDateTime doneAt) {
    }

    /** {@code replacesId} and {@code replaceReason}: the answer it corrects and why. {@code replaced}: corrected itself, and no longer counts. */
    public record Answer(String answerId, String itemId, BigDecimal value, boolean passed, String note, String answeredBy, OffsetDateTime answeredAt,
                         String replacesId, String replaceReason, boolean replaced, Fix fix) {
    }

    /** {@code answers}: in the order they were given, corrected ones too. */
    public record Sheet(String sheetId, String equipmentId, LocalDate day, String listId, String checkedBy, OffsetDateTime checkedAt, List<Answer> answers) {
    }

    /** {@code state}: done, waiting (today and not done), missed, off (no work on it), none (no list), or future. */
    public record Day(LocalDate day, String state, Sheet sheet) {
    }

    /**
     * @param latest the newest version, which comes into force tomorrow when today's check was done with another one
     * @param missed days of the last seven on which the check was not done
     */
    public record Machine(String equipmentId, String equipmentName, String state, CheckList list, CheckList latest, Sheet sheet, List<LocalDate> missed) {
    }

    /** Something wrong that nobody has written an answer to yet. */
    public record Wrong(String answerId, String equipmentId, String equipmentName, LocalDate day, String question, BigDecimal value, String unit,
                        BigDecimal lowerLimit, BigDecimal upperLimit, String note, String answeredBy, OffsetDateTime answeredAt) {
    }

    public record Today(LocalDate day, List<Machine> machines, List<Wrong> wrong) {
    }

    /** {@code lists}: every version in force on some day of the month, earliest first. */
    public record Month(String equipmentId, String equipmentName, String month, List<CheckList> lists, List<Day> days) {
    }

    public record ListRequest(Integer expectedVersion, List<ItemRequest> items) {
    }

    public record ItemRequest(String question, Boolean measured, String unit, BigDecimal lowerLimit, BigDecimal upperLimit) {
    }

    public record SheetRequest(String requestId, LocalDate day, String listId, List<AnswerRequest> answers) {
    }

    /** {@code passed} only where nothing is measured. */
    public record AnswerRequest(String itemId, BigDecimal value, Boolean passed, String note) {
    }

    public record CorrectionRequest(String requestId, BigDecimal value, Boolean passed, String note, String reason) {
    }

    public record FixRequest(String done) {
    }
}
