package com.routemind.importer.processor;

import com.routemind.importer.GTFSCSVReader;
import com.routemind.importer.GTFSImportReport;
import com.routemind.importer.GTFSRecordMapper;
import com.routemind.model.Frequency;
import com.routemind.utils.GtfsTimeUtils;
import org.apache.commons.csv.CSVRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Streams, validates, and batch-imports optional GTFS {@code frequencies.txt}
 * into {@code frequencies}, preserving extended GTFS times ({@code >= 24:00:00}).
 */
public class FrequencyProcessor {

    private static final Logger LOGGER = LoggerFactory.getLogger(FrequencyProcessor.class);
    private static final String INSERT_SQL =
            "INSERT IGNORE INTO frequencies (feed_id, trip_pk, start_secs, end_secs, headway_secs, exact_times) "
                    + "VALUES (?, ?, ?, ?, ?, ?)";

    public void process(Connection conn, long feedId, Path extractedDir,
                        Map<String, Long> tripLookup,
                        Set<String> filteredOutTripIds,
                        int batchSize, boolean dryRun,
                        GTFSImportReport report) throws IOException, SQLException {
        Path file = extractedDir.resolve("frequencies.txt");
        if (!Files.isRegularFile(file)) {
            LOGGER.info("Optional file frequencies.txt not present; skipping.");
            return;
        }

        int effectiveBatch = (batchSize > 0) ? batchSize : 1000;
        long processed = 0, validated = 0, attempts = 0, inserted = 0, duplicates = 0, rejected = 0, filtered = 0;
        int currentBatch = 0;
        Set<String> seenKeys = new HashSet<>();

        try (GTFSCSVReader reader = new GTFSCSVReader(file);
             PreparedStatement ps = dryRun ? null : conn.prepareStatement(INSERT_SQL)) {

            for (CSVRecord rec : reader) {
                processed++;
                String tripId = GTFSCSVReader.getOptional(rec, "trip_id");
                if (tripId != null && filteredOutTripIds != null && filteredOutTripIds.contains(tripId)) {
                    filtered++;
                    continue;
                }

                Long tripPk = (tripId != null) ? tripLookup.get(tripId) : null;
                if (tripPk == null) {
                    rejected++;
                    report.addError("frequencies.txt line " + rec.getRecordNumber() + ": unknown trip_id=" + tripId);
                    continue;
                }

                String startRaw = GTFSCSVReader.getOptional(rec, "start_time");
                String endRaw = GTFSCSVReader.getOptional(rec, "end_time");
                String headwayRaw = GTFSCSVReader.getOptional(rec, "headway_secs");
                if (startRaw == null || endRaw == null || headwayRaw == null) {
                    rejected++;
                    report.addError("frequencies.txt line " + rec.getRecordNumber() + ": missing start_time, end_time, or headway_secs");
                    continue;
                }

                try {
                    long startSecs = GtfsTimeUtils.toSeconds(startRaw);
                    long endSecs = GtfsTimeUtils.toSeconds(endRaw);
                    int headwaySecs = Integer.parseInt(headwayRaw);
                    int exactTimes = GTFSRecordMapper.parseIntOrDefault(
                            GTFSCSVReader.getOptional(rec, "exact_times"), 0);

                    if (endSecs < startSecs || headwaySecs <= 0 || (exactTimes != 0 && exactTimes != 1)) {
                        rejected++;
                        report.addError("frequencies.txt line " + rec.getRecordNumber()
                                + ": invalid range/headway/exact_times for trip_id=" + tripId);
                        continue;
                    }

                    String uniqueKey = tripPk + "|" + startSecs;
                    if (!seenKeys.add(uniqueKey)) {
                        duplicates++;
                        continue;
                    }

                    Frequency freq = new Frequency(feedId, tripPk, startSecs, endSecs, headwaySecs, exactTimes);
                    validated++;

                    if (!dryRun) {
                        ps.setLong(1, freq.getFeedId());
                        ps.setLong(2, freq.getTripPk());
                        ps.setLong(3, freq.getStartSecs());
                        ps.setLong(4, freq.getEndSecs());
                        ps.setInt(5, freq.getHeadwaySecs());
                        ps.setInt(6, freq.getExactTimes());
                        ps.addBatch();
                        attempts++;
                        currentBatch++;

                        if (currentBatch >= effectiveBatch) {
                            long[] res = executeBatchAndCommit(conn, ps, currentBatch);
                            inserted += res[0];
                            duplicates += res[1];
                            currentBatch = 0;
                        }
                    }
                } catch (IllegalArgumentException ex) {
                    rejected++;
                    report.addError("frequencies.txt trip_id=" + tripId + ": " + ex.getMessage());
                }
            }

            if (!dryRun && currentBatch > 0) {
                long[] res = executeBatchAndCommit(conn, ps, currentBatch);
                inserted += res[0];
                duplicates += res[1];
            }
        } catch (SQLException ex) {
            if (!dryRun && conn != null) {
                conn.rollback();
            }
            throw ex;
        }

        report.recordFileStats("frequencies.txt", processed, validated, attempts, inserted, duplicates, rejected, filtered);
        LOGGER.info("frequencies.txt processed={} validated={} attempts={} inserted={} filtered={} duplicates={} rejected={}",
                processed, validated, attempts, inserted, filtered, duplicates, rejected);
    }

    private static long[] executeBatchAndCommit(Connection conn, PreparedStatement ps, int submitted) throws SQLException {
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
