package com.routemind.importer.processor;

import com.routemind.importer.GTFSCSVReader;
import com.routemind.importer.GTFSImportReport;
import org.apache.commons.csv.CSVRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.Set;

/**
 * Streaming, batch-oriented processor for optional GTFS {@code shapes.txt}.
 */
public class ShapeProcessor {

    private static final Logger LOGGER = LoggerFactory.getLogger(ShapeProcessor.class);
    private static final long PROGRESS_INTERVAL = 100_000L;
    private static final String INSERT_SQL =
            "INSERT IGNORE INTO shapes (feed_id, gtfs_shape_id, shape_pt_sequence, shape_pt_lat, shape_pt_lon) "
                    + "VALUES (?, ?, ?, ?, ?)";

    public void process(Connection conn, long feedId, Path extractedDir,
                        Set<String> allowedShapeIds, boolean enforceShapeFilter,
                        int batchSize, boolean dryRun,
                        GTFSImportReport report) throws IOException, SQLException {
        Path file = extractedDir.resolve("shapes.txt");
        if (!Files.isRegularFile(file)) {
            LOGGER.info("Optional file shapes.txt not present; skipping.");
            return;
        }

        int effectiveBatch = (batchSize > 0) ? batchSize : 2000;
        long processed = 0, validated = 0, attempts = 0, inserted = 0, duplicates = 0, rejected = 0, filtered = 0;
        int currentBatch = 0;

        try (GTFSCSVReader reader = new GTFSCSVReader(file);
             PreparedStatement ps = dryRun ? null : conn.prepareStatement(INSERT_SQL)) {

            for (CSVRecord rec : reader) {
                processed++;
                String shapeId = GTFSCSVReader.getOptional(rec, "shape_id");
                String latRaw = GTFSCSVReader.getOptional(rec, "shape_pt_lat");
                String lonRaw = GTFSCSVReader.getOptional(rec, "shape_pt_lon");
                String seqRaw = GTFSCSVReader.getOptional(rec, "shape_pt_sequence");

                if (shapeId == null || latRaw == null || lonRaw == null || seqRaw == null) {
                    rejected++;
                    report.addError("shapes.txt line " + rec.getRecordNumber() + ": missing required column");
                    continue;
                }

                if (enforceShapeFilter && !allowedShapeIds.contains(shapeId)) {
                    filtered++;
                    continue;
                }

                try {
                    double lat = Double.parseDouble(latRaw);
                    double lon = Double.parseDouble(lonRaw);
                    int seq = Integer.parseInt(seqRaw);
                    if (lat < -90.0 || lat > 90.0 || lon < -180.0 || lon > 180.0 || seq < 0) {
                        rejected++;
                        report.addError("shapes.txt line " + rec.getRecordNumber() + ": out-of-range coordinate/sequence");
                        continue;
                    }

                    validated++;
                    if (!dryRun) {
                        ps.setLong(1, feedId);
                        ps.setString(2, shapeId);
                        ps.setInt(3, seq);
                        ps.setDouble(4, lat);
                        ps.setDouble(5, lon);
                        ps.addBatch();
                        attempts++;
                        currentBatch++;
                        if (currentBatch >= effectiveBatch) {
                            int[] res = ps.executeBatch();
                            conn.commit();
                            for (int r : res) {
                                if (r > 0 || r == PreparedStatement.SUCCESS_NO_INFO) {
                                    inserted++;
                                } else if (r == 0) {
                                    duplicates++;
                                }
                            }
                            currentBatch = 0;
                        }
                    }
                } catch (NumberFormatException ex) {
                    rejected++;
                    report.addError("shapes.txt line " + rec.getRecordNumber() + ": " + ex.getMessage());
                }

                if (processed % PROGRESS_INTERVAL == 0) {
                    LOGGER.info("shapes.txt progress: {} records processed...", processed);
                }
            }

            if (!dryRun && currentBatch > 0) {
                int[] res = ps.executeBatch();
                conn.commit();
                for (int r : res) {
                    if (r > 0 || r == PreparedStatement.SUCCESS_NO_INFO) {
                        inserted++;
                    } else if (r == 0) {
                        duplicates++;
                    }
                }
            }
        } catch (SQLException ex) {
            if (!dryRun && conn != null) {
                conn.rollback();
            }
            throw ex;
        }

        report.recordFileStats("shapes.txt", processed, validated, attempts, inserted, duplicates, rejected, filtered);
        LOGGER.info("shapes.txt processed={} inserted={} filtered={} duplicates={} rejected={}",
                processed, inserted, filtered, duplicates, rejected);
    }
}
