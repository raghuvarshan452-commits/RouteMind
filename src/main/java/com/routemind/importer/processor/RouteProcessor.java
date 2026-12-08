package com.routemind.importer.processor;

import com.routemind.importer.GTFSCSVReader;
import com.routemind.importer.GTFSImportReport;
import com.routemind.importer.GTFSRecordMapper;
import com.routemind.importer.validator.RouteValidator;
import com.routemind.model.Route;
import com.routemind.model.TransportMode;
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
import java.util.TreeMap;

/**
 * Streams, validates, and JDBC-batch-imports GTFS {@code routes.txt} into {@code routes},
 * resolving authoritative feed-scoped {@code gtfs_route_id -> route_pk} keys via DB lookup.
 */
public class RouteProcessor {

    private static final Logger LOGGER = LoggerFactory.getLogger(RouteProcessor.class);
    private static final String INSERT_SQL =
            "INSERT IGNORE INTO routes (feed_id, agency_pk, gtfs_route_id, route_short_name, route_long_name, "
                    + "route_type, transport_mode, route_color, route_text_color) "
                    + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)";
    private static final String LOOKUP_SQL =
            "SELECT gtfs_route_id, route_pk FROM routes WHERE feed_id = ?";

    private final RouteValidator validator = new RouteValidator();

    public Map<String, Long> process(Connection conn, long feedId, Path extractedDir,
                                     Map<String, Long> agencyLookup, Set<String> allowedAgencyIds,
                                     TransportMode defaultMode, int batchSize, boolean dryRun,
                                     GTFSImportReport report) throws IOException, SQLException {
        Path file = extractedDir.resolve("routes.txt");
        Map<String, Long> routeLookup = new HashMap<>();
        if (!Files.isRegularFile(file)) {
            report.addError("Missing required file: routes.txt");
            return routeLookup;
        }

        int effectiveBatch = (batchSize > 0) ? batchSize : 1000;
        long defaultAgencyPk = agencyLookup.values().stream().findFirst().orElse(0L);
        long processed = 0, validated = 0, attempts = 0, inserted = 0, duplicates = 0, rejected = 0, filtered = 0;
        long syntheticPk = 1L;
        int currentBatch = 0;
        Set<String> seenIds = new HashSet<>();

        try (GTFSCSVReader reader = new GTFSCSVReader(file);
             PreparedStatement ps = dryRun ? null : conn.prepareStatement(INSERT_SQL)) {

            for (CSVRecord rec : reader) {
                processed++;
                String rawAgencyId = GTFSCSVReader.getOptional(rec, "agency_id");
                if (allowedAgencyIds != null && !allowedAgencyIds.isEmpty()
                        && rawAgencyId != null && !allowedAgencyIds.contains(rawAgencyId)) {
                    filtered++;
                    continue;
                }

                Optional<String> validationError = validator.validate(rec, agencyLookup);
                if (validationError.isPresent()) {
                    rejected++;
                    report.addError("routes.txt: " + validationError.get());
                    continue;
                }

                long agencyPk = (rawAgencyId != null) ? agencyLookup.get(rawAgencyId) : defaultAgencyPk;
                Route route = GTFSRecordMapper.mapRoute(feedId, agencyPk, rec, defaultMode);

                if (!seenIds.add(route.getGtfsRouteId())) {
                    duplicates++;
                    continue;
                }

                validated++;
                if (dryRun) {
                    routeLookup.put(route.getGtfsRouteId(), syntheticPk++);
                } else {
                    ps.setLong(1, feedId);
                    ps.setLong(2, route.getAgencyPk());
                    ps.setString(3, route.getGtfsRouteId());
                    ps.setString(4, route.getRouteShortName());
                    ps.setString(5, route.getRouteLongName());
                    ps.setInt(6, route.getRouteType());
                    ps.setString(7, route.getTransportMode().name());
                    ps.setString(8, route.getRouteColor());
                    ps.setString(9, route.getRouteTextColor());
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
                routeLookup = loadFeedScopedLookup(conn, feedId);
            }
        } catch (SQLException ex) {
            if (!dryRun && conn != null) {
                conn.rollback();
            }
            throw ex;
        }

        report.recordFileStats("routes.txt", processed, validated, attempts, inserted, duplicates, rejected, filtered);
        LOGGER.info("routes.txt processed={} validated={} attempts={} inserted={} filtered={} duplicates={} rejected={}",
                processed, validated, attempts, inserted, filtered, duplicates, rejected);
        return routeLookup;
    }

    private static Map<String, Long> loadFeedScopedLookup(Connection conn, long feedId) throws SQLException {
        // Match MySQL utf8mb4_unicode_ci collation so case-folded route_ids (e.g., 102x vs 102X) resolve cleanly
        Map<String, Long> lookup = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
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
