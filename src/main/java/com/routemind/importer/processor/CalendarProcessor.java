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
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Streams, validates, and JDBC-batch-imports optional GTFS {@code calendar.txt}
 * into {@code service_calendars} with feed-scoped key reload.
 */
public class CalendarProcessor {

    private static final Logger LOGGER = LoggerFactory.getLogger(CalendarProcessor.class);
    private static final DateTimeFormatter GTFS_DATE = DateTimeFormatter.ofPattern("yyyyMMdd");
    private static final String INSERT_SQL =
            "INSERT IGNORE INTO service_calendars (feed_id, gtfs_service_id, monday, tuesday, wednesday, "
                    + "thursday, friday, saturday, sunday, start_date, end_date) "
                    + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";
    private static final String LOOKUP_SQL =
            "SELECT gtfs_service_id, calendar_pk FROM service_calendars WHERE feed_id = ?";

    public Map<String, Long> process(Connection conn, long feedId, Path extractedDir,
                                     int batchSize, boolean dryRun,
                                     GTFSImportReport report) throws IOException, SQLException {
        Path file = extractedDir.resolve("calendar.txt");
        Map<String, Long> calendarLookup = new HashMap<>();
        if (!Files.isRegularFile(file)) {
            LOGGER.info("Optional file calendar.txt not present; skipping.");
            return calendarLookup;
        }

        int effectiveBatch = (batchSize > 0) ? batchSize : 500;
        long processed = 0, validated = 0, attempts = 0, inserted = 0, duplicates = 0, rejected = 0;
        long syntheticPk = 1L;
        int currentBatch = 0;
        Set<String> seenIds = new HashSet<>();

        try (GTFSCSVReader reader = new GTFSCSVReader(file);
             PreparedStatement ps = dryRun ? null : conn.prepareStatement(INSERT_SQL)) {

            for (CSVRecord rec : reader) {
                processed++;
                String serviceId = GTFSCSVReader.getOptional(rec, "service_id");
                if (serviceId == null) {
                    rejected++;
                    report.addError("calendar.txt line " + rec.getRecordNumber() + ": missing service_id");
                    continue;
                }
                if (!seenIds.add(serviceId)) {
                    duplicates++;
                    continue;
                }

                try {
                    int mon = parseFlag(rec, "monday");
                    int tue = parseFlag(rec, "tuesday");
                    int wed = parseFlag(rec, "wednesday");
                    int thu = parseFlag(rec, "thursday");
                    int fri = parseFlag(rec, "friday");
                    int sat = parseFlag(rec, "saturday");
                    int sun = parseFlag(rec, "sunday");
                    LocalDate startDate = LocalDate.parse(GTFSCSVReader.getRequired(rec, "start_date"), GTFS_DATE);
                    LocalDate endDate = LocalDate.parse(GTFSCSVReader.getRequired(rec, "end_date"), GTFS_DATE);
                    if (endDate.isBefore(startDate)) {
                        rejected++;
                        report.addError("calendar.txt: end_date precedes start_date for service_id=" + serviceId);
                        continue;
                    }

                    validated++;
                    if (dryRun) {
                        calendarLookup.put(serviceId, syntheticPk++);
                    } else {
                        ps.setLong(1, feedId);
                        ps.setString(2, serviceId);
                        ps.setInt(3, mon);
                        ps.setInt(4, tue);
                        ps.setInt(5, wed);
                        ps.setInt(6, thu);
                        ps.setInt(7, fri);
                        ps.setInt(8, sat);
                        ps.setInt(9, sun);
                        ps.setDate(10, Date.valueOf(startDate));
                        ps.setDate(11, Date.valueOf(endDate));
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
                } catch (IllegalArgumentException | DateTimeParseException ex) {
                    rejected++;
                    report.addError("calendar.txt service_id=" + serviceId + ": " + ex.getMessage());
                }
            }

            if (!dryRun && currentBatch > 0) {
                long[] res = flushBatch(conn, ps, currentBatch);
                inserted += res[0];
                duplicates += res[1];
            }

            if (!dryRun) {
                calendarLookup = loadFeedScopedLookup(conn, feedId);
            }
        } catch (SQLException ex) {
            if (!dryRun && conn != null) {
                conn.rollback();
            }
            throw ex;
        }

        report.recordFileStats("calendar.txt", processed, validated, attempts, inserted, duplicates, rejected, 0);
        return calendarLookup;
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

    private static int parseFlag(CSVRecord rec, String col) {
        String raw = GTFSCSVReader.getRequired(rec, col);
        if ("0".equals(raw)) {
            return 0;
        }
        if ("1".equals(raw)) {
            return 1;
        }
        throw new IllegalArgumentException("Invalid weekday flag '" + raw + "' for column " + col);
    }
}
