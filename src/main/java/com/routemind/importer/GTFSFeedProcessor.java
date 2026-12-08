package com.routemind.importer;

import com.routemind.database.DBConnection;
import com.routemind.importer.processor.AgencyProcessor;
import com.routemind.importer.processor.CalendarDateProcessor;
import com.routemind.importer.processor.CalendarProcessor;
import com.routemind.importer.processor.FareProcessor;
import com.routemind.importer.processor.FrequencyProcessor;
import com.routemind.importer.processor.RouteProcessor;
import com.routemind.importer.processor.ShapeProcessor;
import com.routemind.importer.processor.StopProcessor;
import com.routemind.importer.processor.StopTimeProcessor;
import com.routemind.importer.processor.TransferProcessor;
import com.routemind.importer.processor.TripProcessor;
import com.routemind.model.TransportMode;
import org.apache.commons.csv.CSVRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Orchestrates the dependency-ordered GTFS ingestion pipeline for a single feed:
 * Feed -> Agencies -> Stops -> Routes -> Calendars -> Calendar Dates -> Trips ->
 * Stop Times -> Shapes -> Transfers -> Fares.
 *
 * <p>Supports dry-run validation mode, idempotent status tracking, consistent
 * multi-agency filtering (e.g., {@code cmrl} only from {@code metro-india-metro.zip}),
 * and streaming batch commits.</p>
 */
public class GTFSFeedProcessor {

    private static final Logger LOGGER = LoggerFactory.getLogger(GTFSFeedProcessor.class);
    private static final DateTimeFormatter GTFS_DATE = DateTimeFormatter.ofPattern("yyyyMMdd");

    private final DBConnection dbConnection;
    private final GTFSZipExtractor zipExtractor = new GTFSZipExtractor();
    private final GTFSFileValidator fileValidator = new GTFSFileValidator();

    private final AgencyProcessor agencyProcessor = new AgencyProcessor();
    private final StopProcessor stopProcessor = new StopProcessor();
    private final RouteProcessor routeProcessor = new RouteProcessor();
    private final CalendarProcessor calendarProcessor = new CalendarProcessor();
    private final CalendarDateProcessor calendarDateProcessor = new CalendarDateProcessor();
    private final TripProcessor tripProcessor = new TripProcessor();
    private final StopTimeProcessor stopTimeProcessor = new StopTimeProcessor();
    private final FrequencyProcessor frequencyProcessor = new FrequencyProcessor();
    private final ShapeProcessor shapeProcessor = new ShapeProcessor();
    private final TransferProcessor transferProcessor = new TransferProcessor();
    private final FareProcessor fareProcessor = new FareProcessor();

    private int stopTimeBatchSize = StopTimeProcessor.DEFAULT_BATCH_SIZE;
    private int defaultBatchSize = 1000;

    public GTFSFeedProcessor(DBConnection dbConnection) {
        this.dbConnection = dbConnection;
    }

    public void setStopTimeBatchSize(int stopTimeBatchSize) {
        if (stopTimeBatchSize > 0) {
            this.stopTimeBatchSize = stopTimeBatchSize;
        }
    }

    public void setDefaultBatchSize(int defaultBatchSize) {
        if (defaultBatchSize > 0) {
            this.defaultBatchSize = defaultBatchSize;
        }
    }

    /**
     * Executes extraction, validation, and (unless {@code dryRun == true}) full
     * database ingestion for a single GTFS feed specification.
     */
    public GTFSImportReport processFeed(FeedSpec spec, boolean dryRun) {
        Objects.requireNonNull(spec, "FeedSpec must not be null");
        GTFSImportReport report = new GTFSImportReport(
                spec.feedCode, spec.feedName, spec.defaultMode.name(), dryRun);

        Long feedId = null;
        boolean startedDbImport = false;

        try {
            // Step 1: Safe ZIP extraction into feed-specific folder
            GTFSZipExtractor.ExtractionResult extraction = zipExtractor.extract(spec.zipPath, spec.extractDir);
            if (!extraction.hasAllRequiredFiles()) {
                for (String missing : extraction.getMissingRequiredFiles()) {
                    report.addError("Missing required GTFS file in archive: " + missing);
                }
                report.finish(GTFSImportStatus.FAILED);
                return report;
            }

            // Step 2: File & CSV header validation
            GTFSFileValidator.ValidationResult validation = fileValidator.validate(extraction.getExtractedDir());
            for (String w : validation.getWarnings()) {
                report.addWarning(w);
            }
            if (!validation.isValid()) {
                for (String err : validation.getErrors()) {
                    report.addError(err);
                }
                report.finish(GTFSImportStatus.FAILED);
                return report;
            }

            // Step 3: Consistent agency-based pre-scan (streams small lookup sets only)
            boolean agencyFilterActive = spec.allowedAgencyIds != null && !spec.allowedAgencyIds.isEmpty();
            Set<String> filteredOutRouteIds = new HashSet<>();
            Set<String> allowedStopIds = null;
            if (agencyFilterActive) {
                PreScanResult preScan = preScanAgencyScope(extraction.getExtractedDir(), spec.allowedAgencyIds);
                filteredOutRouteIds = preScan.excludedRouteIds;
                allowedStopIds = preScan.allowedStopIds;
                LOGGER.info("Agency filter {} scoped feed '{}': {} allowed stops, {} excluded routes.",
                        spec.allowedAgencyIds, spec.feedCode, allowedStopIds.size(), filteredOutRouteIds.size());
            }

            // Step 4: Execute ordered pipeline (live DB or dry-run)
            if (dryRun) {
                runPipeline(null, 1L, extraction.getExtractedDir(), spec,
                        allowedStopIds, filteredOutRouteIds, agencyFilterActive, true, report);
                GTFSImportStatus dryStatus;
                if (report.getValidatedRecords() == 0 && report.getErrorCount() > 0) {
                    dryStatus = GTFSImportStatus.FAILED;
                } else if (report.getRejectedRecords() > 0 || report.getErrorCount() > 0) {
                    dryStatus = GTFSImportStatus.PARTIALLY_COMPLETED;
                } else {
                    dryStatus = GTFSImportStatus.COMPLETED;
                }
                report.finish(dryStatus);
                return report;
            }

            Objects.requireNonNull(dbConnection, "DBConnection is required for non-dry-run imports.");
            try (Connection conn = dbConnection.getConnection()) {
                conn.setAutoCommit(false);

                // Idempotency check: do not duplicate already-completed feeds or stale partial imports
                GTFSImportStatus existingStatus = queryFeedStatus(conn, spec.feedCode);
                if (existingStatus == GTFSImportStatus.COMPLETED) {
                    report.addWarning("Feed '" + spec.feedCode
                            + "' is already marked COMPLETED in gtfs_feeds. Skipping duplicate import (use explicit reset to reimport).");
                    report.finish(GTFSImportStatus.COMPLETED);
                    return report;
                }
                if (existingStatus == GTFSImportStatus.PROCESSING
                        || existingStatus == GTFSImportStatus.PARTIALLY_COMPLETED
                        || existingStatus == GTFSImportStatus.FAILED) {
                    report.addError("Feed '" + spec.feedCode + "' is in state " + existingStatus
                            + ". Run explicit feed reset (GTFSImportManager.resetFeed) before retrying to avoid stale records.");
                    report.finish(GTFSImportStatus.FAILED);
                    return report;
                }

                feedId = upsertFeedRecord(conn, spec, extraction.getExtractedDir());
                conn.commit();
                startedDbImport = true;

                runPipeline(conn, feedId, extraction.getExtractedDir(), spec,
                        allowedStopIds, filteredOutRouteIds, agencyFilterActive, false, report);

                GTFSImportStatus finalStatus;
                if (report.getRecordsInserted() == 0 && report.getDuplicateRecords() == 0) {
                    finalStatus = GTFSImportStatus.FAILED;
                } else if (report.getRejectedRecords() > 0 || report.getErrorCount() > 0) {
                    finalStatus = GTFSImportStatus.PARTIALLY_COMPLETED;
                } else {
                    finalStatus = GTFSImportStatus.COMPLETED;
                }
                updateFeedStatus(conn, feedId, finalStatus,
                        finalStatus == GTFSImportStatus.COMPLETED ? null : "Completed with rejected records or errors; inspect import report.");
                conn.commit();
                report.finish(finalStatus);
            }
        } catch (Exception ex) {
            LOGGER.error("GTFS import failed for feed '{}': {}", spec.feedCode, ex.getMessage(), ex);
            report.addError("Fatal error: " + ex.getMessage());
            GTFSImportStatus failState = (report.getRecordsInserted() > 0)
                    ? GTFSImportStatus.PARTIALLY_COMPLETED
                    : GTFSImportStatus.FAILED;
            report.finish(failState);
            if (!dryRun && startedDbImport && feedId != null && dbConnection != null) {
                markFeedFailedSafely(feedId, failState, ex.getMessage());
            }
        }

        return report;
    }

    private void runPipeline(Connection conn, long feedId, Path extractedDir, FeedSpec spec,
                             Set<String> allowedStopIds, Set<String> filteredOutRouteIds,
                             boolean agencyFilterActive, boolean dryRun,
                             GTFSImportReport report) throws IOException, SQLException {
        // 1. Agencies (JDBC batch + feed-scoped lookup reload)
        Map<String, Long> agencyLookup = agencyProcessor.process(
                conn, feedId, extractedDir, spec.allowedAgencyIds, defaultBatchSize, dryRun, report);

        // 2. Stops (JDBC batch + feed-scoped lookup reload)
        Map<String, Long> stopLookup = stopProcessor.process(
                conn, feedId, extractedDir, allowedStopIds, defaultBatchSize, dryRun, report);

        // 3. Routes (JDBC batch + feed-scoped lookup reload)
        Map<String, Long> routeLookup = routeProcessor.process(
                conn, feedId, extractedDir, agencyLookup, spec.allowedAgencyIds,
                spec.defaultMode, defaultBatchSize, dryRun, report);

        // 4. Service Calendars & Calendar Dates
        Map<String, Long> calendarLookup = calendarProcessor.process(
                conn, feedId, extractedDir, defaultBatchSize, dryRun, report);
        Set<String> exceptionServices = calendarDateProcessor.process(
                conn, feedId, extractedDir, defaultBatchSize, dryRun, report);
        Set<String> validServices = new HashSet<>(calendarLookup.keySet());
        validServices.addAll(exceptionServices);

        // 5. Trips (JDBC batch + feed-scoped lookup reload)
        TripProcessor.TripResult tripResult = tripProcessor.process(
                conn, feedId, extractedDir, routeLookup, filteredOutRouteIds,
                calendarLookup, validServices, defaultBatchSize, dryRun, report);

        // 6. Stop Times (streaming batch = 2,000 default)
        stopTimeProcessor.process(
                conn, feedId, extractedDir, tripResult.tripLookup, tripResult.filteredOutTripIds,
                stopLookup, stopTimeBatchSize, dryRun, report);

        // 7. Frequencies (optional headway rules, preserving extended GTFS times)
        frequencyProcessor.process(
                conn, feedId, extractedDir, tripResult.tripLookup, tripResult.filteredOutTripIds,
                defaultBatchSize, dryRun, report);

        // 8. Shapes (filtered to used shapes when agency filter is active)
        shapeProcessor.process(
                conn, feedId, extractedDir, tripResult.usedShapeIds, agencyFilterActive,
                stopTimeBatchSize, dryRun, report);

        // 9. Official GTFS Transfers (preserving optional route/trip references)
        transferProcessor.process(
                conn, feedId, extractedDir, stopLookup, routeLookup, tripResult.tripLookup,
                agencyFilterActive, defaultBatchSize, dryRun, report);

        // 10. Verified GTFS Fares v1 + GTFS Fares v2 inspection
        fareProcessor.process(
                conn, feedId, extractedDir, agencyLookup, spec.allowedAgencyIds, routeLookup, dryRun, report);
    }

    /**
     * Lightweight streaming pre-scan used only when an agency filter is configured
     * (e.g., {@code cmrl} in {@code metro-india-metro.zip}) to determine the exact set of
     * stops, parent stations, and entrances belonging to the allowed agencies without
     * loading full CSV files into memory.
     */
    private PreScanResult preScanAgencyScope(Path extractedDir, Set<String> allowedAgencies) throws IOException {
        Set<String> allowedRoutes = new HashSet<>();
        Set<String> excludedRoutes = new HashSet<>();
        try (GTFSCSVReader reader = new GTFSCSVReader(extractedDir.resolve("routes.txt"))) {
            for (CSVRecord rec : reader) {
                String rId = GTFSCSVReader.getOptional(rec, "route_id");
                String aId = GTFSCSVReader.getOptional(rec, "agency_id");
                if (rId == null) {
                    continue;
                }
                if (aId == null || allowedAgencies.contains(aId)) {
                    allowedRoutes.add(rId);
                } else {
                    excludedRoutes.add(rId);
                }
            }
        }

        Set<String> allowedTrips = new HashSet<>();
        try (GTFSCSVReader reader = new GTFSCSVReader(extractedDir.resolve("trips.txt"))) {
            for (CSVRecord rec : reader) {
                String tId = GTFSCSVReader.getOptional(rec, "trip_id");
                String rId = GTFSCSVReader.getOptional(rec, "route_id");
                if (tId != null && rId != null && allowedRoutes.contains(rId)) {
                    allowedTrips.add(tId);
                }
            }
        }

        Set<String> usedStops = new HashSet<>();
        try (GTFSCSVReader reader = new GTFSCSVReader(extractedDir.resolve("stop_times.txt"))) {
            for (CSVRecord rec : reader) {
                String tId = GTFSCSVReader.getOptional(rec, "trip_id");
                String sId = GTFSCSVReader.getOptional(rec, "stop_id");
                if (tId != null && sId != null && allowedTrips.contains(tId)) {
                    usedStops.add(sId);
                }
            }
        }

        // Include parent_stations of allowed stops and entrances whose parent_station is allowed
        Map<String, String> stopToParent = new HashMap<>();
        try (GTFSCSVReader reader = new GTFSCSVReader(extractedDir.resolve("stops.txt"))) {
            for (CSVRecord rec : reader) {
                String sId = GTFSCSVReader.getOptional(rec, "stop_id");
                String parent = GTFSCSVReader.getOptional(rec, "parent_station");
                if (sId != null && parent != null) {
                    stopToParent.put(sId, parent);
                }
            }
        }

        Set<String> allowedParents = new HashSet<>();
        for (String s : usedStops) {
            String p = stopToParent.get(s);
            if (p != null) {
                allowedParents.add(p);
            }
        }
        Set<String> allowedStops = new HashSet<>(usedStops);
        allowedStops.addAll(allowedParents);
        for (Map.Entry<String, String> e : stopToParent.entrySet()) {
            if (allowedParents.contains(e.getValue())) {
                allowedStops.add(e.getKey());
            }
        }

        return new PreScanResult(allowedStops, excludedRoutes);
    }

    private GTFSImportStatus queryFeedStatus(Connection conn, String feedCode) throws SQLException {
        String sql = "SELECT import_status FROM gtfs_feeds WHERE feed_code = ?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, feedCode);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    String status = rs.getString("import_status");
                    return (status != null) ? GTFSImportStatus.valueOf(status) : GTFSImportStatus.PENDING;
                }
            }
        }
        return null;
    }

    private long upsertFeedRecord(Connection conn, FeedSpec spec, Path extractedDir) throws IOException, SQLException {
        String publisher = null, pubUrl = null, version = null;
        LocalDate start = null, end = null;

        Path feedInfo = extractedDir.resolve("feed_info.txt");
        if (Files.isRegularFile(feedInfo)) {
            try (GTFSCSVReader reader = new GTFSCSVReader(feedInfo)) {
                for (CSVRecord rec : reader) {
                    publisher = GTFSCSVReader.getOptional(rec, "feed_publisher_name");
                    pubUrl = GTFSCSVReader.getOptional(rec, "feed_publisher_url");
                    version = GTFSCSVReader.getOptional(rec, "feed_version");
                    String s = GTFSCSVReader.getOptional(rec, "feed_start_date");
                    String e = GTFSCSVReader.getOptional(rec, "feed_end_date");
                    if (s != null && s.length() == 8) {
                        start = LocalDate.parse(s, GTFS_DATE);
                    }
                    if (e != null && e.length() == 8) {
                        end = LocalDate.parse(e, GTFS_DATE);
                    }
                    break;
                }
            }
        }

        String selectSql = "SELECT feed_id FROM gtfs_feeds WHERE feed_code = ?";
        try (PreparedStatement ps = conn.prepareStatement(selectSql)) {
            ps.setString(1, spec.feedCode);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    long existingId = rs.getLong("feed_id");
                    updateFeedStatus(conn, existingId, GTFSImportStatus.PROCESSING, null);
                    return existingId;
                }
            }
        }

        String insertSql = "INSERT INTO gtfs_feeds (feed_code, feed_name, publisher_name, publisher_url, "
                + "feed_version, start_date, end_date, source_filename, is_active, import_status) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, 1, 'PROCESSING')";
        try (PreparedStatement ps = conn.prepareStatement(insertSql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, spec.feedCode);
            ps.setString(2, spec.feedName);
            ps.setString(3, publisher);
            ps.setString(4, pubUrl);
            ps.setString(5, version);
            ps.setDate(6, start != null ? Date.valueOf(start) : null);
            ps.setDate(7, end != null ? Date.valueOf(end) : null);
            ps.setString(8, spec.zipPath.getFileName().toString());
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) {
                    return keys.getLong(1);
                }
            }
        }
        throw new SQLException("Failed to create gtfs_feeds record for " + spec.feedCode);
    }

    private void updateFeedStatus(Connection conn, long feedId, GTFSImportStatus status, String error) throws SQLException {
        String sql = "UPDATE gtfs_feeds SET import_status = ?, last_error = ? WHERE feed_id = ?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, status.name());
            ps.setString(2, error);
            ps.setLong(3, feedId);
            ps.executeUpdate();
        }
    }

    private void markFeedFailedSafely(long feedId, GTFSImportStatus status, String errorMsg) {
        try (Connection conn = dbConnection.getConnection()) {
            updateFeedStatus(conn, feedId, status, errorMsg);
        } catch (SQLException ex) {
            LOGGER.warn("Unable to update failure status for feed_id={}: {}", feedId, ex.getMessage());
        }
    }

    private static final class PreScanResult {
        final Set<String> allowedStopIds;
        final Set<String> excludedRouteIds;

        PreScanResult(Set<String> allowedStopIds, Set<String> excludedRouteIds) {
            this.allowedStopIds = allowedStopIds;
            this.excludedRouteIds = excludedRouteIds;
        }
    }

    /**
     * Immutable specification defining a GTFS feed source, extraction target,
     * default transport mode, and optional agency allow-list.
     */
    public static final class FeedSpec {
        public final String feedCode;
        public final String feedName;
        public final Path zipPath;
        public final Path extractDir;
        public final TransportMode defaultMode;
        public final Set<String> allowedAgencyIds;

        public FeedSpec(String feedCode, String feedName, Path zipPath, Path extractDir,
                        TransportMode defaultMode, Set<String> allowedAgencyIds) {
            this.feedCode = feedCode;
            this.feedName = feedName;
            this.zipPath = zipPath;
            this.extractDir = extractDir;
            this.defaultMode = defaultMode;
            this.allowedAgencyIds = allowedAgencyIds;
        }
    }
}
