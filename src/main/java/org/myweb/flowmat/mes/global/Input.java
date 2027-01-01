package org.myweb.flowmat.mes.global;

import java.math.BigDecimal;

/** Checks on what a request carries. Each refusal is a 400 that names the field as people know it. */
public final class Input {
    private static final int QUANTITY_SCALE = 6;
    private static final int QUANTITY_INTEGER_DIGITS = 12;

    private Input() {
    }

    public static BusinessException bad(String message) {
        return new BusinessException(ErrorCode.BAD_REQUEST, message);
    }

    /** The trimmed text; refuses a missing, blank, too long or unstorable one. */
    public static String required(String value, String label, int max) {
        String text = optional(value, label, max);
        if (text == null) {
            throw bad(label + "을(를) 입력하세요.");
        }
        return text;
    }

    /** The trimmed text, or null when there is none. */
    public static String optional(String value, String label, int max) {
        if (value == null) {
            return null;
        }
        requireStorable(value, label);
        String text = value.trim();
        if (text.length() > max) {
            throw bad(label + "은(는) " + max + "자까지입니다.");
        }
        return text.isEmpty() ? null : text;
    }

    /** A quantity above 0 with at most 12 digits before the point and 6 after. */
    public static BigDecimal positive(BigDecimal value, String label) {
        BigDecimal number = notNegative(value, label);
        if (number.signum() == 0) {
            throw bad(label + "은(는) 0보다 커야 합니다.");
        }
        return number;
    }

    /** As {@link #positive}, but 0 is allowed. */
    public static BigDecimal notNegative(BigDecimal value, String label) {
        if (value == null) {
            throw bad(label + "을(를) 입력하세요.");
        }
        BigDecimal number = plain(value);
        if (number.signum() < 0) {
            throw bad(label + "은(는) 0 이상이어야 합니다.");
        }
        if (number.scale() > QUANTITY_SCALE || number.precision() - number.scale() > QUANTITY_INTEGER_DIGITS) {
            throw bad(label + "은(는) 정수 " + QUANTITY_INTEGER_DIGITS + "자리, 소수 " + QUANTITY_SCALE + "자리까지입니다.");
        }
        return number;
    }

    /** A number of either sign with at most 12 digits before the point and 6 after, or null when there is none. */
    public static BigDecimal number(BigDecimal value, String label) {
        if (value == null) {
            return null;
        }
        notNegative(value.abs(), label);
        return plain(value);
    }

    /** The same number without trailing zeros and without an exponent, as it is shown. */
    public static BigDecimal plain(BigDecimal value) {
        if (value == null) {
            return null;
        }
        // An absurd exponent would expand to millions of digits; keep it as it is, the digit check refuses it.
        BigDecimal stripped = value.stripTrailingZeros();
        return stripped.scale() < 0 && stripped.scale() > -100 ? stripped.setScale(0) : stripped;
    }

    /** PostgreSQL cannot store a NUL or half of a UTF-16 pair. */
    private static void requireStorable(String value, String label) {
        for (int index = 0; index < value.length(); index++) {
            char character = value.charAt(index);
            boolean pair = Character.isHighSurrogate(character) && index + 1 < value.length()
                && Character.isLowSurrogate(value.charAt(index + 1));
            if (character == 0 || (Character.isSurrogate(character) && !pair)) {
                throw bad(label + "에 저장할 수 없는 글자가 있습니다.");
            }
            if (pair) {
                index++;
            }
        }
    }
}
