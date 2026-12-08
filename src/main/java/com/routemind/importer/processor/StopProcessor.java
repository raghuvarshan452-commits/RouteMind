package com.routemind.importer.processor;

import com.routemind.importer.GTFSCSVReader;
import com.routemind.importer.GTFSImportReport;
import com.routemind.importer.GTFSRecordMapper;
import com.routemind.importer.validator.StopValidator;
import com.routemind.model.Stop;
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
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Streams, validates, and JDBC-batch-imports GTFS {@code stops.txt} into {@code stops},
 * then loads the authoritative feed-scoped {@code gtfs_stop_id -> stop_pk} lookup map.
 */
public class StopProcessor {

    private static final Logger LOGGER = LoggerFactory.getLogger(StopProcessor.class);
    private static final String INSERT_SQL =
            "INSERT IGNORE INTO stops (feed_id, gtfs_stop_id, stop_code, stop_name, stop_desc, "
                    + "stop_lat, stop_lon, zone_id, location_type, parent_station_gtfs_id) "
                    + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";
    private static final String LOOKUP_SQL =
            "SELECT gtfs_stop_id, stop_pk FROM stops WHERE feed_id = ?";

    private final StopValidator validator = new StopValidator();

    public Map<String, Long> process(Connection conn, long feedId, Path extractedDir,
                                     Set<String> allowedStopIds, int batchSize, boolean dryRun,
                                     GTFSImportReport report) throws IOException, SQLException {
        Path file = extractedDir.resolve("stops.txt");
        Map<String, Long> stopLookup = new HashMap<>();
        if (!Files.isRegularFile(file)) {
            report.addError("Missing required file: stops.txt");
            return stopLookup;
        }

        int effectiveBatch = (batchSize > 0) ? batchSize : 1000;
        long processed = 0, validated = 0, attempts = 0, inserted = 0, duplicates = 0, rejected = 0, filtered = 0;
        long syntheticPk = 1L;
        int currentBatch = 0;
        Set<String> seenIds = new HashSet<>();

        try (GTFSCSVReader reader = new GTFSCSVReader(file);
             PreparedStatement ps = dryRun ? null : conn.prepareStatement(INSERT_SQL)) {

            for (CSVRecord rec : reader) {
                processed++;
                Optional<String> validationError = validator.validate(rec);
                if (validationError.isPresent()) {
                    rejected++;
                    report.addError("stops.txt: " + validationError.get());
                    continue;
                }

                Stop stop = GTFSRecordMapper.mapStop(feedId, rec);
                if (allowedStopIds != null && !allowedStopIds.isEmpty()
                        && !allowedStopIds.contains(stop.getGtfsStopId())) {
                    filtered++;
                    continue;
                }

                if (!seenIds.add(stop.getGtfsStopId())) {
                    duplicates++;
                    continue;
                }

                validated++;
                if (dryRun) {
                    stopLookup.put(stop.getGtfsStopId(), syntheticPk++);
                } else {
                    ps.setLong(1, feedId);
                    ps.setString(2, stop.getGtfsStopId());
                    ps.setString(3, stop.getStopCode());
                    ps.setString(4, stop.getStopName());
                    ps.setString(5, stop.getStopDesc());
                    ps.setDouble(6, stop.getStopLat());
                    ps.setDouble(7, stop.getStopLon());
                    ps.setString(8, stop.getZoneId());
                    ps.setInt(9, stop.getLocationType());
                    ps.setString(10, stop.getParentStationGtfsId());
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
            }

            if (!dryRun && currentBatch > 0) {
                long[] res = flushBatch(conn, ps, currentBatch);
                inserted += res[0];
                duplicates += res[1];
            }

            if (!dryRun) {
                stopLookup = loadFeedScopedLookup(conn, feedId);
            }
        } catch (SQLException ex) {
            if (!dryRun && conn != null) {
                conn.rollback();
            }
            throw ex;
        }

        report.recordFileStats("stops.txt", processed, validated, attempts, inserted, duplicates, rejected, filtered);
        LOGGER.info("stops.txt processed={} validated={} attempts={} inserted={} filtered={} duplicates={} rejected={}",
                processed, validated, attempts, inserted, filtered, duplicates, rejected);
        return stopLookup;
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
}
