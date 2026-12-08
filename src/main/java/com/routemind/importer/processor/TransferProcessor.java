package com.routemind.importer.processor;

import com.routemind.importer.GTFSCSVReader;
import com.routemind.importer.GTFSImportReport;
import com.routemind.importer.GTFSRecordMapper;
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
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Streams, validates, and JDBC-batch-imports optional official GTFS {@code transfers.txt}
 * into {@code transfers}, preserving optional route-to-route and trip-to-trip
 * fields ({@code from_route_id}, {@code to_route_id}, {@code from_trip_id},
 * {@code to_trip_id}) via feed-scoped internal references.
 */
public class TransferProcessor {

    private static final Logger LOGGER = LoggerFactory.getLogger(TransferProcessor.class);
    private static final String INSERT_SQL =
            "INSERT IGNORE INTO transfers (feed_id, from_stop_pk, to_stop_pk, "
                    + "from_route_pk, to_route_pk, from_trip_pk, to_trip_pk, "
                    + "transfer_type, min_transfer_time_secs) "
                    + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)";

    public void process(Connection conn, long feedId, Path extractedDir,
                        Map<String, Long> stopLookup,
                        Map<String, Long> routeLookup,
                        Map<String, Long> tripLookup,
                        boolean agencyFilterActive, int batchSize, boolean dryRun,
                        GTFSImportReport report) throws IOException, SQLException {
        Path file = extractedDir.resolve("transfers.txt");
        if (!Files.isRegularFile(file)) {
            LOGGER.info("Optional file transfers.txt not present; skipping.");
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
                String fromStopId = GTFSCSVReader.getOptional(rec, "from_stop_id");
                String toStopId = GTFSCSVReader.getOptional(rec, "to_stop_id");
                if (fromStopId == null || toStopId == null) {
                    rejected++;
                    report.addError("transfers.txt line " + rec.getRecordNumber() + ": missing from_stop_id or to_stop_id");
                    continue;
                }

                Long fromStopPk = stopLookup.get(fromStopId);
                Long toStopPk = stopLookup.get(toStopId);
                if (fromStopPk == null || toStopPk == null) {
                    if (agencyFilterActive) {
                        // Cross-agency transfer (e.g., Metro <-> MRTS) filtered out during single-agency import
                        filtered++;
                    } else {
                        rejected++;
                        report.addError("transfers.txt line " + rec.getRecordNumber()
                                + ": unknown stop reference (" + fromStopId + " -> " + toStopId + ")");
                    }
                    continue;
                }

                Long fromRoutePk = resolveOptionalRef(rec, "from_route_id", routeLookup);
                Long toRoutePk = resolveOptionalRef(rec, "to_route_id", routeLookup);
                Long fromTripPk = resolveOptionalRef(rec, "from_trip_id", tripLookup);
                Long toTripPk = resolveOptionalRef(rec, "to_trip_id", tripLookup);

                try {
                    int transferType = GTFSRecordMapper.parseIntOrDefault(
                            GTFSCSVReader.getOptional(rec, "transfer_type"), 0);
                    Integer minTransferTime = GTFSRecordMapper.parseNullableInt(
                            GTFSCSVReader.getOptional(rec, "min_transfer_time"));
                    if (minTransferTime != null && minTransferTime < 0) {
                        rejected++;
                        report.addError("transfers.txt line " + rec.getRecordNumber() + ": negative min_transfer_time");
                        continue;
                    }

                    String key = fromStopPk + "|" + toStopPk + "|" + fromRoutePk + "|" + toRoutePk
                            + "|" + fromTripPk + "|" + toTripPk;
                    if (!seenKeys.add(key)) {
                        duplicates++;
                        continue;
                    }

                    validated++;
                    if (!dryRun) {
                        ps.setLong(1, feedId);
                        ps.setLong(2, fromStopPk);
                        ps.setLong(3, toStopPk);
                        setNullableLong(ps, 4, fromRoutePk);
                        setNullableLong(ps, 5, toRoutePk);
                        setNullableLong(ps, 6, fromTripPk);
                        setNullableLong(ps, 7, toTripPk);
                        ps.setInt(8, transferType);
                        if (minTransferTime == null) {
                            ps.setNull(9, Types.INTEGER);
                        } else {
                            ps.setInt(9, minTransferTime);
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
                } catch (NumberFormatException ex) {
                    rejected++;
                    report.addError("transfers.txt line " + rec.getRecordNumber() + ": " + ex.getMessage());
                }
            }

            if (!dryRun && currentBatch > 0) {
                long[] res = flushBatch(conn, ps, currentBatch);
                inserted += res[0];
                duplicates += res[1];
            }
        } catch (SQLException ex) {
            if (!dryRun && conn != null) {
                conn.rollback();
            }
            throw ex;
        }

        report.recordFileStats("transfers.txt", processed, validated, attempts, inserted, duplicates, rejected, filtered);
        LOGGER.info("transfers.txt processed={} validated={} attempts={} inserted={} filtered={} duplicates={} rejected={}",
                processed, validated, attempts, inserted, filtered, duplicates, rejected);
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

    private static Long resolveOptionalRef(CSVRecord rec, String col, Map<String, Long> lookup) {
        String id = GTFSCSVReader.getOptional(rec, col);
        return (id == null) ? null : lookup.get(id);
    }

    private static void setNullableLong(PreparedStatement ps, int idx, Long val) throws SQLException {
        if (val == null) {
            ps.setNull(idx, Types.BIGINT);
        } else {
            ps.setLong(idx, val);
        }
    }
}
