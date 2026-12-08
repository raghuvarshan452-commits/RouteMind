package com.routemind.importer.processor;

import com.routemind.importer.GTFSCSVReader;
import com.routemind.importer.GTFSImportReport;
import com.routemind.importer.GTFSRecordMapper;
import com.routemind.importer.validator.TripValidator;
import com.routemind.model.Trip;
import org.apache.commons.csv.CSVRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Streams, validates, and JDBC-batch-imports GTFS {@code trips.txt} into {@code trips}
 * (critical for ~51.7K MTC Bus trips), then reloads the authoritative feed-scoped
 * {@code gtfs_trip_id -> trip_pk} lookup map.
 */
public class TripProcessor {

    private static final Logger LOGGER = LoggerFactory.getLogger(TripProcessor.class);
    private static final int PROGRESS_INTERVAL = 10_000;
    private static final String INSERT_SQL =
            "INSERT IGNORE INTO trips (feed_id, route_pk, calendar_pk, gtfs_trip_id, gtfs_service_id, "
                    + "direction_id, shape_id, trip_headsign, trip_short_name, wheelchair_accessible) "
                    + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";
    private static final String LOOKUP_SQL =
            "SELECT gtfs_trip_id, trip_pk FROM trips WHERE feed_id = ?";

    private final TripValidator validator = new TripValidator();

    public TripResult process(Connection conn, long feedId, Path extractedDir,
                              Map<String, Long> routeLookup,
                              Set<String> filteredOutRouteIds,
                              Map<String, Long> calendarLookup,
                              Set<String> validServiceIds,
                              int batchSize, boolean dryRun,
                              GTFSImportReport report) throws IOException, SQLException {
        Path file = extractedDir.resolve("trips.txt");
        Map<String, Long> tripLookup = new HashMap<>();
        Set<String> usedShapeIds = new HashSet<>();
        Set<String> filteredOutTripIds = new HashSet<>();

        if (!Files.isRegularFile(file)) {
            report.addError("Missing required file: trips.txt");
            return new TripResult(tripLookup, usedShapeIds, filteredOutTripIds);
        }

        int effectiveBatch = (batchSize > 0) ? batchSize : 1000;
        long processed = 0, validated = 0, attempts = 0, inserted = 0, duplicates = 0, rejected = 0, filtered = 0;
        long syntheticPk = 1L;
        int currentBatch = 0;
        Set<String> seenTripIds = new HashSet<>();

        try (GTFSCSVReader reader = new GTFSCSVReader(file);
             PreparedStatement ps = dryRun ? null : conn.prepareStatement(INSERT_SQL)) {

            for (CSVRecord rec : reader) {
                processed++;
                String rawRouteId = GTFSCSVReader.getOptional(rec, "route_id");
                String rawTripId = GTFSCSVReader.getOptional(rec, "trip_id");

                if (rawRouteId != null && filteredOutRouteIds.contains(rawRouteId)) {
                    filtered++;
                    if (rawTripId != null) {
                        filteredOutTripIds.add(rawTripId);
                    }
                    continue;
                }

                Optional<String> validationError = validator.validate(rec, routeLookup, validServiceIds, seenTripIds);
                if (validationError.isPresent()) {
                    String err = validationError.get();
                    if (err.startsWith("DUPLICATE:")) {
                        duplicates++;
                    } else {
                        rejected++;
                        report.addError("trips.txt: " + err);
                    }
                    continue;
                }

                seenTripIds.add(rawTripId);
                long routePk = routeLookup.get(rawRouteId);
                String serviceId = GTFSCSVReader.getRequired(rec, "service_id");
                Long calendarPk = calendarLookup.get(serviceId);
                Trip trip = GTFSRecordMapper.mapTrip(feedId, routePk, calendarPk, rec);

                if (trip.getShapeId() != null) {
                    usedShapeIds.add(trip.getShapeId());
                }

                validated++;
                if (dryRun) {
                    tripLookup.put(trip.getGtfsTripId(), syntheticPk++);
                } else {
                    ps.setLong(1, feedId);
                    ps.setLong(2, trip.getRoutePk());
                    if (trip.getCalendarPk() == null) {
                        ps.setNull(3, Types.BIGINT);
                    } else {
                        ps.setLong(3, trip.getCalendarPk());
                    }
                    ps.setString(4, trip.getGtfsTripId());
                    ps.setString(5, trip.getGtfsServiceId());
                    if (trip.getDirectionId() == null) {
                        ps.setNull(6, Types.TINYINT);
                    } else {
                        ps.setInt(6, trip.getDirectionId());
                    }
                    ps.setString(7, trip.getShapeId());
                    ps.setString(8, trip.getTripHeadsign());
                    ps.setString(9, trip.getTripShortName());
                    if (trip.getWheelchairAccessible() == null) {
                        ps.setNull(10, Types.TINYINT);
                    } else {
                        ps.setInt(10, trip.getWheelchairAccessible());
                    }
                    ps.addBatch();
                    attempts++;
                    currentBatch++;

                    if (currentBatch >= effectiveBatch) {
                        long[] res = flushBatch(conn, ps, currentBatch);
                        inserted += res[0];
                        duplicates += res[1];
                        currentBatch = 0;
                    }
                }

                if (processed % PROGRESS_INTERVAL == 0) {
                    LOGGER.info("trips.txt progress: {} records processed...", processed);
                }
            }

            if (!dryRun && currentBatch > 0) {
                long[] res = flushBatch(conn, ps, currentBatch);
                inserted += res[0];
                duplicates += res[1];
            }

            if (!dryRun) {
                tripLookup = loadFeedScopedLookup(conn, feedId);
            }
        } catch (SQLException ex) {
            if (!dryRun && conn != null) {
                conn.rollback();
            }
            throw ex;
        }

        report.recordFileStats("trips.txt", processed, validated, attempts, inserted, duplicates, rejected, filtered);
        LOGGER.info("trips.txt processed={} validated={} attempts={} inserted={} filtered={} duplicates={} rejected={}",
                processed, validated, attempts, inserted, filtered, duplicates, rejected);
        return new TripResult(tripLookup, usedShapeIds, filteredOutTripIds);
    }

    private static Map<String, Long> loadFeedScopedLookup(Connection conn, long feedId) throws SQLException {
        Map<String, Long> lookup = new HashMap<>();
        try (PreparedStatement ps = conn.prepareStatement(LOOKUP_SQL)) {
            ps.setLong(1, feedId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    lookup.put(rs.getString(1), rs.getLong(2));
                }
            }
        }
        return lookup;
    }

    private static long[] flushBatch(Connection conn, PreparedStatement ps, int submitted) throws SQLException {
        int[] results = ps.executeBatch();
        conn.commit();
        long ins = 0, dup = 0;
        for (int r : results) {
            if (r > 0 || r == PreparedStatement.SUCCESS_NO_INFO) {
                ins++;
            } else if (r == 0) {
                dup++;
            }
        }
        if (results.length == 0 && submitted > 0) {
            ins = submitted;
        }
        return new long[]{ins, dup};
    }

    public static final class TripResult {
        public final Map<String, Long> tripLookup;
        public final Set<String> usedShapeIds;
        public final Set<String> filteredOutTripIds;

        public TripResult(Map<String, Long> tripLookup, Set<String> usedShapeIds, Set<String> filteredOutTripIds) {
            this.tripLookup = tripLookup;
            this.usedShapeIds = usedShapeIds;
            this.filteredOutTripIds = filteredOutTripIds;
        }
    }
}
