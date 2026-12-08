package com.routemind.importer.processor;

import com.routemind.importer.GTFSCSVReader;
import com.routemind.importer.GTFSImportReport;
import com.routemind.importer.GTFSRecordMapper;
import com.routemind.model.Agency;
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
import java.util.Set;

/**
 * Streams, batch-inserts, and maps GTFS {@code agency.txt} into {@code agencies}
 * using feed-scoped lookup reload for reliable surrogate key resolution.
 */
public class AgencyProcessor {

    private static final Logger LOGGER = LoggerFactory.getLogger(AgencyProcessor.class);
    private static final String INSERT_SQL =
            "INSERT IGNORE INTO agencies (feed_id, gtfs_agency_id, agency_name, agency_url, agency_timezone, agency_lang) "
                    + "VALUES (?, ?, ?, ?, ?, ?)";
    private static final String LOOKUP_SQL =
            "SELECT gtfs_agency_id, agency_pk FROM agencies WHERE feed_id = ?";

    public Map<String, Long> process(Connection conn, long feedId, Path extractedDir,
                                     Set<String> allowedAgencyIds, int batchSize, boolean dryRun,
                                     GTFSImportReport report) throws IOException, SQLException {
        Path file = extractedDir.resolve("agency.txt");
        Map<String, Long> agencyLookup = new HashMap<>();
        if (!Files.isRegularFile(file)) {
            report.addError("Missing required file: agency.txt");
            return agencyLookup;
        }

        int effectiveBatch = (batchSize > 0) ? batchSize : 500;
        long processed = 0, validated = 0, attempts = 0, inserted = 0, duplicates = 0, rejected = 0, filtered = 0;
        long syntheticPk = 1L;
        int currentBatch = 0;
        Set<String> seenIds = new HashSet<>();

        try (GTFSCSVReader reader = new GTFSCSVReader(file);
             PreparedStatement ps = dryRun ? null : conn.prepareStatement(INSERT_SQL)) {

            for (CSVRecord rec : reader) {
                processed++;
                Agency agency = GTFSRecordMapper.mapAgency(feedId, rec);

                if (agency.getAgencyName() == null || agency.getAgencyName().isBlank()) {
                    rejected++;
                    report.addError("agency.txt line " + rec.getRecordNumber() + ": missing agency_name");
                    continue;
                }

                if (allowedAgencyIds != null && !allowedAgencyIds.isEmpty()
                        && !allowedAgencyIds.contains(agency.getGtfsAgencyId())) {
                    filtered++;
                    LOGGER.info("Filtered out agency '{}' ({}) per feed agency policy.",
                            agency.getGtfsAgencyId(), agency.getAgencyName());
                    continue;
                }

                if (!seenIds.add(agency.getGtfsAgencyId())) {
                    duplicates++;
                    continue;
                }

                validated++;
                if (dryRun) {
                    agencyLookup.put(agency.getGtfsAgencyId(), syntheticPk++);
                } else {
                    ps.setLong(1, feedId);
                    ps.setString(2, agency.getGtfsAgencyId());
                    ps.setString(3, agency.getAgencyName());
                    ps.setString(4, agency.getAgencyUrl());
                    ps.setString(5, agency.getAgencyTimezone());
                    ps.setString(6, agency.getAgencyLang());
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
                agencyLookup = loadFeedScopedLookup(conn, feedId);
            }
        } catch (SQLException ex) {
            if (!dryRun && conn != null) {
                conn.rollback();
            }
            throw ex;
        }

        report.recordFileStats("agency.txt", processed, validated, attempts, inserted, duplicates, rejected, filtered);
        return agencyLookup;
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
