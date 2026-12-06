package dev.leon.tmcgiue.api;

import java.util.Locale;

/**
 * A range of API versions ({@link TmcgiApi#VERSION}): what a translator works with, and what a TMCGI provides ({@link TmcgiApi#SUPPORTED}). Written as
 * {@code "v1+"} (v1 and every later version), {@code "v1-v3"} (v1 to v3, both included) or {@code "v2"} (only v2). A translator is active when its range and
 * TMCGI's overlap. Immutable.
 */
public final class ApiRange {
    /** The upper end of an open range ("vN+"). */
    public static final int OPEN = Integer.MAX_VALUE;

    private final int min;
    private final int max;

    private ApiRange(int min, int max) {
        this.min = min;
        this.max = max;
    }

    /** vMin to vMax, both included; max {@link #OPEN} for "vMin+". */
    public static ApiRange of(int min, int max) {
        if (min < 1 || max < min) {
            throw new IllegalArgumentException("TMCGI: an API range is v1 or later, its end not before its start: " + min + "-" + max);
        }
        return new ApiRange(min, max);
    }

    /** "vN+": vN and every later version. */
    public static ApiRange from(int min) {
        return of(min, OPEN);
    }

    /**
     * Reads "vN+", "vN-vM" (also "vN-M") or "vN" (case and spaces ignored; the "v" may be left out).
     *
     * @throws IllegalArgumentException for anything else
     */
    public static ApiRange parse(String text) {
        if (text == null) {
            throw new IllegalArgumentException("TMCGI: no API range given");
        }
        String s = text.replace(" ", "").toLowerCase(Locale.ROOT);
        try {
            if (s.endsWith("+")) {
                return from(number(s.substring(0, s.length() - 1)));
            }
            int dash = s.indexOf('-');
            if (dash > 0) {
                return of(number(s.substring(0, dash)), number(s.substring(dash + 1)));
            }
            int only = number(s);
            return of(only, only);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("TMCGI: an API range is \"vN+\", \"vN-vM\" or \"vN\", got \"" + text + "\"");
        }
    }

    private static int number(String part) {
        String digits = part.startsWith("v") ? part.substring(1) : part;
        if (digits.isEmpty() || !digits.chars().allMatch(Character::isDigit)) {
            throw new NumberFormatException(part);
        }
        return Integer.parseInt(digits);
    }

    public int min() {
        return min;
    }

    /** The last version included, {@link #OPEN} for "vN+". */
    public int max() {
        return max;
    }

    public boolean isOpen() {
        return max == OPEN;
    }

    public boolean contains(int version) {
        return version >= min && version <= max;
    }

    /** True when some version is in both ranges. */
    public boolean overlaps(ApiRange other) {
        return min <= other.max && other.min <= max;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof ApiRange range && range.min == min && range.max == max;
    }

    @Override
    public int hashCode() {
        return min * 31 + max;
    }

    /** "v1+", "v1-v3" or "v2". */
    @Override
    public String toString() {
        return max == OPEN ? "v" + min + "+" : max == min ? "v" + min : "v" + min + "-v" + max;
    }
}
