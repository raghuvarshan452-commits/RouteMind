package com.routemind.importer.processor;

import com.routemind.importer.GTFSCSVReader;
import com.routemind.importer.GTFSImportReport;
import com.routemind.importer.GTFSRecordMapper;
import com.routemind.importer.validator.StopTimeValidator;
import com.routemind.model.StopTime;
import org.apache.commons.csv.CSVRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Types;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Purely streaming, batch-oriented processor for GTFS {@code stop_times.txt}.
 *
 * <p>Engineered for large feeds (~1.49M MTC Bus records): streams records one-by-one
 * without buffering the file in memory, executes JDBC batches (default 2,000 rows),
 * commits after each batch, and handles extended GTFS times {@code >= 24:00:00}.</p>
 */
public class StopTimeProcessor {

    private static final Logger LOGGER = LoggerFactory.getLogger(StopTimeProcessor.class);
    public static final int DEFAULT_BATCH_SIZE = 2000;
    private static final long PROGRESS_INTERVAL = 100_000L;

    /**
     * INSERT IGNORE safely handles duplicate (trip_pk, stop_sequence) rows in
     * streaming mode without requiring a 1.49M-entry in-memory deduplication set.
     */
    private static final String INSERT_SQL =
            "INSERT IGNORE INTO stop_times (feed_id, trip_pk, stop_pk, stop_sequence, "
                    + "arrival_secs, departure_secs, arrival_time_raw, departure_time_raw, timepoint) "
                    + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)";

    private final StopTimeValidator validator = new StopTimeValidator();

    public void process(Connection conn, long feedId, Path extractedDir,
                        Map<String, Long> tripLookup,
                        Set<String> filteredOutTripIds,
                        Map<String, Long> stopLookup,
                        int batchSize, boolean dryRun,
                        GTFSImportReport report) throws IOException, SQLException {
        Path file = extractedDir.resolve("stop_times.txt");
        if (!Files.isRegularFile(file)) {
            report.addError("Missing required file: stop_times.txt");
            return;
        }

        int effectiveBatchSize = (batchSize > 0) ? batchSize : DEFAULT_BATCH_SIZE;
        long processed = 0, validated = 0, attempts = 0, inserted = 0, duplicates = 0, rejected = 0, filtered = 0;
        int currentBatchCount = 0;

        try (GTFSCSVReader reader = new GTFSCSVReader(file);
             PreparedStatement ps = dryRun ? null : conn.prepareStatement(INSERT_SQL)) {

            for (CSVRecord rec : reader) {
                processed++;
                String rawTripId = GTFSCSVReader.getOptional(rec, "trip_id");
                if (rawTripId != null && filteredOutTripIds.contains(rawTripId)) {
                    filtered++;
                    continue;
                }

                Optional<String> validationError = validator.validate(rec, tripLookup, stopLookup);
                if (validationError.isPresent()) {
                    rejected++;
                    report.addError("stop_times.txt: " + validationError.get());
                    continue;
                }

                long tripPk = tripLookup.get(rawTripId);
                long stopPk = stopLookup.get(GTFSCSVReader.getRequired(rec, "stop_id"));
                StopTime st = GTFSRecordMapper.mapStopTime(feedId, tripPk, stopPk, rec);
                validated++;

                if (!dryRun) {
                    ps.setLong(1, feedId);
                    ps.setLong(2, st.getTripPk());
                    ps.setLong(3, st.getStopPk());
                    ps.setInt(4, st.getStopSequence());
                    ps.setLong(5, st.getArrivalSecs());
                    ps.setLong(6, st.getDepartureSecs());
                    ps.setString(7, st.getArrivalTimeRaw());
                    ps.setString(8, st.getDepartureTimeRaw());
                    if (st.getTimepoint() == null) {
                        ps.setNull(9, Types.TINYINT);
                    } else {
                        ps.setInt(9, st.getTimepoint());
                    }
                    ps.addBatch();
                    attempts++;
                    currentBatchCount++;

                    if (currentBatchCount >= effectiveBatchSize) {
                        long[] counts = flushBatch(conn, ps, currentBatchCount);
                        inserted += counts[0];
                        duplicates += counts[1];
                        currentBatchCount = 0;
                    }
                }

                if (processed % PROGRESS_INTERVAL == 0) {
                    LOGGER.info("stop_times.txt progress: {} processed (validated={}, inserted={}, rejected={})",
                            processed, validated, inserted, rejected);
                }
            }

            if (!dryRun && currentBatchCount > 0) {
                long[] counts = flushBatch(conn, ps, currentBatchCount);
                inserted += counts[0];
                duplicates += counts[1];
            }
        } catch (SQLException ex) {
            if (!dryRun && conn != null) {
                conn.rollback();
            }
            throw ex;
        }

        report.recordFileStats("stop_times.txt", processed, validated, attempts, inserted, duplicates, rejected, filtered);
        LOGGER.info("stop_times.txt completed: processed={} validated={} attempts={} inserted={} filtered={} duplicates={} rejected={}",
                processed, validated, attempts, inserted, filtered, duplicates, rejected);
    }

    private static long[] flushBatch(Connection conn, PreparedStatement ps, int submitted) throws SQLException {
        int[] results = ps.executeBatch();
        conn.commit();
        long inserted = 0;
        long duplicates = 0;
        for (int r : results) {
            if (r > 0 || r == PreparedStatement.SUCCESS_NO_INFO) {
                inserted++;
            } else if (r == 0) {
                duplicates++;
            }
        }
        if (results.length == 0 && submitted > 0) {
            inserted = submitted;
        }
        return new long[]{inserted, duplicates};
    }
}
