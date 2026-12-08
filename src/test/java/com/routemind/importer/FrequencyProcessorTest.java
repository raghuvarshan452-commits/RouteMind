package com.routemind.importer;

import com.routemind.importer.processor.FrequencyProcessor;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Dedicated JUnit 5 tests for {@link FrequencyProcessor}, covering valid records,
 * extended GTFS times (e.g., 25:15:00), invalid headway_secs, invalid exact_times,
 * duplicate frequency records, and unknown trip_id rejection.
 */
class FrequencyProcessorTest {

    @TempDir
    Path tempDir;

    @Test
    void shouldAcceptValidFrequencyRecords() throws Exception {
        Path dir = writeFrequencies("valid",
                "trip_id,start_time,end_time,headway_secs,exact_times\n"
                        + "BLUE_SU_1,04:51:00,23:00:00,480,0\n"
                        + "GREEN_SU_1,05:01:00,22:53:00,540,1\n");

        GTFSImportReport report = new GTFSImportReport("CMRL", "Chennai Metro", "CHENNAI_METRO", true);
        new FrequencyProcessor().process(
                null, 1L, dir, Map.of("BLUE_SU_1", 10L, "GREEN_SU_1", 11L), Set.of(), 100, true, report);

        assertEquals(2, report.getRecordsProcessed());
        assertEquals(2, report.getValidatedRecords());
        assertEquals(0, report.getInsertionAttempts());
        assertEquals(0, report.getRecordsInserted());
        assertEquals(0, report.getDuplicateRecords());
        assertEquals(0, report.getRejectedRecords());
    }

    @Test
    void shouldAcceptExtendedGtfsTimesBeyond24Hours() throws Exception {
        Path dir = writeFrequencies("extended",
                "trip_id,start_time,end_time,headway_secs,exact_times\n"
                        + "NIGHT_T1,24:00:00,25:15:00,600,0\n");

        GTFSImportReport report = new GTFSImportReport("CMRL", "Chennai Metro", "CHENNAI_METRO", true);
        new FrequencyProcessor().process(null, 1L, dir, Map.of("NIGHT_T1", 20L), Set.of(), 100, true, report);

        assertEquals(1, report.getRecordsProcessed());
        assertEquals(1, report.getValidatedRecords());
        assertEquals(0, report.getRejectedRecords());
    }

    @Test
    void shouldRejectInvalidHeadwaySecs() throws Exception {
        Path dir = writeFrequencies("bad_headway",
                "trip_id,start_time,end_time,headway_secs,exact_times\n"
                        + "T1,06:00:00,09:00:00,0,0\n"
                        + "T1,09:00:00,12:00:00,-120,0\n"
                        + "T1,12:00:00,15:00:00,abc,0\n");

        GTFSImportReport report = new GTFSImportReport("CMRL", "Chennai Metro", "CHENNAI_METRO", true);
        new FrequencyProcessor().process(null, 1L, dir, Map.of("T1", 1L), Set.of(), 100, true, report);

        assertEquals(3, report.getRecordsProcessed());
        assertEquals(0, report.getValidatedRecords());
        assertEquals(3, report.getRejectedRecords());
        assertEquals(3, report.getErrorCount());
    }

    @Test
    void shouldRejectInvalidExactTimes() throws Exception {
        Path dir = writeFrequencies("bad_exact",
                "trip_id,start_time,end_time,headway_secs,exact_times\n"
                        + "T1,06:00:00,09:00:00,300,2\n"
                        + "T1,09:00:00,12:00:00,300,-1\n"
                        + "T1,12:00:00,15:00:00,300,yes\n");

        GTFSImportReport report = new GTFSImportReport("CMRL", "Chennai Metro", "CHENNAI_METRO", true);
        new FrequencyProcessor().process(null, 1L, dir, Map.of("T1", 1L), Set.of(), 100, true, report);

        assertEquals(3, report.getRecordsProcessed());
        assertEquals(0, report.getValidatedRecords());
        assertEquals(3, report.getRejectedRecords());
        assertEquals(3, report.getErrorCount());
    }

    @Test
    void shouldDetectDuplicateFrequencyRecords() throws Exception {
        Path dir = writeFrequencies("dup",
                "trip_id,start_time,end_time,headway_secs,exact_times\n"
                        + "T1,06:00:00,10:00:00,480,0\n"
                        + "T1,06:00:00,10:00:00,480,0\n");

        GTFSImportReport report = new GTFSImportReport("CMRL", "Chennai Metro", "CHENNAI_METRO", true);
        new FrequencyProcessor().process(null, 1L, dir, Map.of("T1", 1L), Set.of(), 100, true, report);

        assertEquals(2, report.getRecordsProcessed());
        assertEquals(1, report.getValidatedRecords());
        assertEquals(1, report.getDuplicateRecords());
        assertEquals(0, report.getRejectedRecords());
    }

    @Test
    void shouldRejectUnknownTripIdAndFilterExcludedAgencyTrip() throws Exception {
        Path dir = writeFrequencies("unknown_trip",
                "trip_id,start_time,end_time,headway_secs,exact_times\n"
                        + "NON_EXISTENT_TRIP,06:00:00,10:00:00,480,0\n"
                        + "MRTS_FILTERED_TRIP,06:00:00,10:00:00,600,0\n");

        GTFSImportReport report = new GTFSImportReport("CMRL", "Chennai Metro", "CHENNAI_METRO", true);
        new FrequencyProcessor().process(
                null, 1L, dir, Map.of("VALID_TRIP", 1L), Set.of("MRTS_FILTERED_TRIP"), 100, true, report);

        assertEquals(2, report.getRecordsProcessed());
        assertEquals(0, report.getValidatedRecords());
        assertEquals(1, report.getRejectedRecords());
        assertEquals(1, report.getFilteredOutRecords());
        assertTrue(report.getErrors().get(0).contains("NON_EXISTENT_TRIP"));
    }

    private Path writeFrequencies(String subDir, String content) throws Exception {
        Path dir = tempDir.resolve(subDir);
        Files.createDirectories(dir);
        Files.writeString(dir.resolve("frequencies.txt"), content, StandardCharsets.UTF_8);
        return dir;
    }
}
