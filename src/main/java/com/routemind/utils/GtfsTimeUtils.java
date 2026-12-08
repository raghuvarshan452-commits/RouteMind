package com.routemind.utils;

/**
 * Utility for parsing and formatting GTFS time strings, including extended
 * service-day times exceeding 24:00:00 (e.g., {@code 25:15:00}).
 *
 * <p>GTFS defines arrival and departure times relative to "noon minus 12 hours"
 * of the service day, so post-midnight trips legitimately use hours {@code >= 24}.
 * Storing these as {@code long} seconds from service-day start avoids MySQL
 * {@code TIME} and {@code java.time.LocalTime} overflow/parsing errors.</p>
 */
public final class GtfsTimeUtils {

    private static final long SECONDS_PER_MINUTE = 60L;
    private static final long SECONDS_PER_HOUR = 3600L;

    private GtfsTimeUtils() {
        // Utility class; prevent instantiation.
    }

    /**
     * Parses a GTFS {@code H:MM:SS} or {@code HH:MM:SS} string (including hours {@code >= 24})
     * into total seconds from the start of the service day.
     *
     * @param gtfsTime raw GTFS time string (e.g., {@code "08:30:00"} or {@code "25:15:00"})
     * @return non-negative seconds from service-day start
     * @throws IllegalArgumentException if the string is null, blank, or malformed
     */
    public static long toSeconds(String gtfsTime) {
        if (gtfsTime == null || gtfsTime.isBlank()) {
            throw new IllegalArgumentException("GTFS time string must not be null or blank.");
        }

        String trimmed = gtfsTime.trim();
        String[] parts = trimmed.split(":");
        if (parts.length != 3) {
            throw new IllegalArgumentException("Invalid GTFS time format (expected HH:MM:SS): " + gtfsTime);
        }

        try {
            long hours = Long.parseLong(parts[0]);
            long minutes = Long.parseLong(parts[1]);
            long seconds = Long.parseLong(parts[2]);

            if (hours < 0 || minutes < 0 || minutes > 59 || seconds < 0 || seconds > 59) {
                throw new IllegalArgumentException("GTFS time components out of range: " + gtfsTime);
            }

            return (hours * SECONDS_PER_HOUR) + (minutes * SECONDS_PER_MINUTE) + seconds;
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("Non-numeric GTFS time component: " + gtfsTime, ex);
        }
    }

    /**
     * Formats seconds from service-day start back into a normalized {@code HH:MM:SS}
     * GTFS time string (preserving hours {@code >= 24}).
     *
     * @param totalSeconds non-negative seconds from service-day start
     * @return formatted {@code HH:MM:SS} string
     * @throws IllegalArgumentException if {@code totalSeconds} is negative
     */
    public static String fromSeconds(long totalSeconds) {
        if (totalSeconds < 0) {
            throw new IllegalArgumentException("Seconds from service-day start must be non-negative: " + totalSeconds);
        }

        long hours = totalSeconds / SECONDS_PER_HOUR;
        long remaining = totalSeconds % SECONDS_PER_HOUR;
        long minutes = remaining / SECONDS_PER_MINUTE;
        long seconds = remaining % SECONDS_PER_MINUTE;

        return String.format("%02d:%02d:%02d", hours, minutes, seconds);
    }

    /**
     * Returns {@code true} when the given service-day timestamp falls on or after 24:00:00.
     *
     * @param totalSeconds seconds from service-day start
     * @return {@code true} if {@code totalSeconds >= 86400}
     */
    public static boolean isPostMidnight(long totalSeconds) {
        return totalSeconds >= 24L * SECONDS_PER_HOUR;
    }
}
