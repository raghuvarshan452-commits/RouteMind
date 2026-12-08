package com.routemind.importer;

import com.routemind.dao.FrequencyDAO;
import com.routemind.database.DBConnection;
import com.routemind.database.DatabaseConfig;
import com.routemind.database.DatabaseInitializer;
import com.routemind.importer.processor.FrequencyProcessor;
import com.routemind.importer.validator.RouteValidator;
import com.routemind.importer.validator.StopTimeValidator;
import com.routemind.importer.validator.StopValidator;
import com.routemind.importer.validator.TripValidator;
import com.routemind.model.Stop;
import com.routemind.model.TransportMode;
import org.apache.commons.csv.CSVRecord;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Comprehensive JUnit 5 test suite covering all 12 Stage 3 GTFS importer scenarios:
 * ZIP extraction & Zip Slip protection, CSV header validation, quoted CSV values,
 * empty optional fields, invalid coordinates, extended GTFS times, duplicate handling,
 * feed-specific identifiers, FK validation, batch insertion, failed import recovery,
 * and Markdown import report generation.
 */
class GTFSImporterTest {

    @TempDir
    Path tempDir;

    @Test
    void testZipExtractionAndZipSlipProtection() throws Exception {
        Path validZip = createSampleGtfsZip(tempDir.resolve("valid.zip"), "100", "25:15:00");
        GTFSZipExtractor extractor = new GTFSZipExtractor();
        GTFSZipExtractor.ExtractionResult result = extractor.extract(validZip, tempDir.resolve("extracted_valid"));
        assertTrue(result.hasAllRequiredFiles());
        assertTrue(Files.isRegularFile(validZip), "Original ZIP must be preserved untouched.");

        // Invalid ZIP archive detection
        Path corruptZip = tempDir.resolve("corrupt.zip");
        Files.writeString(corruptZip, "not-a-zip-archive", StandardCharsets.UTF_8);
        assertThrows(IOException.class, () -> extractor.extract(corruptZip, tempDir.resolve("extracted_corrupt")));

        // Zip Slip path traversal prevention
        Path evilZip = tempDir.resolve("evil.zip");
        try (ZipOutputStream zos = new ZipOutputStream(Files.newOutputStream(evilZip))) {
            zos.putNextEntry(new ZipEntry("../../outside.txt"));
            zos.write("malicious".getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
        }
        assertThrows(IOException.class, () -> extractor.extract(evilZip, tempDir.resolve("extracted_evil")));
    }

    @Test
    void testCsvHeaderValidationAndFaresV2Detection() throws Exception {
        Path feedDir = tempDir.resolve("header_test");
        Files.createDirectories(feedDir);
        Files.writeString(feedDir.resolve("agency.txt"), "agency_id,agency_name,agency_url,agency_timezone\nA1,Test,https://x,Asia/Kolkata\n");
        Files.writeString(feedDir.resolve("stops.txt"), "stop_id,stop_name,stop_lat\nS1,MissingLon,13.0\n"); // missing stop_lon
        Files.writeString(feedDir.resolve("routes.txt"), "route_id,route_type\nR1,3\n");
        Files.writeString(feedDir.resolve("trips.txt"), "route_id,service_id,trip_id\nR1,CAL1,T1\n");
        Files.writeString(feedDir.resolve("stop_times.txt"), "trip_id,arrival_time,departure_time,stop_id,stop_sequence\nT1,08:00:00,08:00:00,S1,1\n");
        Files.writeString(feedDir.resolve("calendar.txt"), "service_id,monday,tuesday,wednesday,thursday,friday,saturday,sunday,start_date,end_date\nCAL1,1,1,1,1,1,1,1,20260101,20261231\n");
        Files.writeString(feedDir.resolve("fare_products.txt"), "fare_product_id,amount,currency\nFP1,10,INR\n");

        GTFSFileValidator validator = new GTFSFileValidator();
        GTFSFileValidator.ValidationResult res = validator.validate(feedDir);
        assertFalse(res.isValid());
        assertTrue(res.getErrors().stream().anyMatch(e -> e.contains("stop_lon")));
        assertTrue(res.getFaresV2FilesPresent().contains("fare_products.txt"));
    }

    @Test
    void testQuotedCsvValuesAndEmptyOptionalFields() throws Exception {
        Path stopsFile = tempDir.resolve("stops_quoted.txt");
        Files.writeString(stopsFile,
                "stop_id,stop_code,stop_name,stop_desc,stop_lat,stop_lon,zone_id,location_type,parent_station\n"
                        + "S1,,\"Central Metro, Gate 2\",,13.0819,80.2728,,,\n",
                StandardCharsets.UTF_8);

        try (GTFSCSVReader reader = new GTFSCSVReader(stopsFile)) {
            CSVRecord rec = reader.iterator().next();
            Stop stop = GTFSRecordMapper.mapStop(1L, rec);
            assertEquals("Central Metro, Gate 2", stop.getStopName());
            assertNull(stop.getStopCode());
            assertNull(stop.getZoneId());
            assertEquals(0, stop.getLocationType());
        }
    }

    @Test
    void testInvalidCoordinatesAndExtendedGtfsTimesAndDuplicates() throws Exception {
        Path badStops = tempDir.resolve("bad_stops.txt");
        Files.writeString(badStops,
                "stop_id,stop_name,stop_lat,stop_lon\nS_BAD,OutOfRange,95.123,80.25\nS_OK,Valid,13.08,80.27\n");

        StopValidator stopValidator = new StopValidator();
        try (GTFSCSVReader reader = new GTFSCSVReader(badStops)) {
            var it = reader.iterator();
            assertTrue(stopValidator.validate(it.next()).isPresent(), "Latitude 95.123 must be rejected.");
            assertTrue(stopValidator.validate(it.next()).isEmpty(), "Valid coordinates must pass.");
        }

        // Extended GTFS time 25:15:00 passes StopTimeValidator
        Path stFile = tempDir.resolve("st_extended.txt");
        Files.writeString(stFile,
                "trip_id,arrival_time,departure_time,stop_id,stop_sequence\n"
                        + "T1,25:15:00,25:15:00,S_OK,1\n"
                        + "T1,25:20:00,25:10:00,S_OK,2\n");

        StopTimeValidator stValidator = new StopTimeValidator();
        try (GTFSCSVReader reader = new GTFSCSVReader(stFile)) {
            var it = reader.iterator();
            assertTrue(stValidator.validate(it.next(), Map.of("T1", 1L), Map.of("S_OK", 1L)).isEmpty());
            assertTrue(stValidator.validate(it.next(), Map.of("T1", 1L), Map.of("S_OK", 1L)).isPresent());
        }

        // Duplicate trip_id detection & route agency validation
        Path tripFile = tempDir.resolve("trips_dup.txt");
        Files.writeString(tripFile, "route_id,service_id,trip_id\nR1,CAL1,T_DUP\n");
        TripValidator tripValidator = new TripValidator();
        try (GTFSCSVReader reader = new GTFSCSVReader(tripFile)) {
            CSVRecord rec = reader.iterator().next();
            assertTrue(tripValidator.validate(rec, Map.of("R1", 1L), Set.of("CAL1"), Set.of("T_DUP"))
                    .orElse("").startsWith("DUPLICATE:"));
        }

        Path routeFile = tempDir.resolve("routes_bad.txt");
        Files.writeString(routeFile, "route_id,agency_id,route_short_name,route_type\nR1,UNKNOWN_AG,10A,3\n");
        RouteValidator routeValidator = new RouteValidator();
        try (GTFSCSVReader reader = new GTFSCSVReader(routeFile)) {
            assertTrue(routeValidator.validate(reader.iterator().next(), Map.of("MTC", 1L)).isPresent());
        }
    }

    @Test
    void testDryRunFeedProcessingFailedRecoveryAndReportGeneration() throws Exception {
        Path goodZip = createSampleGtfsZip(tempDir.resolve("good_feed.zip"), "100", "25:15:00");
        GTFSFeedProcessor processor = new GTFSFeedProcessor(null);

        GTFSFeedProcessor.FeedSpec spec = new GTFSFeedProcessor.FeedSpec(
                "TEST_DRY", "Dry Run Feed", goodZip, tempDir.resolve("ext_dry"),
                TransportMode.CHENNAI_METRO, Set.of());
        GTFSImportReport report = processor.processFeed(spec, true);

        assertEquals(GTFSImportStatus.COMPLETED, report.getFinalStatus());
        assertTrue(report.getRecordsProcessed() > 0);
        assertTrue(report.getValidatedRecords() > 0);
        assertEquals(0, report.getInsertionAttempts(), "Dry-run must record 0 DB insertion attempts.");
        assertEquals(0, report.getRecordsInserted(), "Dry-run must record 0 confirmed DB inserts.");
        assertEquals(0, report.getRejectedRecords());

        Path mdPath = report.writeMarkdownReport(tempDir.resolve("reports/test-report.md"));
        String md = Files.readString(mdPath, StandardCharsets.UTF_8);
        assertTrue(md.contains("Dry Run Feed"));
        assertTrue(md.contains("Dry-Run Validated Records"));
        assertTrue(md.contains("Database Insertion Attempts"));
        assertTrue(md.contains("COMPLETED"));

        // Partial import (contains an invalid coordinate stop) must NEVER be marked COMPLETED
        Path partialZip = createSampleGtfsZipWithInvalidStopAndFrequencies(tempDir.resolve("partial_feed.zip"));
        GTFSFeedProcessor.FeedSpec partialSpec = new GTFSFeedProcessor.FeedSpec(
                "TEST_PARTIAL", "Partial Feed", partialZip, tempDir.resolve("ext_partial"),
                TransportMode.CHENNAI_METRO, Set.of());
        GTFSImportReport partialReport = processor.processFeed(partialSpec, true);
        assertEquals(GTFSImportStatus.PARTIALLY_COMPLETED, partialReport.getFinalStatus());
        assertTrue(partialReport.getRejectedRecords() > 0);

        // Failed import recovery check (missing ZIP produces FAILED, never COMPLETED)
        GTFSFeedProcessor.FeedSpec missingSpec = new GTFSFeedProcessor.FeedSpec(
                "MISSING_FEED", "Missing Feed", tempDir.resolve("does-not-exist.zip"),
                tempDir.resolve("ext_missing"), TransportMode.MTC_BUS, Set.of());
        GTFSImportReport failedReport = processor.processFeed(missingSpec, true);
        assertEquals(GTFSImportStatus.FAILED, failedReport.getFinalStatus());
        assertTrue(failedReport.getErrorCount() > 0);
    }

    @Test
    void testFrequencyParsingExtendedTimesAndDuplicateHandling() throws Exception {
        Path freqDir = tempDir.resolve("freq_test");
        Files.createDirectories(freqDir);
        Files.writeString(freqDir.resolve("frequencies.txt"),
                "trip_id,start_time,end_time,headway_secs,exact_times\n"
                        + "T1,04:51:00,23:00:00,480,0\n"
                        + "T1,04:51:00,23:00:00,480,0\n"       // duplicate (trip_pk, start_secs)
                        + "T1,24:00:00,25:30:00,600,1\n"       // valid extended GTFS times
                        + "T1,10:00:00,09:00:00,300,0\n"       // invalid: end < start
                        + "T1,10:00:00,12:00:00,0,0\n",        // invalid: headway <= 0
                StandardCharsets.UTF_8);

        GTFSImportReport report = new GTFSImportReport("FREQ_TEST", "Frequency Test", "CHENNAI_METRO", true);
        FrequencyProcessor fp = new FrequencyProcessor();
        fp.process(null, 1L, freqDir, Map.of("T1", 10L), Set.of(), 2, true, report);

        assertEquals(5, report.getRecordsProcessed());
        assertEquals(2, report.getValidatedRecords());
        assertEquals(0, report.getInsertionAttempts());
        assertEquals(1, report.getDuplicateRecords());
        assertEquals(2, report.getRejectedRecords());
    }

    @Test
    void testLiveDatabaseFeedScopedIdsBatchInsertAndIdempotency() throws Exception {
        DBConnection dbConnection;
        try {
            dbConnection = new DBConnection(DatabaseConfig.load());
            Assumptions.assumeTrue(dbConnection.testConnection(), "Skipping live MySQL importer test.");
        } catch (Exception ex) {
            Assumptions.assumeTrue(false, "Skipping live MySQL importer test: " + ex.getMessage());
            return;
        }

        new DatabaseInitializer(dbConnection).initialize();
        GTFSImportManager manager = new GTFSImportManager(dbConnection);
        manager.resetFeed("JUNIT_FEED_A");
        manager.resetFeed("JUNIT_FEED_B");

        try {
            // Both feeds share gtfs_stop_id = "100" — must remain distinct feed-scoped rows
            Path zipA = createSampleGtfsZip(tempDir.resolve("feedA.zip"), "100", "25:15:00");
            Path zipB = createSampleGtfsZip(tempDir.resolve("feedB.zip"), "100", "24:30:00");

            GTFSFeedProcessor.FeedSpec specA = new GTFSFeedProcessor.FeedSpec(
                    "JUNIT_FEED_A", "JUnit Feed A", zipA, tempDir.resolve("extA"),
                    TransportMode.MTC_BUS, Set.of());
            GTFSFeedProcessor.FeedSpec specB = new GTFSFeedProcessor.FeedSpec(
                    "JUNIT_FEED_B", "JUnit Feed B", zipB, tempDir.resolve("extB"),
                    TransportMode.CHENNAI_METRO, Set.of());

            GTFSImportReport rA = manager.importFeed(specA, false);
            GTFSImportReport rB = manager.importFeed(specB, false);
            assertEquals(GTFSImportStatus.COMPLETED, rA.getFinalStatus());
            assertEquals(GTFSImportStatus.COMPLETED, rB.getFinalStatus());

            // Idempotent re-run must skip without duplicating
            GTFSImportReport repeatA = manager.importFeed(specA, false);
            assertEquals(GTFSImportStatus.COMPLETED, repeatA.getFinalStatus());
            assertEquals(0, repeatA.getRecordsInserted());

            // Verify 2 distinct stop rows exist for gtfs_stop_id = '100'
            try (Connection conn = dbConnection.getConnection();
                 PreparedStatement ps = conn.prepareStatement(
                         "SELECT COUNT(*) FROM stops s JOIN gtfs_feeds f ON s.feed_id = f.feed_id "
                                 + "WHERE f.feed_code IN ('JUNIT_FEED_A', 'JUNIT_FEED_B') AND s.gtfs_stop_id = '100'");
                 ResultSet rs = ps.executeQuery()) {
                assertTrue(rs.next());
                assertEquals(2, rs.getInt(1), "Same stop_id in two feeds must remain separate rows.");
            }

            // Verify frequencies.txt rows were batch-inserted and readable via FrequencyDAO
            FrequencyDAO frequencyDAO = new FrequencyDAO(dbConnection);
            try (Connection conn = dbConnection.getConnection();
                 PreparedStatement ps = conn.prepareStatement("SELECT feed_id FROM gtfs_feeds WHERE feed_code = 'JUNIT_FEED_A'");
                 ResultSet rs = ps.executeQuery()) {
                assertTrue(rs.next());
                long feedAId = rs.getLong(1);
                assertFalse(frequencyDAO.findByFeedId(feedAId).isEmpty(), "Expected imported frequencies for JUNIT_FEED_A.");
            }

            // Partial import recovery & explicit feed reset verification
            Path partialZip = createSampleGtfsZipWithInvalidStopAndFrequencies(tempDir.resolve("partial_live.zip"));
            GTFSFeedProcessor.FeedSpec partialSpec = new GTFSFeedProcessor.FeedSpec(
                    "JUNIT_PARTIAL_LIVE", "JUnit Partial Live", partialZip, tempDir.resolve("ext_partial_live"),
                    TransportMode.CHENNAI_METRO, Set.of());
            manager.resetFeed("JUNIT_PARTIAL_LIVE");
            GTFSImportReport partialReport = manager.importFeed(partialSpec, false);
            assertEquals(GTFSImportStatus.PARTIALLY_COMPLETED, partialReport.getFinalStatus());
            assertEquals(GTFSImportStatus.PARTIALLY_COMPLETED, manager.getImportStatus("JUNIT_PARTIAL_LIVE"));

            // Retrying without reset must be blocked to prevent stale records
            GTFSImportReport blockedRetry = manager.importFeed(partialSpec, false);
            assertEquals(GTFSImportStatus.FAILED, blockedRetry.getFinalStatus());

            // Capture feed_id before reset to verify frequencies cascade-delete cleanly
            long partialFeedId = -1L;
            try (Connection conn = dbConnection.getConnection();
                 PreparedStatement ps = conn.prepareStatement("SELECT feed_id FROM gtfs_feeds WHERE feed_code = 'JUNIT_PARTIAL_LIVE'");
                 ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    partialFeedId = rs.getLong(1);
                }
            }
            assertTrue(partialFeedId > 0);
            assertFalse(frequencyDAO.findByFeedId(partialFeedId).isEmpty(), "Expected frequencies before reset.");

            // Explicit reset removes feed and all cascaded children (including frequencies) cleanly
            assertTrue(manager.resetFeed("JUNIT_PARTIAL_LIVE"));
            assertEquals(GTFSImportStatus.PENDING, manager.getImportStatus("JUNIT_PARTIAL_LIVE"));
            assertTrue(frequencyDAO.findByFeedId(partialFeedId).isEmpty(),
                    "Expected zero stale frequency rows after resetFeed.");
        } finally {
            manager.resetFeed("JUNIT_FEED_A");
            manager.resetFeed("JUNIT_FEED_B");
            manager.resetFeed("JUNIT_PARTIAL_LIVE");
        }
    }

    private static Path createSampleGtfsZip(Path zipPath, String sharedStopId, String extendedTime) throws IOException {
        try (ZipOutputStream zos = new ZipOutputStream(Files.newOutputStream(zipPath))) {
            addEntry(zos, "agency.txt",
                    "agency_id,agency_name,agency_url,agency_timezone,agency_lang\n"
                            + "AG1,Sample Agency,https://example.invalid,Asia/Kolkata,en\n");
            addEntry(zos, "stops.txt",
                    "stop_id,stop_name,stop_lat,stop_lon,zone_id,location_type\n"
                            + sharedStopId + ",Stop One,13.0827,80.2707,Z1,0\n"
                            + "200,Stop Two,13.0604,80.2496,Z2,0\n");
            addEntry(zos, "routes.txt",
                    "route_id,agency_id,route_short_name,route_long_name,route_type\n"
                            + "R1,AG1,10,Sample Route,3\n");
            addEntry(zos, "calendar.txt",
                    "service_id,monday,tuesday,wednesday,thursday,friday,saturday,sunday,start_date,end_date\n"
                            + "DAILY,1,1,1,1,1,1,1,20260101,20261231\n");
            addEntry(zos, "trips.txt",
                    "route_id,service_id,trip_id,trip_headsign\n"
                            + "R1,DAILY,T1,Stop Two\n");
            addEntry(zos, "stop_times.txt",
                    "trip_id,arrival_time,departure_time,stop_id,stop_sequence\n"
                            + "T1,24:50:00,24:50:00," + sharedStopId + ",1\n"
                            + "T1," + extendedTime + "," + extendedTime + ",200,2\n");
            addEntry(zos, "frequencies.txt",
                    "trip_id,start_time,end_time,headway_secs,exact_times\n"
                            + "T1,24:00:00,25:30:00,600,0\n");
        }
        return zipPath;
    }

    private static Path createSampleGtfsZipWithInvalidStopAndFrequencies(Path zipPath) throws IOException {
        try (ZipOutputStream zos = new ZipOutputStream(Files.newOutputStream(zipPath))) {
            addEntry(zos, "agency.txt",
                    "agency_id,agency_name,agency_url,agency_timezone,agency_lang\n"
                            + "AG1,Sample Agency,https://example.invalid,Asia/Kolkata,en\n");
            addEntry(zos, "stops.txt",
                    "stop_id,stop_name,stop_lat,stop_lon,location_type\n"
                            + "S1,Valid Stop,13.0827,80.2707,0\n"
                            + "S_BAD,Invalid Stop,99.9999,80.2707,0\n");
            addEntry(zos, "routes.txt",
                    "route_id,agency_id,route_short_name,route_long_name,route_type\n"
                            + "R1,AG1,10,Sample Route,1\n");
            addEntry(zos, "calendar.txt",
                    "service_id,monday,tuesday,wednesday,thursday,friday,saturday,sunday,start_date,end_date\n"
                            + "DAILY,1,1,1,1,1,1,1,20260101,20261231\n");
            addEntry(zos, "trips.txt",
                    "route_id,service_id,trip_id,trip_headsign\n"
                            + "R1,DAILY,T1,Valid Stop\n");
            addEntry(zos, "stop_times.txt",
                    "trip_id,arrival_time,departure_time,stop_id,stop_sequence\n"
                            + "T1,08:00:00,08:00:00,S1,1\n");
            addEntry(zos, "frequencies.txt",
                    "trip_id,start_time,end_time,headway_secs,exact_times\n"
                            + "T1,08:00:00,24:30:00,480,0\n");
        }
        return zipPath;
    }

    private static void addEntry(ZipOutputStream zos, String name, String content) throws IOException {
        zos.putNextEntry(new ZipEntry(name));
        zos.write(content.getBytes(StandardCharsets.UTF_8));
        zos.closeEntry();
    }
}
