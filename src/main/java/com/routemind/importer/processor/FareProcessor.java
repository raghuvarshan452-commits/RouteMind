package com.routemind.importer.processor;

import com.routemind.importer.GTFSCSVReader;
import com.routemind.importer.GTFSImportReport;
import com.routemind.importer.GTFSRecordMapper;
import org.apache.commons.csv.CSVRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Streams, validates, and imports optional verified GTFS Fares v1 files
 * ({@code fare_attributes.txt}, {@code fare_rules.txt}) while filtering consistently
 * by agency, and inspects optional GTFS Fares v2 files ({@code fare_products.txt},
 * {@code fare_leg_rules.txt}, {@code fare_transfer_rules.txt}).
 */
public class FareProcessor {

    private static final Logger LOGGER = LoggerFactory.getLogger(FareProcessor.class);
    private static final String INSERT_ATTR_SQL =
            "INSERT IGNORE INTO fare_attributes (feed_id, agency_pk, gtfs_fare_id, price, currency_type, "
                    + "payment_method, transfers_allowed) VALUES (?, ?, ?, ?, ?, ?, ?)";
    private static final String LOOKUP_ATTR_SQL =
            "SELECT gtfs_fare_id, fare_attr_pk FROM fare_attributes WHERE feed_id = ?";
    private static final String INSERT_RULE_SQL =
            "INSERT INTO fare_rules (feed_id, fare_attr_pk, route_pk, origin_zone_id, destination_zone_id, contains_zone_id) "
                    + "VALUES (?, ?, ?, ?, ?, ?)";

    public void process(Connection conn, long feedId, Path extractedDir,
                        Map<String, Long> agencyLookup,
                        Set<String> allowedAgencyIds,
                        Map<String, Long> routeLookup,
                        boolean dryRun, GTFSImportReport report) throws IOException, SQLException {
        Map<String, Long> fareAttrLookup = processFareAttributes(
                conn, feedId, extractedDir, agencyLookup, allowedAgencyIds, dryRun, report);
        processFareRules(conn, feedId, extractedDir, fareAttrLookup, routeLookup,
                allowedAgencyIds != null && !allowedAgencyIds.isEmpty(), dryRun, report);
        inspectFaresV2Files(extractedDir, report);
    }

    private Map<String, Long> processFareAttributes(Connection conn, long feedId, Path extractedDir,
                                                    Map<String, Long> agencyLookup,
                                                    Set<String> allowedAgencyIds,
                                                    boolean dryRun, GTFSImportReport report)
            throws IOException, SQLException {
        Path file = extractedDir.resolve("fare_attributes.txt");
        Map<String, Long> fareLookup = new HashMap<>();
        if (!Files.isRegularFile(file)) {
            LOGGER.info("Optional file fare_attributes.txt not present; skipping (no fares fabricated).");
            return fareLookup;
        }

        long processed = 0, validated = 0, attempts = 0, inserted = 0, duplicates = 0, rejected = 0, filtered = 0;
        long syntheticPk = 1L;
        int currentBatch = 0;
        Set<String> seenFareIds = new HashSet<>();

        try (GTFSCSVReader reader = new GTFSCSVReader(file);
             PreparedStatement ps = dryRun ? null : conn.prepareStatement(INSERT_ATTR_SQL)) {

            for (CSVRecord rec : reader) {
                processed++;
                String fareId = GTFSCSVReader.getOptional(rec, "fare_id");
                String priceRaw = GTFSCSVReader.getOptional(rec, "price");
                String currency = GTFSCSVReader.getOptional(rec, "currency_type");
                String payRaw = GTFSCSVReader.getOptional(rec, "payment_method");
                String agencyId = GTFSCSVReader.getOptional(rec, "agency_id");

                if (allowedAgencyIds != null && !allowedAgencyIds.isEmpty()
                        && agencyId != null && !allowedAgencyIds.contains(agencyId)) {
                    filtered++;
                    continue;
                }

                if (fareId == null || priceRaw == null || currency == null || payRaw == null) {
                    rejected++;
                    report.addError("fare_attributes.txt line " + rec.getRecordNumber() + ": missing required column");
                    continue;
                }

                if (!seenFareIds.add(fareId)) {
                    duplicates++;
                    continue;
                }

                try {
                    BigDecimal price = new BigDecimal(priceRaw);
                    int paymentMethod = Integer.parseInt(payRaw);
                    Integer transfersAllowed = GTFSRecordMapper.parseNullableInt(GTFSCSVReader.getOptional(rec, "transfers"));
                    Long agencyPk = (agencyId != null) ? agencyLookup.get(agencyId) : null;

                    validated++;
                    if (dryRun) {
                        fareLookup.put(fareId, syntheticPk++);
                    } else {
                        ps.setLong(1, feedId);
                        if (agencyPk == null) {
                            ps.setNull(2, Types.BIGINT);
                        } else {
                            ps.setLong(2, agencyPk);
                        }
                        ps.setString(3, fareId);
                        ps.setBigDecimal(4, price);
                        ps.setString(5, currency);
                        ps.setInt(6, paymentMethod);
                        if (transfersAllowed == null) {
                            ps.setNull(7, Types.TINYINT);
                        } else {
                            ps.setInt(7, transfersAllowed);
                        }
                        ps.addBatch();
                        attempts++;
                        currentBatch++;
                        if (currentBatch >= 500) {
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
                    report.addError("fare_attributes.txt fare_id=" + fareId + ": " + ex.getMessage());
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
            if (!dryRun) {
                try (PreparedStatement lps = conn.prepareStatement(LOOKUP_ATTR_SQL)) {
                    lps.setLong(1, feedId);
                    try (ResultSet rs = lps.executeQuery()) {
                        while (rs.next()) {
                            fareLookup.put(rs.getString(1), rs.getLong(2));
                        }
                    }
                }
            }
        } catch (SQLException ex) {
            if (!dryRun && conn != null) {
                conn.rollback();
            }
            throw ex;
        }

        report.recordFileStats("fare_attributes.txt", processed, validated, attempts, inserted, duplicates, rejected, filtered);
        return fareLookup;
    }

    private void processFareRules(Connection conn, long feedId, Path extractedDir,
                                  Map<String, Long> fareAttrLookup,
                                  Map<String, Long> routeLookup,
                                  boolean agencyFilterActive, boolean dryRun,
                                  GTFSImportReport report) throws IOException, SQLException {
        Path file = extractedDir.resolve("fare_rules.txt");
        if (!Files.isRegularFile(file)) {
            LOGGER.info("Optional file fare_rules.txt not present; skipping.");
            return;
        }

        long processed = 0, validated = 0, attempts = 0, inserted = 0, duplicates = 0, rejected = 0, filtered = 0;

        try (GTFSCSVReader reader = new GTFSCSVReader(file);
             PreparedStatement ps = dryRun ? null : conn.prepareStatement(INSERT_RULE_SQL)) {

            for (CSVRecord rec : reader) {
                processed++;
                String fareId = GTFSCSVReader.getOptional(rec, "fare_id");
                if (fareId == null) {
                    rejected++;
                    report.addError("fare_rules.txt line " + rec.getRecordNumber() + ": missing fare_id");
                    continue;
                }

                Long fareAttrPk = fareAttrLookup.get(fareId);
                if (fareAttrPk == null) {
                    if (agencyFilterActive) {
                        filtered++;
                    } else {
                        rejected++;
                        report.addError("fare_rules.txt line " + rec.getRecordNumber() + ": unknown fare_id=" + fareId);
                    }
                    continue;
                }

                String routeId = GTFSCSVReader.getOptional(rec, "route_id");
                Long routePk = (routeId != null) ? routeLookup.get(routeId) : null;
                String originZone = GTFSCSVReader.getOptional(rec, "origin_id");
                String destZone = GTFSCSVReader.getOptional(rec, "destination_id");
                String containsZone = GTFSCSVReader.getOptional(rec, "contains_id");

                validated++;
                if (!dryRun) {
                    ps.setLong(1, feedId);
                    ps.setLong(2, fareAttrPk);
                    if (routePk == null) {
                        ps.setNull(3, Types.BIGINT);
                    } else {
                        ps.setLong(3, routePk);
                    }
                    ps.setString(4, originZone);
                    ps.setString(5, destZone);
                    ps.setString(6, containsZone);
                    ps.addBatch();
                    attempts++;
                    if (attempts % 1000 == 0) {
                        int[] res = ps.executeBatch();
                        conn.commit();
                        for (int r : res) {
                            if (r > 0 || r == PreparedStatement.SUCCESS_NO_INFO) {
                                inserted++;
                            }
                        }
                    }
                }
            }
            if (!dryRun && attempts % 1000 != 0) {
                int[] res = ps.executeBatch();
                conn.commit();
                for (int r : res) {
                    if (r > 0 || r == PreparedStatement.SUCCESS_NO_INFO) {
                        inserted++;
                    }
                }
            }
        } catch (SQLException ex) {
            if (!dryRun && conn != null) {
                conn.rollback();
            }
            throw ex;
        }

        report.recordFileStats("fare_rules.txt", processed, validated, attempts, inserted, duplicates, rejected, filtered);
    }

    private void inspectFaresV2Files(Path extractedDir, GTFSImportReport report) throws IOException {
        for (String v2File : List.of("fare_products.txt", "fare_leg_rules.txt", "fare_transfer_rules.txt")) {
            Path path = extractedDir.resolve(v2File);
            if (Files.isRegularFile(path)) {
                long rows = 0;
                try (GTFSCSVReader reader = new GTFSCSVReader(path)) {
                    for (CSVRecord ignored : reader) {
                        rows++;
                    }
                }
                report.addWarning("Inspected GTFS Fares v2 file '" + v2File + "' (" + rows
                        + " rows): schema supports GTFS Fares v1 only; v2 rows were not imported.");
            }
        }
    }
}
