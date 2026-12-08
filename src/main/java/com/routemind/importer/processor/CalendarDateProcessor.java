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
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.HashSet;
import java.util.Set;

/**
 * Streams, validates, and JDBC-batch-imports optional GTFS {@code calendar_dates.txt}
 * into {@code calendar_dates}.
 */
public class CalendarDateProcessor {

    private static final Logger LOGGER = LoggerFactory.getLogger(CalendarDateProcessor.class);
    private static final DateTimeFormatter GTFS_DATE = DateTimeFormatter.ofPattern("yyyyMMdd");
    private static final String INSERT_SQL =
            "INSERT IGNORE INTO calendar_dates (feed_id, gtfs_service_id, service_date, exception_type) "
                    + "VALUES (?, ?, ?, ?)";

    public Set<String> process(Connection conn, long feedId, Path extractedDir,
                               int batchSize, boolean dryRun,
                               GTFSImportReport report) throws IOException, SQLException {
        Path file = extractedDir.resolve("calendar_dates.txt");
        Set<String> exceptionServiceIds = new HashSet<>();
        if (!Files.isRegularFile(file)) {
            LOGGER.info("Optional file calendar_dates.txt not present; skipping.");
            return exceptionServiceIds;
        }

        int effectiveBatch = (batchSize > 0) ? batchSize : 1000;
        long processed = 0, validated = 0, attempts = 0, inserted = 0, duplicates = 0, rejected = 0;
        int currentBatch = 0;
        Set<String> seenKeys = new HashSet<>();

        try (GTFSCSVReader reader = new GTFSCSVReader(file);
             PreparedStatement ps = dryRun ? null : conn.prepareStatement(INSERT_SQL)) {

            for (CSVRecord rec : reader) {
                processed++;
                String serviceId = GTFSCSVReader.getOptional(rec, "service_id");
                String dateRaw = GTFSCSVReader.getOptional(rec, "date");
                String excRaw = GTFSCSVReader.getOptional(rec, "exception_type");

                if (serviceId == null || dateRaw == null || excRaw == null) {
                    rejected++;
                    report.addError("calendar_dates.txt line " + rec.getRecordNumber() + ": missing required field");
                    continue;
                }

                String compositeKey = serviceId + "|" + dateRaw;
                if (!seenKeys.add(compositeKey)) {
                    duplicates++;
                    continue;
                }

                try {
                    LocalDate serviceDate = LocalDate.parse(dateRaw, GTFS_DATE);
                    int excType = Integer.parseInt(excRaw);
                    if (excType != 1 && excType != 2) {
                        rejected++;
                        report.addError("calendar_dates.txt: invalid exception_type=" + excType);
                        continue;
                    }

                    exceptionServiceIds.add(serviceId);
                    validated++;
                    if (!dryRun) {
                        ps.setLong(1, feedId);
                        ps.setString(2, serviceId);
                        ps.setDate(3, Date.valueOf(serviceDate));
                        ps.setInt(4, excType);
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
                } catch (DateTimeParseException | NumberFormatException ex) {
                    rejected++;
                    report.addError("calendar_dates.txt line " + rec.getRecordNumber() + ": " + ex.getMessage());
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

        report.recordFileStats("calendar_dates.txt", processed, validated, attempts, inserted, duplicates, rejected, 0);
        return exceptionServiceIds;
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
