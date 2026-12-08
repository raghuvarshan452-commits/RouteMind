package com.routemind.utils;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for {@link GtfsTimeUtils}, focusing on extended GTFS times
 * exceeding 24:00:00 (e.g., 25:15:00).
 */
class GtfsTimeUtilsTest {

    @Test
    void shouldConvertStandardGtfsTimesToSeconds() {
        assertEquals(0L, GtfsTimeUtils.toSeconds("00:00:00"));
        assertEquals(30645L, GtfsTimeUtils.toSeconds("08:30:45"));
        assertEquals(86399L, GtfsTimeUtils.toSeconds("23:59:59"));
        assertFalse(GtfsTimeUtils.isPostMidnight(86399L));
    }

    @Test
    void shouldConvertExtendedGtfsTimesBeyond24Hours() {
        long midnightNextDay = GtfsTimeUtils.toSeconds("24:00:00");
        long twentyFiveFifteen = GtfsTimeUtils.toSeconds("25:15:00");
        long twentySevenFortyFive = GtfsTimeUtils.toSeconds("27:45:30");

        assertEquals(86400L, midnightNextDay);
        assertEquals(90900L, twentyFiveFifteen);
        assertEquals(99930L, twentySevenFortyFive);

        assertTrue(GtfsTimeUtils.isPostMidnight(midnightNextDay));
        assertTrue(GtfsTimeUtils.isPostMidnight(twentyFiveFifteen));
    }

    @Test
    void shouldRoundTripExtendedTimesAccurately() {
        String raw = "25:15:00";
        long secs = GtfsTimeUtils.toSeconds(raw);
        assertEquals(90900L, secs);
        assertEquals(raw, GtfsTimeUtils.fromSeconds(secs));

        // Single-digit hour format is normalized to two-digit HH:MM:SS
        assertEquals("06:05:09", GtfsTimeUtils.fromSeconds(GtfsTimeUtils.toSeconds("6:05:09")));
    }

    @Test
    void shouldRejectInvalidGtfsTimes() {
        assertThrows(IllegalArgumentException.class, () -> GtfsTimeUtils.toSeconds(null));
        assertThrows(IllegalArgumentException.class, () -> GtfsTimeUtils.toSeconds("   "));
        assertThrows(IllegalArgumentException.class, () -> GtfsTimeUtils.toSeconds("12:30"));
        assertThrows(IllegalArgumentException.class, () -> GtfsTimeUtils.toSeconds("12:60:00"));
        assertThrows(IllegalArgumentException.class, () -> GtfsTimeUtils.toSeconds("12:00:60"));
        assertThrows(IllegalArgumentException.class, () -> GtfsTimeUtils.toSeconds("-01:00:00"));
        assertThrows(IllegalArgumentException.class, () -> GtfsTimeUtils.fromSeconds(-1L));
    }
}
